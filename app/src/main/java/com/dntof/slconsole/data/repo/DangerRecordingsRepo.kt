// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.repo

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.RecordingChunkData
import com.dntof.slconsole.data.model.RecordingListData
import com.dntof.slconsole.data.model.RecordingTimelineData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.RecordingHelpers
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64
import kotlin.coroutines.coroutineContext

/**
 * Danger-zone Voice Recordings repository (SLDataAPI 2.6.4 sections 2.5–2.7).
 * Uses [ControlRepository.dangerCall] with the server's root key.
 */
object DangerRecordingsRepo {

    sealed interface Result<out T> {
        data class Ok<T>(val data: T) : Result<T>
        data class Failed(val error: DangerZoneError) : Result<Nothing>
    }

    data class DownloadSummary(
        val totalBytes: Long,
        val sha256: String,
        val contentType: String,
        val unknownIds: List<String> = emptyList(),
    )

    suspend fun list(
        server: ServerConfig,
        rootKey: String,
        limit: Int = 50,
    ): Result<RecordingListData> {
        val body = buildJsonObject {
            put("limit", limit.coerceIn(1, 200))
        }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/recordings/list", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(RecordingListData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    suspend fun timeline(
        server: ServerConfig,
        rootKey: String,
        id: String,
        include: List<String> = emptyList(),
        exclude: List<String> = emptyList(),
    ): Result<RecordingTimelineData> {
        val body = buildJsonObject {
            put("id", id)
            if (include.isNotEmpty()) {
                put("include", JsonArray(include.map { JsonPrimitive(it) }))
            }
            if (exclude.isNotEmpty()) {
                put("exclude", JsonArray(exclude.map { JsonPrimitive(it) }))
            }
        }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/recordings/timeline", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(RecordingTimelineData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    /**
     * Streams a recording resource (`mix`, `track`, `zip`, or `speakers`) via `POST /control/danger/recordings/read_chunk`
     * directly into [output] without holding the full file in RAM.
     */
    suspend fun downloadToStream(
        server: ServerConfig,
        rootKey: String,
        id: String,
        file: String,
        output: OutputStream,
        trackId: String? = null,
        include: List<String> = emptyList(),
        exclude: List<String> = emptyList(),
        serverChunkCap: Long = 0L,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<DownloadSummary> = withContext(Dispatchers.IO) {
        val isWs = server.controlTransport == "ws"
        var chunkSize = RecordingHelpers.chooseReadChunkSize(isWs, serverChunkCap)
        var offset = 0L
        var totalBytes = 0L
        var contentType = RecordingHelpers.mimeTypeForFile(file)
        var unknownIds: List<String> = emptyList()
        val digest = MessageDigest.getInstance("SHA-256")
        var retriedCapShrink = false

        while (true) {
            coroutineContext.ensureActive()
            val body = buildJsonObject {
                put("id", id)
                put("file", file)
                if (file == "track" && !trackId.isNullOrBlank()) {
                    put("track_id", trackId)
                }
                if (file == "mix") {
                    if (include.isNotEmpty()) put("include", JsonArray(include.map { JsonPrimitive(it) }))
                    if (exclude.isNotEmpty()) put("exclude", JsonArray(exclude.map { JsonPrimitive(it) }))
                }
                put("offset", offset)
                put("length", chunkSize)
            }
            when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/recordings/read_chunk", body)) {
                is ControlRepository.ControlOutcome.Failure -> {
                    val dzError = DangerZoneError.fromControlFailure(outcome)
                    if (dzError is DangerZoneError.Coded && dzError.code == DangerZoneError.CODE_CHUNK_TOO_LARGE && !retriedCapShrink) {
                        val serverLimit = (dzError.data?.get("limit_bytes") as? JsonPrimitive)?.longOrNull
                        val reduced = RecordingHelpers.chooseReadChunkSize(isWs, serverLimit ?: (chunkSize / 2L))
                        if (reduced < chunkSize && reduced > 0) {
                            chunkSize = reduced
                            retriedCapShrink = true
                            continue
                        }
                    }
                    return@withContext Result.Failed(dzError)
                }
                is ControlRepository.ControlOutcome.Success -> {
                    val chunk = outcome.data?.let {
                        runCatching { AppJson.json.decodeFromJsonElement(RecordingChunkData.serializer(), it) }.getOrNull()
                    } ?: return@withContext Result.Failed(
                        DangerZoneError.Other(appString(R.string.file_transfer_failed_parse_chunk_content)),
                    )

                    val raw = if (chunk.dataBase64.isEmpty()) {
                        ByteArray(0)
                    } else {
                        runCatching { Base64.getDecoder().decode(chunk.dataBase64) }.getOrNull()
                            ?: return@withContext Result.Failed(
                                DangerZoneError.Other(appString(R.string.file_transfer_chunk_data_not_valid_base64)),
                            )
                    }

                    if (raw.isNotEmpty()) {
                        output.write(raw)
                        digest.update(raw)
                    }

                    if (chunk.contentType.isNotBlank()) contentType = chunk.contentType
                    if (chunk.unknownIds.isNotEmpty()) unknownIds = chunk.unknownIds
                    if (chunk.totalBytes > 0L) totalBytes = chunk.totalBytes

                    val next = if (chunk.nextOffset > offset) chunk.nextOffset else offset + raw.size
                    val knownTotal = totalBytes.coerceAtLeast(next)
                    onProgress(next, knownTotal)

                    if (chunk.eof || (raw.isEmpty() && next >= totalBytes)) {
                        output.flush()
                        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                        return@withContext Result.Ok(
                            DownloadSummary(
                                totalBytes = next,
                                sha256 = shaHex,
                                contentType = contentType,
                                unknownIds = unknownIds,
                            ),
                        )
                    }
                    if (next == offset) {
                        return@withContext Result.Failed(
                            DangerZoneError.Other(appString(R.string.file_transfer_chunk_did_not_advance)),
                        )
                    }
                    offset = next
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Result.Failed(DangerZoneError.Other(appString(R.string.common_unknown_error)))
    }
}
