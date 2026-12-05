// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaPlayer
import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android [MediaDataSource] backed by [BlockCacheRangeReader] so [MediaPlayer] streams
 * `/control/danger/recordings/stream` using HTTP `Range` and `Authorization: Bearer <rootKey>`
 * without adding third-party media dependencies or leaking credentials into URLs.
 */
class RangeMediaDataSource(
    private val reader: BlockCacheRangeReader,
) : MediaDataSource() {
    override fun getSize(): Long = reader.totalBytes

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int =
        reader.readAtBlocking(position, buffer, offset, size)

    override fun close() {
        reader.close()
    }
}

/**
 * Stateful in-app WAV preview player for finalized recordings (mix or single track).
 * Uses [MediaPlayer] + [RangeMediaDataSource] and 2.4 byte<->ms mapping for seeking.
 */
class RecordingAudioPlayer {
    enum class PlaybackState { IDLE, LOADING, PLAYING, PAUSED, ENDED, ERROR }

    data class UiState(
        val state: PlaybackState = PlaybackState.IDLE,
        val sourceKey: String = "",
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val totalBytes: Long = 0L,
        val errorMessage: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var reader: BlockCacheRangeReader? = null
    private var loadJob: Job? = null
    private var seekJob: Job? = null
    private var pollJob: Job? = null
    private var sessionToken: Long = 0L

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    /**
     * Loads and starts playing a finalized recording stream (`mix` or `track`),
     * optionally starting at [startMs] using 2.4 byte/time mapping.
     */
    fun playStream(
        server: ServerConfig,
        rootKey: String,
        streamPath: String,
        sourceKey: String,
        hintDurationMs: Long,
        startMs: Long = 0L,
    ) {
        stopInternal(resetState = false)
        val token = ++sessionToken
        _uiState.value = UiState(
            state = PlaybackState.LOADING,
            sourceKey = sourceKey,
            positionMs = startMs.coerceAtLeast(0L),
            durationMs = hintDurationMs.coerceAtLeast(0L),
        )

        loadJob = scope.launch {
            val streamClient = RecordingStreamClient(server, rootKey, streamPath)
            val newReader = BlockCacheRangeReader(streamClient)
            reader = newReader

            val probeResult = withContext(Dispatchers.IO) { newReader.probe() }
            if (token != sessionToken) {
                newReader.close()
                return@launch
            }
            val totalBytes = probeResult.getOrElse { err ->
                val msg = (err as? DangerStreamException)?.error?.userMessage()
                    ?: err.message
                    ?: appString(R.string.common_unknown_error)
                _uiState.value = _uiState.value.copy(state = PlaybackState.ERROR, errorMessage = msg)
                newReader.close()
                reader = null
                return@launch
            }

            val derivedDuration = RecordingHelpers.byteOffsetToMs(totalBytes)
            val effectiveDuration = if (derivedDuration > 0L) derivedDuration else hintDurationMs.coerceAtLeast(0L)
            if (startMs > 0L) {
                val seekByte = RecordingHelpers.clampedMsToByteOffset(startMs, totalBytes)
                withContext(Dispatchers.IO) { newReader.prewarmOffset(seekByte) }
                if (token != sessionToken) {
                    newReader.close()
                    return@launch
                }
            }

            val dataSource = RangeMediaDataSource(newReader)
            val player = MediaPlayer()
            mediaPlayer = player
            try {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                player.setDataSource(dataSource)
                player.setOnPreparedListener { mp ->
                    if (token != sessionToken) return@setOnPreparedListener
                    val mpDuration = mp.duration.toLong().takeIf { it > 0L } ?: effectiveDuration
                    val clampedStart = startMs.coerceIn(0L, mpDuration.coerceAtLeast(0L))
                    if (clampedStart > 0L) {
                        runCatching { mp.seekTo(clampedStart.toInt()) }
                    }
                    runCatching { mp.start() }
                    _uiState.value = UiState(
                        state = PlaybackState.PLAYING,
                        sourceKey = sourceKey,
                        positionMs = clampedStart,
                        durationMs = mpDuration,
                        totalBytes = totalBytes,
                    )
                    startPositionPolling(token)
                }
                player.setOnCompletionListener {
                    if (token != sessionToken) return@setOnCompletionListener
                    pollJob?.cancel()
                    val cur = _uiState.value
                    _uiState.value = cur.copy(
                        state = PlaybackState.ENDED,
                        positionMs = cur.durationMs,
                    )
                }
                player.setOnErrorListener { _, what, extra ->
                    if (token != sessionToken) return@setOnErrorListener true
                    pollJob?.cancel()
                    val msg = newReader.lastError?.userMessage()
                        ?: appString(R.string.danger_recordings_playback_failed, "$what/$extra")
                    _uiState.value = _uiState.value.copy(
                        state = PlaybackState.ERROR,
                        errorMessage = msg,
                    )
                    true
                }
                player.prepareAsync()
            } catch (e: Exception) {
                val msg = newReader.lastError?.userMessage()
                    ?: e.message
                    ?: appString(R.string.common_unknown_error)
                _uiState.value = _uiState.value.copy(state = PlaybackState.ERROR, errorMessage = msg)
                stopInternal(resetState = false)
            }
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        val cur = _uiState.value
        when (cur.state) {
            PlaybackState.PLAYING -> {
                runCatching { mp.pause() }
                pollJob?.cancel()
                _uiState.value = cur.copy(
                    state = PlaybackState.PAUSED,
                    positionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(cur.positionMs),
                )
            }
            PlaybackState.PAUSED -> {
                runCatching { mp.start() }
                _uiState.value = cur.copy(state = PlaybackState.PLAYING)
                startPositionPolling(sessionToken)
            }
            PlaybackState.ENDED -> {
                runCatching {
                    mp.seekTo(0)
                    mp.start()
                }
                _uiState.value = cur.copy(state = PlaybackState.PLAYING, positionMs = 0L)
                startPositionPolling(sessionToken)
            }
            else -> Unit
        }
    }

    /** Seeks to [targetMs] using section 2.4 byte<->ms mapping to pre-warm the exact target Range block. */
    fun seekToMs(targetMs: Long) {
        val mp = mediaPlayer ?: return
        val activeReader = reader ?: return
        val cur = _uiState.value
        if (cur.state != PlaybackState.PLAYING && cur.state != PlaybackState.PAUSED && cur.state != PlaybackState.ENDED) {
            return
        }
        val clampedMs = targetMs.coerceIn(0L, cur.durationMs.coerceAtLeast(0L))
        val targetByte = RecordingHelpers.clampedMsToByteOffset(clampedMs, cur.totalBytes)
        val alignedMs = RecordingHelpers.byteOffsetToMs(targetByte).coerceIn(0L, cur.durationMs.coerceAtLeast(0L))
        val token = sessionToken
        _uiState.value = cur.copy(positionMs = alignedMs)

        seekJob?.cancel()
        seekJob = scope.launch {
            withContext(Dispatchers.IO) {
                activeReader.prewarmOffset(targetByte)
            }
            if (token != sessionToken) return@launch
            runCatching {
                mp.seekTo(alignedMs.toInt())
                if (cur.state == PlaybackState.ENDED) {
                    mp.start()
                    _uiState.value = _uiState.value.copy(state = PlaybackState.PLAYING, positionMs = alignedMs)
                    startPositionPolling(token)
                }
            }
        }
    }

    fun stop() {
        stopInternal(resetState = true)
    }

    fun release() {
        stopInternal(resetState = true)
        scope.cancel()
    }

    private fun startPositionPolling(token: Long) {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive && token == sessionToken) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (playing) {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_uiState.value.positionMs)
                    _uiState.value = _uiState.value.copy(positionMs = pos.coerceAtLeast(0L))
                }
                delay(200L)
            }
        }
    }

    private fun stopInternal(resetState: Boolean) {
        sessionToken++
        loadJob?.cancel()
        loadJob = null
        seekJob?.cancel()
        seekJob = null
        pollJob?.cancel()
        pollJob = null
        val oldReader = reader
        reader = null
        oldReader?.close()
        val oldPlayer = mediaPlayer
        mediaPlayer = null
        if (oldPlayer != null) {
            runCatching { oldPlayer.stop() }
            runCatching { oldPlayer.release() }
        }
        if (resetState) {
            _uiState.value = UiState()
        }
    }
}
