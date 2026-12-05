// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.data.remote.tls.TransportFailure
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.util.appString

/** Validates SLDataAPI root API key format (key id "root", prefix "sld_root_"). */
object RootKeyValidator {
    const val KEY_ID = "root"
    const val PREFIX = "sld_root_"

    fun sanitize(raw: String): String = raw.filter { it.code in 32..126 }.trim()

    fun isValid(raw: String): Boolean {
        val clean = sanitize(raw)
        return clean.startsWith(PREFIX) && clean.length > PREFIX.length
    }
}

/**
 * Typed error mapping for SLDataAPI 2.6.4 danger-zone and probe endpoints
 * (/control/whoami, /control/danger/status and every other /control/danger/ endpoint).
 */
sealed interface DangerZoneError {
    /** HTTP 404 with code danger_zone_disabled. */
    data object Disabled : DangerZoneError

    /** HTTP 403 with code danger_zone_tls_required. */
    data object TlsRequired : DangerZoneError

    /** HTTP 403 with code danger_zone_root_required. */
    data object RootRequired : DangerZoneError

    /** HTTP 404 on older plugins without 2.6.4 probe/danger endpoints. */
    data object UnsupportedPlugin : DangerZoneError

    /** HTTP 401 authentication failure. */
    data class Unauthorized(val detail: String) : DangerZoneError

    /** TLS certificate pin verification failed (possible factory-reset, needs re-pair). */
    data class TlsPinFailed(val failure: TransportFailure) : DangerZoneError

    /** Other TLS handshake / downgrade / TOFU failure. */
    data class TlsError(val failure: TransportFailure) : DangerZoneError

    /** Any other HTTP / WS / network / parsing error. */
    data class Other(val message: String, val status: Int = 0, val code: String? = null) : DangerZoneError

    fun userMessage(): String = when (this) {
        Disabled -> appString(R.string.danger_zone_error_disabled)
        TlsRequired -> appString(R.string.danger_zone_error_tls_required)
        RootRequired -> appString(R.string.danger_zone_error_root_required)
        UnsupportedPlugin -> appString(R.string.danger_zone_error_unsupported_plugin)
        is Unauthorized -> appString(R.string.danger_zone_error_unauthorized, detail)
        is TlsPinFailed -> appString(R.string.danger_zone_error_tls_pin_failed)
        is TlsError -> failure.message
        is Other -> message
    }

    companion object {
        const val CODE_DISABLED = "danger_zone_disabled"
        const val CODE_TLS_REQUIRED = "danger_zone_tls_required"
        const val CODE_ROOT_REQUIRED = "danger_zone_root_required"
        const val CODE_TRANSPORT_MISMATCH = "transport_mismatch"

        fun from(
            status: Int,
            code: String?,
            message: String,
            tls: TransportFailure?,
            transportHint: String? = null,
            fromHandshake: Boolean = false,
        ): DangerZoneError {
            if (tls != null) {
                return when (tls) {
                    is TransportFailure.Mismatch,
                    is TransportFailure.Certificate,
                    -> TlsPinFailed(tls)
                    is TransportFailure.Tofu,
                    is TransportFailure.Downgrade,
                    is TransportFailure.TlsRequired,
                    -> TlsError(tls)
                    is TransportFailure.Other -> Other(tls.message, status, code)
                }
            }
            when (code) {
                CODE_DISABLED -> return Disabled
                CODE_TLS_REQUIRED -> return TlsRequired
                CODE_ROOT_REQUIRED -> return RootRequired
                CODE_TRANSPORT_MISMATCH -> return Other(message, status, code)
            }
            if (transportHint != null) {
                return Other(message, status, code)
            }
            if (status == 404 && !fromHandshake) {
                return UnsupportedPlugin
            }
            if (status == 401) {
                return Unauthorized(message)
            }
            return Other(message, status, code)
        }

        fun fromHttpFailure(failure: SlHttpClient.HttpResult.Failure): DangerZoneError = from(
            status = failure.status,
            code = failure.code,
            message = failure.message,
            tls = failure.tls,
            transportHint = failure.transportHint,
        )

        fun fromControlFailure(failure: ControlRepository.ControlOutcome.Failure): DangerZoneError = from(
            status = failure.status,
            code = failure.code,
            message = failure.message,
            tls = failure.tls,
            transportHint = failure.transportHint,
            fromHandshake = failure.fromHandshake,
        )
    }
}
