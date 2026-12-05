// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

/**
 * Pure helpers for SLDataAPI 2.6.4 Danger-Zone Plugin Management (section 3).
 */
object PluginHelpers {
    const val RESTART_CONFIRM_TOKEN = "RESTART"
    const val DEFAULT_PLUGIN_MAX_BYTES: Long = 16L * 1024L * 1024L
    const val DEFAULT_CHUNK_CAP_BYTES: Long = 4L * 1024L * 1024L
    const val DEFAULT_BODY_CAP_BYTES: Long = 16L * 1024L * 1024L
    const val DEFAULT_HTTP_UPLOAD_CHUNK: Int = 512 * 1024
    const val MAX_WS_UPLOAD_CHUNK: Int = 160 * 1024 // <= ~180 KiB raw to fit 256 KiB WS frame cap
    const val MIN_UPLOAD_CHUNK: Int = 16 * 1024

    private val UPLOAD_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,64}$")

    fun isValidUploadId(uploadId: String): Boolean = UPLOAD_ID_REGEX.matches(uploadId)

    fun isDllFileName(fileName: String): Boolean =
        fileName.trim().lowercase().endsWith(".dll")

    /** Detects client-side attempts to upload `SLDataAPI.dll` (server also enforces 403). */
    fun isSelfOverwriteFileName(fileName: String): Boolean {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\').trim()
        return base.equals("SLDataAPI.dll", ignoreCase = true) ||
            base.equals("SLDataAPI", ignoreCase = true)
    }

    /**
     * Derives a stable, spec-compliant `upload_id` (`[A-Za-z0-9_-]{8,64}`) from a file's SHA-256
     * so interrupted uploads of the same DLL automatically resume via `upload_status`.
     */
    fun deterministicUploadId(sha256Hex: String): String {
        val clean = sha256Hex.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }.take(24)
        val suffix = if (clean.length >= 8) clean else clean.padEnd(8, '0')
        return "plg_$suffix"
    }

    /** Strict case-sensitive confirmation check required by sections 3.6 and 3.7. */
    fun isValidRestartConfirmation(input: String): Boolean = input == RESTART_CONFIRM_TOKEN

    /** Computes a safe raw byte chunk length respecting WS frame cap, server chunk cap, and HTTP body cap. */
    fun chooseUploadChunkSize(
        isWebSocket: Boolean,
        serverChunkCapBytes: Long = 0L,
        serverBodyCapBytes: Long = 0L,
    ): Int {
        val chunkCap = if (serverChunkCapBytes > 0L) serverChunkCapBytes else DEFAULT_CHUNK_CAP_BYTES
        if (isWebSocket) {
            return minOf(chunkCap, MAX_WS_UPLOAD_CHUNK.toLong()).coerceAtLeast(MIN_UPLOAD_CHUNK.toLong()).toInt()
        }
        val bodyCap = if (serverBodyCapBytes > 0L) serverBodyCapBytes else DEFAULT_BODY_CAP_BYTES
        // Base64 expands 3 bytes -> 4 chars; leave 4 KiB overhead for JSON envelope fields.
        val bodyDerivedRawCap = ((bodyCap - 4096L).coerceAtLeast(MIN_UPLOAD_CHUNK.toLong()) * 3L) / 4L
        return minOf(chunkCap, bodyDerivedRawCap, DEFAULT_HTTP_UPLOAD_CHUNK.toLong())
            .coerceAtLeast(MIN_UPLOAD_CHUNK.toLong())
            .toInt()
    }
}
