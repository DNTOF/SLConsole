// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.HostAddress
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.tls.TlsHttp
import com.dntof.slconsole.data.remote.tls.TlsRequiredResponse
import com.dntof.slconsole.data.remote.tls.TransportSession
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Collections

/**
 * Result of a single Range GET request against `/control/danger/recordings/stream`
 * (or `/control/danger/replays/stream`).
 */
sealed interface RangeFetchResult {
    data class Data(
        val bytes: ByteArray,
        val rangeStart: Long,
        val totalBytes: Long,
        val contentType: String?,
    ) : RangeFetchResult

    data class Eof(val totalBytes: Long) : RangeFetchResult

    data class Failure(val error: DangerZoneError) : RangeFetchResult
}

/** Abstraction for fetching byte ranges (allows pure JVM testing of caching & reading). */
interface ByteRangeFetcher {
    suspend fun fetchRange(start: Long, endInclusive: Long): RangeFetchResult
    fun cancelAll()
}

class DangerStreamException(val error: DangerZoneError) : IOException(error.userMessage())

/**
 * Native-TLS HTTP byte-range client for `GET /control/danger/recordings/stream` (sections 1.4 & 2.8).
 *
 * Intentionally ignores `control_transport` (always uses native TLS HTTP) and only sends the
 * root API key in the `Authorization` header (never in URL query parameters).
 */
class RecordingStreamClient(
    private val server: ServerConfig,
    private val rootKey: String,
    private val streamPath: String,
) : ByteRangeFetcher {

    private val activeCalls = Collections.synchronizedSet(HashSet<Call>())

    override suspend fun fetchRange(start: Long, endInclusive: Long): RangeFetchResult = withContext(Dispatchers.IO) {
        if (rootKey.isBlank()) {
            return@withContext RangeFetchResult.Failure(
                DangerZoneError.Other(appString(R.string.danger_zone_root_key_missing)),
            )
        }
        HostAddress.problem(server.host)?.let { problem ->
            return@withContext RangeFetchResult.Failure(DangerZoneError.Other(problem))
        }
        val rangeHeader = RecordingHelpers.buildByteRangeHeader(start, endInclusive)
        when (
            val result = TlsHttp.call(
                config = server,
                port = server.port,
                channel = TransportSession.Channel.HTTP,
                useCache = false,
            ) { client, secure ->
                executeRange(client, secure, start, endInclusive, rangeHeader)
            }
        ) {
            is TlsHttp.Result.Ready -> result.value
            is TlsHttp.Result.Blocked -> RangeFetchResult.Failure(
                DangerZoneError.from(0, null, result.failure.message, result.failure),
            )
        }
    }

    override fun cancelAll() {
        val snapshot = synchronized(activeCalls) { activeCalls.toList() }
        snapshot.forEach { runCatching { it.cancel() } }
    }

    private fun executeRange(
        client: OkHttpClient,
        secure: Boolean,
        start: Long,
        endInclusive: Long,
        rangeHeader: String,
    ): TlsHttp.Outcome<RangeFetchResult> {
        // Never transmit root API key over plaintext HTTP.
        if (!secure) {
            return TlsHttp.Outcome.Done(RangeFetchResult.Failure(DangerZoneError.TlsRequired))
        }
        val safeCredential = RootKeyValidator.sanitize(rootKey)
        val request = Request.Builder()
            .url("${server.httpOrigin(true)}$streamPath")
            .header("Authorization", "Bearer $safeCredential")
            .header("Range", rangeHeader)
            .get()
            .build()
        val call = client.newCall(request)
        activeCalls.add(call)
        try {
            call.execute().use { response ->
                val status = response.code
                if (status == 206) {
                    val cr = RecordingHelpers.parseContentRange(response.header("Content-Range"))
                    val rawBytes = response.body?.bytes() ?: ByteArray(0)
                    val rangeStart = cr?.start ?: start
                    val total = cr?.total ?: (rangeStart + rawBytes.size)
                    return TlsHttp.Outcome.Done(
                        RangeFetchResult.Data(
                            bytes = rawBytes,
                            rangeStart = rangeStart,
                            totalBytes = total,
                            contentType = response.header("Content-Type"),
                        ),
                    )
                }
                if (status == 200) {
                    val rawBytes = response.body?.bytes() ?: ByteArray(0)
                    val total = response.header("Content-Length")?.toLongOrNull() ?: rawBytes.size.toLong()
                    if (start >= rawBytes.size) {
                        return TlsHttp.Outcome.Done(RangeFetchResult.Eof(total))
                    }
                    val sliceEnd = minOf(endInclusive + 1L, rawBytes.size.toLong()).toInt()
                    val slice = rawBytes.copyOfRange(start.toInt(), sliceEnd)
                    return TlsHttp.Outcome.Done(
                        RangeFetchResult.Data(
                            bytes = slice,
                            rangeStart = start,
                            totalBytes = total,
                            contentType = response.header("Content-Type"),
                        ),
                    )
                }
                val text = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                if (TlsRequiredResponse.matches(status, text)) {
                    return TlsHttp.Outcome.UpgradeRequired
                }
                if (status == 416) {
                    val cr = RecordingHelpers.parseContentRange(response.header("Content-Range"))
                    val total = cr?.total
                    if (total != null && start >= total) {
                        return TlsHttp.Outcome.Done(RangeFetchResult.Eof(total))
                    }
                }
                val obj = runCatching { AppJson.json.parseToJsonElement(text) }.getOrNull() as? JsonObject
                val dataObj = obj?.get("data") as? JsonObject
                val errorObj = obj?.get("error") as? JsonObject
                val code = (dataObj?.get("code") as? JsonPrimitive)?.content
                    ?: (obj?.get("code") as? JsonPrimitive)?.content
                    ?: (errorObj?.get("code") as? JsonPrimitive)?.content
                val msg = (obj?.get("message") as? JsonPrimitive)?.content ?: "HTTP $status"
                return TlsHttp.Outcome.Done(
                    RangeFetchResult.Failure(
                        DangerZoneError.from(
                            status = status,
                            code = code,
                            message = msg,
                            tls = null,
                            errorData = dataObj ?: errorObj,
                        ),
                    ),
                )
            }
        } finally {
            activeCalls.remove(call)
        }
    }
}

/**
 * Block-aligned LRU reader over a [ByteRangeFetcher].
 * Keeps memory bounded (`maxCachedBlocks * blockSizeBytes`, default 8 * 128 KiB = 1 MiB)
 * while translating random-access reads from `MediaDataSource` into single HTTP `Range` fetches.
 */
class BlockCacheRangeReader(
    private val fetcher: ByteRangeFetcher,
    val blockSizeBytes: Int = DEFAULT_BLOCK_SIZE,
    private val maxCachedBlocks: Int = DEFAULT_MAX_BLOCKS,
) {
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<Long, ByteArray>(maxCachedBlocks + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean =
            size > maxCachedBlocks
    }

    @Volatile
    var totalBytes: Long = -1L
        private set

    @Volatile
    var lastError: DangerZoneError? = null
        private set

    @Volatile
    private var closed: Boolean = false

    /**
     * Probes the stream by fetching block 0 (`Range: bytes=0-<blockSize-1>`).
     * Validates access/TLS/error codes upfront and pre-populates the WAV header block in cache.
     */
    suspend fun probe(): Result<Long> {
        if (closed) return Result.failure(IOException("Stream closed"))
        val end = blockSizeBytes.toLong() - 1L
        return when (val fetched = fetcher.fetchRange(0L, end)) {
            is RangeFetchResult.Data -> {
                totalBytes = fetched.totalBytes
                lastError = null
                if (fetched.rangeStart == 0L && fetched.bytes.isNotEmpty()) {
                    putBlock(0L, fetched.bytes)
                }
                Result.success(fetched.totalBytes)
            }
            is RangeFetchResult.Eof -> {
                totalBytes = fetched.totalBytes
                lastError = null
                Result.success(fetched.totalBytes)
            }
            is RangeFetchResult.Failure -> {
                lastError = fetched.error
                Result.failure(DangerStreamException(fetched.error))
            }
        }
    }

    /** Pre-fetches the block containing [byteOffset] (used when seeking via byte/time mapping 2.4). */
    suspend fun prewarmOffset(byteOffset: Long): Result<Unit> {
        if (closed) return Result.failure(IOException("Stream closed"))
        val total = totalBytes
        if (total >= 0L && byteOffset >= total) return Result.success(Unit)
        val blockIndex = (byteOffset.coerceAtLeast(0L)) / blockSizeBytes.toLong()
        if (getBlock(blockIndex) != null) return Result.success(Unit)
        return fetchBlock(blockIndex).map { Unit }
    }

    /** Blocking random-access read matching `MediaDataSource.readAt` semantics (-1 on EOF). */
    fun readAtBlocking(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed) return -1
        if (size <= 0) return 0
        if (position < 0L) throw IOException("Negative read position: $position")
        val knownTotal = totalBytes
        if (knownTotal >= 0L && position >= knownTotal) return -1

        val blockIndex = position / blockSizeBytes.toLong()
        val blockStart = blockIndex * blockSizeBytes.toLong()
        val block = getBlock(blockIndex) ?: runBlocking(Dispatchers.IO) {
            fetchBlock(blockIndex).getOrElse { err ->
                if (err is IOException) throw err
                throw IOException(err.message ?: "Range read failed", err)
            }
        }

        if (block.isEmpty()) return -1
        val offsetInBlock = (position - blockStart).toInt()
        if (offsetInBlock < 0 || offsetInBlock >= block.size) return -1
        val toCopy = minOf(size, block.size - offsetInBlock)
        System.arraycopy(block, offsetInBlock, buffer, offset, toCopy)
        return toCopy
    }

    fun close() {
        closed = true
        fetcher.cancelAll()
        synchronized(cacheLock) {
            cache.clear()
        }
    }

    private suspend fun fetchBlock(blockIndex: Long): Result<ByteArray> {
        val blockStart = blockIndex * blockSizeBytes.toLong()
        val knownTotal = totalBytes
        val rawEnd = blockStart + blockSizeBytes.toLong() - 1L
        val blockEnd = if (knownTotal > 0L) minOf(rawEnd, knownTotal - 1L) else rawEnd
        if (knownTotal >= 0L && blockStart >= knownTotal) {
            return Result.success(ByteArray(0))
        }
        return when (val res = fetcher.fetchRange(blockStart, blockEnd)) {
            is RangeFetchResult.Data -> {
                if (res.totalBytes >= 0L) totalBytes = res.totalBytes
                lastError = null
                if (res.rangeStart == blockStart) {
                    putBlock(blockIndex, res.bytes)
                    Result.success(res.bytes)
                } else {
                    // Fallback if server returned a wider/different start range.
                    val delta = (blockStart - res.rangeStart).toInt().coerceAtLeast(0)
                    val slice = if (delta < res.bytes.size) {
                        res.bytes.copyOfRange(delta, minOf(res.bytes.size, delta + blockSizeBytes))
                    } else {
                        ByteArray(0)
                    }
                    if (slice.isNotEmpty()) putBlock(blockIndex, slice)
                    Result.success(slice)
                }
            }
            is RangeFetchResult.Eof -> {
                if (res.totalBytes >= 0L) totalBytes = res.totalBytes
                Result.success(ByteArray(0))
            }
            is RangeFetchResult.Failure -> {
                lastError = res.error
                Result.failure(DangerStreamException(res.error))
            }
        }
    }

    private fun getBlock(blockIndex: Long): ByteArray? = synchronized(cacheLock) { cache[blockIndex] }

    private fun putBlock(blockIndex: Long, bytes: ByteArray) {
        synchronized(cacheLock) {
            cache[blockIndex] = bytes
        }
    }

    companion object {
        const val DEFAULT_BLOCK_SIZE: Int = 128 * 1024
        const val DEFAULT_MAX_BLOCKS: Int = 8
    }
}
