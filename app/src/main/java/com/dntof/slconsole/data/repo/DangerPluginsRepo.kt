// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.repo

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.PluginInspectData
import com.dntof.slconsole.data.model.PluginInstallData
import com.dntof.slconsole.data.model.PluginRestartData
import com.dntof.slconsole.data.model.PluginUploadAbortData
import com.dntof.slconsole.data.model.PluginUploadChunkData
import com.dntof.slconsole.data.model.PluginUploadStatusData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.model.ServerRestartScheduledData
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.PluginHelpers
import com.dntof.slconsole.data.remote.ServerRestartStore
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Base64
import kotlin.coroutines.coroutineContext

/**
 * Danger-zone Plugin Management repository (SLDataAPI 2.6.4 section 3).
 * Supports resumable upload (`upload_status` + `upload_chunk` + `upload_abort`),
 * dry-run `inspect`, atomic `install`, and explicit `restart`.
 */
object DangerPluginsRepo {

    sealed interface Result<out T> {
        data class Ok<T>(val data: T) : Result<T>
        data class Failed(
            val error: DangerZoneError,
            val inspect: PluginInspectData? = null,
        ) : Result<Nothing>
    }

    data class UploadOutcome(
        val uploadId: String,
        val totalBytes: Long,
        val sha256: String,
        val resumedFromBytes: Long,
        val alreadyStaged: Boolean,
    )

    suspend fun uploadStatus(
        server: ServerConfig,
        rootKey: String,
        uploadId: String,
    ): Result<PluginUploadStatusData> {
        val body = buildJsonObject { put("upload_id", uploadId) }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/plugins/upload_status", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginUploadStatusData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    suspend fun uploadAbort(
        server: ServerConfig,
        rootKey: String,
        uploadId: String,
    ): Result<PluginUploadAbortData> {
        val body = buildJsonObject { put("upload_id", uploadId) }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/plugins/upload_abort", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginUploadAbortData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    /**
     * Resumable DLL upload (sections 3.3 & 3.4):
     * 1. Queries `upload_status` to check if the DLL is already staged or partially uploaded.
     * 2. Streams remaining chunks via `upload_chunk`, adjusting on `danger_upload_offset_mismatch`
     *    or `danger_chunk_too_large`.
     * 3. Sends `final: true` + 64-hex `sha256` on the final chunk.
     */
    suspend fun uploadResumable(
        server: ServerConfig,
        rootKey: String,
        uploadId: String,
        bytes: ByteArray,
        sha256: String,
        serverPluginMaxBytes: Long = 0L,
        serverChunkCapBytes: Long = 0L,
        serverBodyCapBytes: Long = 0L,
        onProgress: (sent: Long, total: Long, resumedFrom: Long) -> Unit = { _, _, _ -> },
    ): Result<UploadOutcome> = withContext(Dispatchers.IO) {
        val total = bytes.size.toLong()
        if (serverPluginMaxBytes > 0L && total > serverPluginMaxBytes) {
            return@withContext Result.Failed(
                DangerZoneError.Coded(
                    code = DangerZoneError.CODE_PLUGIN_TOO_LARGE,
                    status = 413,
                    data = buildJsonObject { put("limit_bytes", serverPluginMaxBytes) },
                ),
            )
        }

        // Step 1: check upload_status for resumability or already-staged DLL
        var offset = 0L
        var resumedFrom = 0L
        when (val st = uploadStatus(server, rootKey, uploadId)) {
            is Result.Ok -> {
                if (st.data.staged) {
                    onProgress(total, total, total)
                    return@withContext Result.Ok(
                        UploadOutcome(
                            uploadId = uploadId,
                            totalBytes = total,
                            sha256 = sha256,
                            resumedFromBytes = total,
                            alreadyStaged = true,
                        ),
                    )
                }
                if (st.data.exists) {
                    if (st.data.receivedBytes in 0L..total) {
                        offset = st.data.receivedBytes
                        resumedFrom = offset
                    } else {
                        // Stale oversized part: abort and restart from 0
                        uploadAbort(server, rootKey, uploadId)
                        offset = 0L
                    }
                }
            }
            is Result.Failed -> return@withContext st
        }

        val isWs = server.controlTransport == "ws"
        var chunkSize = PluginHelpers.chooseUploadChunkSize(isWs, serverChunkCapBytes, serverBodyCapBytes)
        var offsetRetryCount = 0
        var chunkShrinkRetried = false
        onProgress(offset, total, resumedFrom)

        while (true) {
            coroutineContext.ensureActive()
            val end = minOf(offset + chunkSize.toLong(), total)
            val isFinal = end >= total
            val slice = if (end > offset) bytes.copyOfRange(offset.toInt(), end.toInt()) else ByteArray(0)
            val encoded = Base64.getEncoder().encodeToString(slice)

            val body = buildJsonObject {
                put("upload_id", uploadId)
                put("offset", offset)
                put("data_base64", encoded)
                put("final", isFinal)
                if (isFinal) put("sha256", sha256)
            }

            when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/plugins/upload_chunk", body, timeoutMs = 60_000L)) {
                is ControlRepository.ControlOutcome.Failure -> {
                    val err = DangerZoneError.fromControlFailure(outcome)
                    if (err is DangerZoneError.Coded && err.code == DangerZoneError.CODE_UPLOAD_OFFSET_MISMATCH && offsetRetryCount < 2) {
                        val expected = (err.data?.get("expected_offset") as? JsonPrimitive)?.longOrNull
                        if (expected != null && expected in 0L..total) {
                            offset = expected
                            resumedFrom = expected
                            offsetRetryCount++
                            onProgress(offset, total, resumedFrom)
                            continue
                        }
                    }
                    if (err is DangerZoneError.Coded && err.code == DangerZoneError.CODE_CHUNK_TOO_LARGE && !chunkShrinkRetried) {
                        val limit = (err.data?.get("limit_bytes") as? JsonPrimitive)?.longOrNull
                        val reduced = PluginHelpers.chooseUploadChunkSize(isWs, limit ?: (chunkSize / 2L), serverBodyCapBytes)
                        if (reduced < chunkSize && reduced > 0) {
                            chunkSize = reduced
                            chunkShrinkRetried = true
                            continue
                        }
                    }
                    return@withContext Result.Failed(err)
                }
                is ControlRepository.ControlOutcome.Success -> {
                    val parsed = outcome.data?.let {
                        runCatching { AppJson.json.decodeFromJsonElement(PluginUploadChunkData.serializer(), it) }.getOrNull()
                    }
                    val nextOffset = when {
                        parsed == null -> end
                        parsed.completed -> total
                        parsed.nextOffset > offset -> parsed.nextOffset
                        parsed.receivedBytes > offset -> parsed.receivedBytes
                        else -> end
                    }
                    onProgress(nextOffset.coerceAtMost(total), total, resumedFrom)
                    if (isFinal || parsed?.completed == true) {
                        return@withContext Result.Ok(
                            UploadOutcome(
                                uploadId = uploadId,
                                totalBytes = parsed?.totalBytes?.takeIf { it > 0L } ?: total,
                                sha256 = parsed?.sha256?.takeIf { it.isNotBlank() } ?: sha256,
                                resumedFromBytes = resumedFrom,
                                alreadyStaged = false,
                            ),
                        )
                    }
                    if (nextOffset <= offset) {
                        return@withContext Result.Failed(
                            DangerZoneError.Other(appString(R.string.file_transfer_chunk_did_not_advance)),
                        )
                    }
                    offset = nextOffset
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Result.Failed(DangerZoneError.Other(appString(R.string.common_unknown_error)))
    }

    /** Dry-run inspects a staged DLL without loading or executing it (section 3.5). */
    suspend fun inspect(
        server: ServerConfig,
        rootKey: String,
        uploadId: String,
        target: String? = null,
    ): Result<PluginInspectData> {
        val body = buildJsonObject {
            put("upload_id", uploadId)
            if (!target.isNullOrBlank()) put("target", target)
        }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/plugins/inspect", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginInspectData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> {
                val err = DangerZoneError.fromControlFailure(outcome)
                val inspectObj = outcome.errorData?.get("inspect")?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginInspectData.serializer(), it) }.getOrNull()
                }
                Result.Failed(err, inspect = inspectObj)
            }
        }
    }

    /** Installs a staged DLL atomically, optionally scheduling a confirmed server restart (section 3.6). */
    suspend fun install(
        server: ServerConfig,
        rootKey: String,
        uploadId: String,
        target: String? = null,
        overwrite: Boolean = false,
        expectedSha256: String? = null,
        restart: Boolean = false,
        confirm: String? = null,
    ): Result<PluginInstallData> {
        val body = buildJsonObject {
            put("upload_id", uploadId)
            if (!target.isNullOrBlank()) put("target", target)
            put("overwrite", overwrite)
            if (!expectedSha256.isNullOrBlank()) put("expected_sha256", expectedSha256)
            put("restart", restart)
            if (confirm != null) put("confirm", confirm)
        }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/plugins/install", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginInstallData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) {
                    if (parsed.restartScheduled) {
                        ServerRestartStore.publish(
                            server.id,
                            ServerRestartScheduledData(
                                reason = "plugin_install",
                                inSeconds = parsed.restartInSeconds ?: 5,
                                byKeyId = "root",
                            ),
                        )
                    }
                    Result.Ok(parsed)
                } else {
                    Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
                }
            }
            is ControlRepository.ControlOutcome.Failure -> {
                val err = DangerZoneError.fromControlFailure(outcome)
                val inspectObj = outcome.errorData?.get("inspect")?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginInspectData.serializer(), it) }.getOrNull()
                }
                Result.Failed(err, inspect = inspectObj)
            }
        }
    }

    /** Manually triggers a confirmed game server restart (section 3.7). */
    suspend fun restart(
        server: ServerConfig,
        rootKey: String,
        confirm: String,
    ): Result<PluginRestartData> {
        val body = buildJsonObject { put("confirm", confirm) }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/plugins/restart", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(PluginRestartData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) {
                    if (parsed.restartScheduled) {
                        ServerRestartStore.publish(
                            server.id,
                            ServerRestartScheduledData(
                                reason = "manual",
                                inSeconds = parsed.restartInSeconds,
                                byKeyId = "root",
                            ),
                        )
                    }
                    Result.Ok(parsed)
                } else {
                    Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
                }
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }
}
