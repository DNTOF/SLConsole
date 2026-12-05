// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.data.remote.tls.TransportFailure
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.util.Format
import com.dntof.slconsole.util.appString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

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

    /** HTTP 404 with code danger_<feature>_disabled. */
    data class FeatureDisabled(val code: String) : DangerZoneError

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

    /** Structured SLDataAPI 2.6.4 contract error code (sections 1.2, 2.9, 3.9, 4.10). */
    data class Coded(
        val code: String,
        val status: Int = 0,
        val detail: String = "",
        val data: JsonObject? = null,
    ) : DangerZoneError

    /** Any other HTTP / WS / network / parsing error. */
    data class Other(
        val message: String,
        val status: Int = 0,
        val code: String? = null,
        val data: JsonObject? = null,
    ) : DangerZoneError

    fun userMessage(): String = when (this) {
        Disabled -> appString(R.string.danger_zone_error_disabled)
        is FeatureDisabled -> when (code) {
            CODE_RECORDINGS_DISABLED -> appString(R.string.danger_error_recordings_disabled)
            CODE_PLUGINS_DISABLED -> appString(R.string.danger_error_plugins_disabled)
            CODE_REPLAYS_DISABLED -> appString(R.string.danger_error_replays_disabled)
            CODE_FILES_DISABLED -> appString(R.string.danger_error_files_disabled)
            CODE_TERMINAL_DISABLED -> appString(R.string.danger_error_terminal_disabled)
            else -> appString(R.string.danger_zone_error_disabled)
        }
        TlsRequired -> appString(R.string.danger_zone_error_tls_required)
        RootRequired -> appString(R.string.danger_zone_error_root_required)
        UnsupportedPlugin -> appString(R.string.danger_zone_error_unsupported_plugin)
        is Unauthorized -> appString(R.string.danger_zone_error_unauthorized, detail)
        is TlsPinFailed -> appString(R.string.danger_zone_error_tls_pin_failed)
        is TlsError -> failure.message
        is Coded -> codedMessage(code, detail, data)
        is Other -> message
    }

    companion object {
        // Common codes (section 1.2)
        const val CODE_BAD_REQUEST = "bad_request"
        const val CODE_INVALID_ARGUMENT = "invalid_argument"
        const val CODE_UNAUTHORIZED = "unauthorized"
        const val CODE_AUTH_LOCKED = "auth_locked"
        const val CODE_TLS_REQUIRED = "danger_zone_tls_required"
        const val CODE_ROOT_REQUIRED = "danger_zone_root_required"
        const val CODE_NOT_FOUND = "not_found"
        const val CODE_TRANSPORT_MISMATCH = "transport_mismatch"
        const val CODE_DISABLED = "danger_zone_disabled"
        const val CODE_RECORDINGS_DISABLED = "danger_recordings_disabled"
        const val CODE_PLUGINS_DISABLED = "danger_plugins_disabled"
        const val CODE_REPLAYS_DISABLED = "danger_replays_disabled"
        const val CODE_FILES_DISABLED = "danger_files_disabled"
        const val CODE_TERMINAL_DISABLED = "danger_terminal_disabled"
        const val CODE_METHOD_NOT_ALLOWED = "method_not_allowed"
        const val CODE_CHUNK_TOO_LARGE = "danger_chunk_too_large"
        const val CODE_PAYLOAD_TOO_LARGE = "payload_too_large"
        const val CODE_RANGE_NOT_SATISFIABLE = "range_not_satisfiable"
        const val CODE_HTTP_TLS_REQUIRED = "tls_required"
        const val CODE_INTERNAL_ERROR = "internal_error"
        const val CODE_FILE_TOO_LARGE = "danger_file_too_large"
        const val CODE_TOO_MANY_REQUESTS = "too_many_requests"

        // Recording-specific codes (section 2.9)
        const val CODE_INVALID_RECORDING_ID = "invalid_recording_id"
        const val CODE_RECORDING_NOT_FOUND = "recording_not_found"
        const val CODE_RECORDING_SPEAKERS_MISSING = "recording_speakers_missing"
        const val CODE_RECORDING_FILE_MISSING = "recording_file_missing"
        const val CODE_RECORDING_TRACK_NOT_FOUND = "recording_track_not_found"
        const val CODE_RECORDING_NOT_FINALIZED = "recording_not_finalized"
        const val CODE_RECORDING_MIX_UNAVAILABLE = "recording_mix_unavailable"

        // Plugin-specific codes (section 3.9)
        const val CODE_RESTART_CONFIRMATION_REQUIRED = "restart_confirmation_required"
        const val CODE_PLUGIN_SELF_OVERWRITE_FORBIDDEN = "plugin_self_overwrite_forbidden"
        const val CODE_PLUGIN_NOT_STAGED = "plugin_not_staged"
        const val CODE_UPLOAD_OFFSET_MISMATCH = "danger_upload_offset_mismatch"
        const val CODE_EXILED_NOT_INSTALLED = "exiled_not_installed"
        const val CODE_PLUGIN_SHA256_MISMATCH = "plugin_sha256_mismatch"
        const val CODE_CONFLICT = "conflict"
        const val CODE_PLUGIN_TOO_LARGE = "plugin_too_large"
        const val CODE_UPLOAD_CHECKSUM_MISMATCH = "danger_upload_checksum_mismatch"
        const val CODE_PLUGIN_INVALID_ASSEMBLY = "plugin_invalid_assembly"
        const val CODE_PLUGIN_FRAMEWORK_UNKNOWN = "plugin_framework_unknown"
        const val CODE_PLUGIN_INVALID_NAME = "plugin_invalid_name"
        const val CODE_PLUGIN_TARGET_UNAVAILABLE = "plugin_target_unavailable"

        // Replay-specific codes (section 4.10)
        const val CODE_INVALID_REPLAY_ID = "invalid_replay_id"
        const val CODE_REPLAY_NOT_FOUND = "replay_not_found"
        const val CODE_REPLAY_FILE_MISSING = "replay_file_missing"
        const val CODE_REPLAY_NOT_FINALIZED = "replay_not_finalized"

        private val FEATURE_DISABLED_CODES = setOf(
            CODE_RECORDINGS_DISABLED,
            CODE_PLUGINS_DISABLED,
            CODE_REPLAYS_DISABLED,
            CODE_FILES_DISABLED,
            CODE_TERMINAL_DISABLED,
        )

        private val KNOWN_CODED_ERRORS = setOf(
            CODE_BAD_REQUEST,
            CODE_INVALID_ARGUMENT,
            CODE_AUTH_LOCKED,
            CODE_NOT_FOUND,
            CODE_METHOD_NOT_ALLOWED,
            CODE_CHUNK_TOO_LARGE,
            CODE_PAYLOAD_TOO_LARGE,
            CODE_RANGE_NOT_SATISFIABLE,
            CODE_HTTP_TLS_REQUIRED,
            CODE_INTERNAL_ERROR,
            CODE_FILE_TOO_LARGE,
            CODE_TOO_MANY_REQUESTS,
            CODE_INVALID_RECORDING_ID,
            CODE_RECORDING_NOT_FOUND,
            CODE_RECORDING_SPEAKERS_MISSING,
            CODE_RECORDING_FILE_MISSING,
            CODE_RECORDING_TRACK_NOT_FOUND,
            CODE_RECORDING_NOT_FINALIZED,
            CODE_RECORDING_MIX_UNAVAILABLE,
            CODE_RESTART_CONFIRMATION_REQUIRED,
            CODE_PLUGIN_SELF_OVERWRITE_FORBIDDEN,
            CODE_PLUGIN_NOT_STAGED,
            CODE_UPLOAD_OFFSET_MISMATCH,
            CODE_EXILED_NOT_INSTALLED,
            CODE_PLUGIN_SHA256_MISMATCH,
            CODE_CONFLICT,
            CODE_PLUGIN_TOO_LARGE,
            CODE_UPLOAD_CHECKSUM_MISMATCH,
            CODE_PLUGIN_INVALID_ASSEMBLY,
            CODE_PLUGIN_FRAMEWORK_UNKNOWN,
            CODE_PLUGIN_INVALID_NAME,
            CODE_PLUGIN_TARGET_UNAVAILABLE,
            CODE_INVALID_REPLAY_ID,
            CODE_REPLAY_NOT_FOUND,
            CODE_REPLAY_FILE_MISSING,
            CODE_REPLAY_NOT_FINALIZED,
        )

        fun blockerMessage(code: String): String = codedMessage(code, code, null)

        private fun codedMessage(code: String, detail: String, data: JsonObject?): String = when (code) {
            CODE_BAD_REQUEST -> appString(R.string.danger_error_bad_request)
            CODE_INVALID_ARGUMENT -> appString(R.string.danger_error_invalid_argument)
            CODE_AUTH_LOCKED -> appString(R.string.danger_error_auth_locked)
            CODE_NOT_FOUND -> appString(R.string.danger_error_not_found)
            CODE_METHOD_NOT_ALLOWED -> appString(R.string.danger_error_method_not_allowed)
            CODE_CHUNK_TOO_LARGE -> {
                val limit = (data?.get("limit_bytes") as? JsonPrimitive)?.longOrNull
                if (limit != null && limit > 0L) {
                    appString(R.string.danger_error_chunk_too_large_limit, Format.bytes(limit))
                } else {
                    appString(R.string.danger_error_chunk_too_large)
                }
            }
            CODE_PAYLOAD_TOO_LARGE -> appString(R.string.danger_error_payload_too_large)
            CODE_RANGE_NOT_SATISFIABLE -> appString(R.string.danger_error_range_not_satisfiable)
            CODE_HTTP_TLS_REQUIRED -> appString(R.string.danger_error_http_tls_required)
            CODE_INTERNAL_ERROR -> appString(R.string.danger_error_internal_error)
            CODE_FILE_TOO_LARGE -> {
                val limit = (data?.get("limit_bytes") as? JsonPrimitive)?.longOrNull
                if (limit != null && limit > 0L) {
                    appString(R.string.danger_error_file_too_large_limit, Format.bytes(limit))
                } else {
                    appString(R.string.danger_error_file_too_large)
                }
            }
            CODE_TOO_MANY_REQUESTS -> appString(R.string.danger_error_too_many_requests)
            CODE_INVALID_RECORDING_ID -> appString(R.string.danger_error_invalid_recording_id)
            CODE_RECORDING_NOT_FOUND -> appString(R.string.danger_error_recording_not_found)
            CODE_RECORDING_SPEAKERS_MISSING -> appString(R.string.danger_error_recording_speakers_missing)
            CODE_RECORDING_FILE_MISSING -> appString(R.string.danger_error_recording_file_missing)
            CODE_RECORDING_TRACK_NOT_FOUND -> appString(R.string.danger_error_recording_track_not_found)
            CODE_RECORDING_NOT_FINALIZED -> appString(R.string.danger_error_recording_not_finalized)
            CODE_RECORDING_MIX_UNAVAILABLE -> appString(R.string.danger_error_recording_mix_unavailable)
            CODE_RESTART_CONFIRMATION_REQUIRED -> appString(R.string.danger_error_restart_confirmation_required)
            CODE_PLUGIN_SELF_OVERWRITE_FORBIDDEN -> appString(R.string.danger_error_plugin_self_overwrite_forbidden)
            CODE_PLUGIN_NOT_STAGED -> appString(R.string.danger_error_plugin_not_staged)
            CODE_UPLOAD_OFFSET_MISMATCH -> {
                val expected = (data?.get("expected_offset") as? JsonPrimitive)?.longOrNull
                if (expected != null) {
                    appString(R.string.danger_error_upload_offset_mismatch_expected, Format.bytes(expected))
                } else {
                    appString(R.string.danger_error_upload_offset_mismatch)
                }
            }
            CODE_EXILED_NOT_INSTALLED -> appString(R.string.danger_error_exiled_not_installed)
            CODE_PLUGIN_SHA256_MISMATCH -> appString(R.string.danger_error_plugin_sha256_mismatch)
            CODE_CONFLICT -> appString(R.string.danger_error_plugin_conflict)
            CODE_PLUGIN_TOO_LARGE -> {
                val limit = (data?.get("limit_bytes") as? JsonPrimitive)?.longOrNull
                if (limit != null && limit > 0L) {
                    appString(R.string.danger_error_plugin_too_large_limit, Format.bytes(limit))
                } else {
                    appString(R.string.danger_error_plugin_too_large)
                }
            }
            CODE_UPLOAD_CHECKSUM_MISMATCH -> appString(R.string.danger_error_upload_checksum_mismatch)
            CODE_PLUGIN_INVALID_ASSEMBLY -> appString(R.string.danger_error_plugin_invalid_assembly)
            CODE_PLUGIN_FRAMEWORK_UNKNOWN -> appString(R.string.danger_error_plugin_framework_unknown)
            CODE_PLUGIN_INVALID_NAME -> appString(R.string.danger_error_plugin_invalid_name)
            CODE_PLUGIN_TARGET_UNAVAILABLE -> appString(R.string.danger_error_plugin_target_unavailable)
            CODE_INVALID_REPLAY_ID -> appString(R.string.danger_error_invalid_replay_id)
            CODE_REPLAY_NOT_FOUND -> appString(R.string.danger_error_replay_not_found)
            CODE_REPLAY_FILE_MISSING -> appString(R.string.danger_error_replay_file_missing)
            CODE_REPLAY_NOT_FINALIZED -> appString(R.string.danger_error_replay_not_finalized)
            else -> detail.ifBlank { code }
        }

        fun from(
            status: Int,
            code: String?,
            message: String,
            tls: TransportFailure?,
            transportHint: String? = null,
            fromHandshake: Boolean = false,
            errorData: JsonObject? = null,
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
                    is TransportFailure.Other -> Other(tls.message, status, code, errorData)
                }
            }
            when {
                code == CODE_DISABLED -> return Disabled
                code == CODE_TLS_REQUIRED -> return TlsRequired
                code == CODE_ROOT_REQUIRED -> return RootRequired
                code == CODE_TRANSPORT_MISMATCH -> return Other(message, status, code, errorData)
                code != null && code in FEATURE_DISABLED_CODES -> return FeatureDisabled(code)
                code != null && code in KNOWN_CODED_ERRORS -> return Coded(code, status, message, errorData)
            }
            if (transportHint != null) {
                return Other(message, status, code, errorData)
            }
            if (status == 404 && !fromHandshake) {
                return UnsupportedPlugin
            }
            if (status == 401) {
                return Unauthorized(message)
            }
            if (status == 416) {
                return Coded(CODE_RANGE_NOT_SATISFIABLE, status, message, errorData)
            }
            if (status == 426) {
                return Coded(CODE_HTTP_TLS_REQUIRED, status, message, errorData)
            }
            if (status == 429) {
                return Coded(CODE_TOO_MANY_REQUESTS, status, message, errorData)
            }
            if (status == 405) {
                return Coded(CODE_METHOD_NOT_ALLOWED, status, message, errorData)
            }
            if (status == 413) {
                return Coded(CODE_PAYLOAD_TOO_LARGE, status, message, errorData)
            }
            if (status >= 500) {
                return Coded(CODE_INTERNAL_ERROR, status, message, errorData)
            }
            return Other(message, status, code, errorData)
        }

        fun fromHttpFailure(failure: SlHttpClient.HttpResult.Failure): DangerZoneError = from(
            status = failure.status,
            code = failure.code,
            message = failure.message,
            tls = failure.tls,
            transportHint = failure.transportHint,
            errorData = failure.errorData,
        )

        fun fromControlFailure(failure: ControlRepository.ControlOutcome.Failure): DangerZoneError = from(
            status = failure.status,
            code = failure.code,
            message = failure.message,
            tls = failure.tls,
            transportHint = failure.transportHint,
            fromHandshake = failure.fromHandshake,
            errorData = failure.errorData,
        )
    }
}
