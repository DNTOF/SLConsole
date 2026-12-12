// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.repo

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.DangerFileDeleteData
import com.dntof.slconsole.data.model.DangerFileListData
import com.dntof.slconsole.data.model.DangerFileMkdirData
import com.dntof.slconsole.data.model.DangerFileMoveData
import com.dntof.slconsole.data.model.DangerFileReadChunkData
import com.dntof.slconsole.data.model.DangerFileReadData
import com.dntof.slconsole.data.model.DangerFileStatData
import com.dntof.slconsole.data.model.DangerFileWriteData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.FileChunks
import com.dntof.slconsole.data.remote.PluginHelpers
import com.dntof.slconsole.data.remote.RecordingHelpers
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Base64
import kotlin.coroutines.coroutineContext

/**
 * Danger-zone unjailed filesystem repository (`/control/danger/files/` endpoints).
 * Requires root key + SLDataAPI native TLS + `danger_files_enabled`.
 */
object DangerFilesRepo {

    sealed interface Result<out T> {
        data class Ok<T>(val data: T) : Result<T>
        data class Failed(val error: DangerZoneError) : Result<Nothing>
    }

    data class TextFileContent(
        val text: String,
        val size: Long,
    )

    suspend fun list(server: ServerConfig, rootKey: String, path: String): Result<DangerFileListData> =
        callTyped(server, rootKey, "/control/danger/files/list", buildJsonObject { put("path", path) }, DangerFileListData.serializer())

    suspend fun stat(server: ServerConfig, rootKey: String, path: String): Result<DangerFileStatData> =
        callTyped(server, rootKey, "/control/danger/files/stat", buildJsonObject { put("path", path) }, DangerFileStatData.serializer())

    suspend fun mkdir(server: ServerConfig, rootKey: String, path: String): Result<DangerFileMkdirData> =
        callTyped(server, rootKey, "/control/danger/files/mkdir", buildJsonObject { put("path", path) }, DangerFileMkdirData.serializer())

    suspend fun delete(
        server: ServerConfig,
        rootKey: String,
        path: String,
        recursive: Boolean = false,
    ): Result<DangerFileDeleteData> = callTyped(
        server,
        rootKey,
        "/control/danger/files/delete",
        buildJsonObject {
            put("path", path)
            put("recursive", recursive)
        },
        DangerFileDeleteData.serializer(),
    )

    suspend fun move(
        server: ServerConfig,
        rootKey: String,
        from: String,
        to: String,
        overwrite: Boolean = false,
    ): Result<DangerFileMoveData> = callTyped(
        server,
        rootKey,
        "/control/danger/files/move",
        buildJsonObject {
            put("from", from)
            put("to", to)
            put("overwrite", overwrite)
        },
        DangerFileMoveData.serializer(),
    )

    /** Reads a UTF-8 text file, automatically switching to `read_chunk` if large or on `413 danger_file_too_large`. */
    suspend fun readText(
        server: ServerConfig,
        rootKey: String,
        path: String,
        knownSize: Long,
        wholeFileCap: Long = 0L,
        chunkCap: Long = 0L,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<TextFileContent> = withContext(Dispatchers.IO) {
        val isWs = server.controlTransport == "ws"
        val singleShotCap = minOf(
            if (wholeFileCap > 0L) wholeFileCap else 2L * 1024L * 1024L,
            if (isWs) 128L * 1024L else 1024L * 1024L,
        )
        if (knownSize in 0L..singleShotCap) {
            when (val whole = callTyped(server, rootKey, "/control/danger/files/read", buildJsonObject { put("path", path) }, DangerFileReadData.serializer())) {
                is Result.Ok -> {
                    val bytes = decodeBase64(whole.data.dataBase64)
                        ?: return@withContext Result.Failed(DangerZoneError.Other(appString(R.string.file_transfer_chunk_data_not_valid_base64)))
                    val text = decodeUtf8(bytes)
                        ?: return@withContext Result.Failed(DangerZoneError.Other(appString(R.string.file_transfer_file_not_utf_8_text)))
                    return@withContext Result.Ok(TextFileContent(text, bytes.size.toLong()))
                }
                is Result.Failed -> {
                    val isTooLarge = whole.error is DangerZoneError.Coded &&
                        whole.error.code == DangerZoneError.CODE_FILE_TOO_LARGE
                    if (!isTooLarge) return@withContext whole
                }
            }
        }
        val buffer = ByteArrayOutputStream()
        when (val dl = downloadToStream(server, rootKey, path, buffer, chunkCap, maxTotalBytes = MAX_TEXT_EDITOR_BYTES, onProgress = onProgress)) {
            is Result.Failed -> dl
            is Result.Ok -> {
                val bytes = buffer.toByteArray()
                val text = decodeUtf8(bytes)
                    ?: return@withContext Result.Failed(DangerZoneError.Other(appString(R.string.file_transfer_file_not_utf_8_text)))
                Result.Ok(TextFileContent(text, bytes.size.toLong()))
            }
        }
    }

    /** Streams a file via `POST /control/danger/files/read_chunk` directly into [output]. */
    suspend fun downloadToStream(
        server: ServerConfig,
        rootKey: String,
        path: String,
        output: OutputStream,
        chunkCap: Long = 0L,
        maxTotalBytes: Long = Long.MAX_VALUE,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<Long> = withContext(Dispatchers.IO) {
        val isWs = server.controlTransport == "ws"
        val chunkLen = RecordingHelpers.chooseReadChunkSize(isWs, chunkCap)
        var offset = 0L
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            val body = buildJsonObject {
                put("path", path)
                put("offset", offset)
                put("length", chunkLen)
            }
            when (val res = callTyped(server, rootKey, "/control/danger/files/read_chunk", body, DangerFileReadChunkData.serializer())) {
                is Result.Failed -> return@withContext res
                is Result.Ok -> {
                    val chunk = res.data
                    val raw = decodeBase64(chunk.dataBase64)
                        ?: return@withContext Result.Failed(DangerZoneError.Other(appString(R.string.file_transfer_chunk_data_not_valid_base64)))
                    val chunkTotal = maxOf(chunk.totalBytes, chunk.size)
                    if (chunkTotal > 0L) total = chunkTotal
                    if (offset + raw.size > maxTotalBytes) {
                        return@withContext Result.Failed(DangerZoneError.Other(appString(R.string.danger_files_too_large_for_editor)))
                    }
                    if (raw.isNotEmpty()) output.write(raw)
                    val next = if (chunk.nextOffset > offset) chunk.nextOffset else offset + raw.size
                    onProgress(next, maxOf(total, next))
                    if (chunk.eof || (raw.isEmpty() && next >= total)) {
                        output.flush()
                        return@withContext Result.Ok(next)
                    }
                    if (next == offset) {
                        return@withContext Result.Failed(DangerZoneError.Other(appString(R.string.file_transfer_chunk_did_not_advance)))
                    }
                    offset = next
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Result.Failed(DangerZoneError.Other(appString(R.string.common_unknown_error)))
    }

    /** Writes UTF-8 text via `files/write`, or resumable `files/write_chunk` with `upload_id` + `sha256` for large edits. */
    suspend fun writeText(
        server: ServerConfig,
        rootKey: String,
        path: String,
        content: String,
        overwrite: Boolean,
        wholeFileCap: Long = 0L,
        chunkCap: Long = 0L,
        bodyCap: Long = 0L,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<DangerFileWriteData> = withContext(Dispatchers.IO) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        val isWs = server.controlTransport == "ws"
        val singleShotCap = minOf(
            if (wholeFileCap > 0L) wholeFileCap else 2L * 1024L * 1024L,
            if (isWs) 128L * 1024L else 1024L * 1024L,
        )
        if (bytes.size <= singleShotCap) {
            val body = buildJsonObject {
                put("path", path)
                put("data_base64", Base64.getEncoder().encodeToString(bytes))
                put("overwrite", overwrite)
            }
            when (val res = callTyped(server, rootKey, "/control/danger/files/write", body, DangerFileWriteData.serializer())) {
                is Result.Ok -> return@withContext res
                is Result.Failed -> {
                    val isTooLarge = res.error is DangerZoneError.Coded &&
                        res.error.code == DangerZoneError.CODE_FILE_TOO_LARGE
                    if (!isTooLarge) return@withContext res
                }
            }
        }
        // Chunked resumable upload mode via write_chunk + upload_id + final + sha256
        val sha = FileChunks.sha256Hex(bytes)
        val uploadId = PluginHelpers.deterministicUploadId(sha)
        val step = PluginHelpers.chooseUploadChunkSize(isWs, chunkCap, bodyCap)
        var offset = 0L
        val total = bytes.size.toLong()
        while (true) {
            coroutineContext.ensureActive()
            val end = minOf(offset + step.toLong(), total)
            val isFinal = end >= total
            val slice = if (end > offset) bytes.copyOfRange(offset.toInt(), end.toInt()) else ByteArray(0)
            val body = buildJsonObject {
                put("path", path)
                put("upload_id", uploadId)
                put("offset", offset)
                put("data_base64", Base64.getEncoder().encodeToString(slice))
                put("final", isFinal)
                put("overwrite", overwrite)
                if (isFinal) put("sha256", sha)
            }
            when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/files/write_chunk", body)) {
                is ControlRepository.ControlOutcome.Failure -> {
                    return@withContext Result.Failed(DangerZoneError.fromControlFailure(outcome))
                }
                is ControlRepository.ControlOutcome.Success -> {
                    onProgress(end, total)
                    if (isFinal) return@withContext Result.Ok(DangerFileWriteData(path = path, size = total))
                    offset = end
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Result.Failed(DangerZoneError.Other(appString(R.string.common_unknown_error)))
    }

    private suspend fun <T> callTyped(
        server: ServerConfig,
        rootKey: String,
        path: String,
        body: JsonObject,
        serializer: KSerializer<T>,
    ): Result<T> = when (val outcome = ControlRepository.dangerCall(server, rootKey, path, body)) {
        is ControlRepository.ControlOutcome.Success -> {
            val parsed = outcome.data?.let {
                runCatching { AppJson.json.decodeFromJsonElement(serializer, it) }.getOrNull()
            }
            if (parsed != null) Result.Ok(parsed)
            else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
        }
        is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
    }

    private fun decodeBase64(data: String): ByteArray? {
        if (data.isEmpty()) return ByteArray(0)
        return runCatching { Base64.getDecoder().decode(data) }.getOrNull()
    }

    private fun decodeUtf8(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private const val MAX_TEXT_EDITOR_BYTES: Long = 4L * 1024L * 1024L
}
