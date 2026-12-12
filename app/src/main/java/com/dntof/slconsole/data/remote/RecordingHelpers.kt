// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.data.model.RecordingParticipant
import com.dntof.slconsole.data.model.RecordingSegment
import com.dntof.slconsole.data.model.RecordingSummary
import com.dntof.slconsole.data.model.RecordingTimelineData
import java.net.URLEncoder
import kotlin.math.roundToLong

/**
 * Pure helpers for SLDataAPI 2.6.4 Voice Recordings (sections 1.3, 1.4, 2.2, 2.4, 2.8).
 * Kept free of Android framework dependencies so every calculation can be JVM unit-tested.
 */
object RecordingHelpers {
    const val WAV_HEADER_BYTES: Long = 44L
    const val SAMPLE_RATE_HZ: Long = 48_000L
    const val SAMPLES_PER_MS: Long = 48L
    const val BYTES_PER_SAMPLE: Long = 2L
    const val BYTES_PER_MS: Long = SAMPLE_RATE_HZ * BYTES_PER_SAMPLE / 1000L // 96 bytes/ms

    const val DEFAULT_RECORDING_CHUNK_CAP: Long = 4L * 1024L * 1024L
    const val MIN_RECORDING_CHUNK_BYTES: Long = 64L * 1024L
    const val MAX_RECORDING_CHUNK_BYTES: Long = 16L * 1024L * 1024L
    const val DEFAULT_HTTP_READ_CHUNK: Int = 512 * 1024
    const val MAX_WS_READ_CHUNK: Int = 160 * 1024 // stays comfortably under 256 KiB WS frame cap after base64

    private val RECORDING_ID_REGEX = Regex("^voice_round_[0-9]{1,9}_[0-9]{8}_[0-9]{6}$")
    private val TRACK_ID_REGEX = Regex("^(p[0-9]{1,9}|n[0-9]{1,10})$")
    private val CONTENT_RANGE_BYTES_REGEX = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$", RegexOption.IGNORE_CASE)
    private val CONTENT_RANGE_UNSATISFIED_REGEX = Regex("^bytes\\s+\\*/(\\d+)$", RegexOption.IGNORE_CASE)

    data class ContentRange(
        val start: Long?,
        val end: Long?,
        val total: Long?,
    )

    data class SpeakerLane(
        val trackId: String,
        val playerId: Int,
        val nickname: String,
        val userid: String,
        val speakingMs: Long,
        val segments: List<RecordingSegment>,
    )

    fun isValidRecordingId(id: String): Boolean = RECORDING_ID_REGEX.matches(id)

    fun isValidTrackId(trackId: String): Boolean = TRACK_ID_REGEX.matches(trackId)

    /** Total PCM sample count for deterministic 48 kHz mono mix WAV (section 2.4). */
    fun totalMixSamples(durationMs: Long): Long = durationMs.coerceAtLeast(0L) * SAMPLES_PER_MS

    /** Total byte size for deterministic 48 kHz / 16-bit / mono mix WAV: 44 + round(duration_ms * 48) * 2. */
    fun totalMixBytes(durationMs: Long): Long = WAV_HEADER_BYTES + totalMixSamples(durationMs) * BYTES_PER_SAMPLE

    /** Maps round wall-clock time (ms) to WAV byte offset: `44 + round(t_ms * 48) * 2` (section 2.4). */
    fun msToByteOffset(tMs: Long): Long =
        WAV_HEADER_BYTES + tMs.coerceAtLeast(0L) * SAMPLES_PER_MS * BYTES_PER_SAMPLE

    /** Maps fractional milliseconds to 2-byte aligned WAV byte offset: `44 + round(t_ms * 48) * 2`. */
    fun msToByteOffset(tMs: Double): Long {
        val clamped = if (tMs.isFinite() && tMs > 0.0) tMs else 0.0
        return WAV_HEADER_BYTES + (clamped * SAMPLES_PER_MS).roundToLong() * BYTES_PER_SAMPLE
    }

    /** Maps WAV byte offset `b >= 44` to PCM sample index `(b - 44) / 2` (section 2.4). */
    fun byteOffsetToSample(byteOffset: Long): Long =
        if (byteOffset <= WAV_HEADER_BYTES) 0L else (byteOffset - WAV_HEADER_BYTES) / BYTES_PER_SAMPLE

    /** Maps WAV byte offset `b >= 44` to milliseconds `(b - 44) / 96` (section 2.4). */
    fun byteOffsetToMs(byteOffset: Long): Long =
        if (byteOffset <= WAV_HEADER_BYTES) 0L else (byteOffset - WAV_HEADER_BYTES) / BYTES_PER_MS

    /**
     * Maps target [tMs] to a 2-byte PCM sample-aligned byte offset clamped within `[44, max(44, totalBytes)]`.
     * When [totalBytes] is larger than 44, guarantees the returned offset is <= totalBytes and even.
     */
    fun clampedMsToByteOffset(tMs: Long, totalBytes: Long): Long {
        val maxOffset = totalBytes.coerceAtLeast(WAV_HEADER_BYTES)
        val raw = msToByteOffset(tMs).coerceIn(WAV_HEADER_BYTES, maxOffset)
        val delta = raw - WAV_HEADER_BYTES
        return WAV_HEADER_BYTES + (delta - (delta % BYTES_PER_SAMPLE))
    }

    /** Builds a single HTTP byte-range header `bytes=start-end` or `bytes=start-` (section 1.4). */
    fun buildByteRangeHeader(start: Long, endInclusive: Long? = null): String {
        require(start >= 0L) { "Range start must be >= 0, was $start" }
        if (endInclusive != null) {
            require(endInclusive >= start) { "Range end ($endInclusive) must be >= start ($start)" }
            return "bytes=$start-$endInclusive"
        }
        return "bytes=$start-"
    }

    /** Builds an HTTP suffix byte-range header `bytes=-n` (section 1.4). */
    fun buildSuffixRangeHeader(suffixBytes: Long): String {
        require(suffixBytes > 0L) { "Suffix range length must be > 0, was $suffixBytes" }
        return "bytes=-$suffixBytes"
    }

    /** Parses `Content-Range: bytes <start>-<end>/<total|*>` or `bytes * /<total>` (section 1.4). */
    fun parseContentRange(header: String?): ContentRange? {
        val trimmed = header?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        CONTENT_RANGE_BYTES_REGEX.matchEntire(trimmed)?.let { m ->
            val start = m.groupValues[1].toLongOrNull() ?: return null
            val end = m.groupValues[2].toLongOrNull() ?: return null
            val totalStr = m.groupValues[3]
            val total = if (totalStr == "*") null else totalStr.toLongOrNull() ?: return null
            if (end < start) return null
            return ContentRange(start = start, end = end, total = total)
        }
        CONTENT_RANGE_UNSATISFIED_REGEX.matchEntire(trimmed)?.let { m ->
            val total = m.groupValues[1].toLongOrNull() ?: return null
            return ContentRange(start = null, end = null, total = total)
        }
        return null
    }

    /**
     * Builds the relative path + query string for `GET/HEAD /control/danger/recordings/stream` (section 2.8).
     * Never embeds any API key or credential in the query string.
     */
    fun buildStreamPath(
        id: String,
        file: String,
        trackId: String? = null,
        include: List<String> = emptyList(),
        exclude: List<String> = emptyList(),
        tMs: Long? = null,
    ): String {
        val params = ArrayList<String>(6)
        params += "id=${encodeQuery(id)}"
        params += "file=${encodeQuery(file)}"
        if (file == "track" && !trackId.isNullOrBlank()) {
            params += "track_id=${encodeQuery(trackId)}"
        }
        if (file == "mix") {
            val cleanInclude = include.map { it.trim() }.filter { it.isNotEmpty() }
            val cleanExclude = exclude.map { it.trim() }.filter { it.isNotEmpty() }
            if (cleanInclude.isNotEmpty()) {
                params += "include=${encodeQuery(cleanInclude.joinToString(","))}"
            }
            if (cleanExclude.isNotEmpty()) {
                params += "exclude=${encodeQuery(cleanExclude.joinToString(","))}"
            }
        }
        if ((file == "mix" || file == "track") && tMs != null && tMs >= 0L) {
            params += "t_ms=$tMs"
        }
        return "/control/danger/recordings/stream?${params.joinToString("&")}"
    }

    /** Chooses a safe `read_chunk` length respecting server cap and WS 256 KiB frame cap (section 1.3). */
    fun chooseReadChunkSize(isWebSocket: Boolean, serverCapBytes: Long): Int {
        val effectiveCap = if (serverCapBytes > 0L) {
            serverCapBytes.coerceIn(MIN_RECORDING_CHUNK_BYTES, MAX_RECORDING_CHUNK_BYTES)
        } else {
            DEFAULT_RECORDING_CHUNK_CAP
        }
        return if (isWebSocket) {
            minOf(effectiveCap, MAX_WS_READ_CHUNK.toLong()).toInt()
        } else {
            minOf(effectiveCap, DEFAULT_HTTP_READ_CHUNK.toLong()).toInt()
        }
    }

    /** Matches server `Content-Disposition` filename conventions (section 2.8 & 2.7). */
    fun suggestedDownloadName(id: String, file: String, trackId: String? = null): String = when (file) {
        "mix" -> "$id.mix.wav"
        "track" -> "$id.player_${trackId.orEmpty()}.wav"
        "zip" -> "$id.zip"
        "speakers" -> "$id.speakers.json"
        else -> "$id.$file"
    }

    fun mimeTypeForFile(file: String): String = when (file) {
        "mix", "track" -> "audio/wav"
        "zip" -> "application/zip"
        "speakers" -> "application/json"
        else -> "application/octet-stream"
    }

    /** Groups timeline participants and segments into ordered lanes for horizontal timeline rendering. */
    fun buildSpeakerLanes(timeline: RecordingTimelineData): List<SpeakerLane> {
        val segmentsByTrack = timeline.segments.groupBy { seg ->
            seg.trackId.ifBlank { "p${seg.playerId}" }
        }
        val lanes = LinkedHashMap<String, SpeakerLane>()
        timeline.participants.forEach { p: RecordingParticipant ->
            val key = p.trackId.ifBlank { "p${p.playerId}" }
            val segs = segmentsByTrack[key].orEmpty().sortedBy { it.startMs }
            lanes[key] = SpeakerLane(
                trackId = key,
                playerId = p.playerId,
                nickname = p.nickname.ifBlank { key },
                userid = p.userid,
                speakingMs = p.speakingMs,
                segments = segs,
            )
        }
        segmentsByTrack.forEach { (key, segs) ->
            if (key !in lanes) {
                val first = segs.first()
                lanes[key] = SpeakerLane(
                    trackId = key,
                    playerId = first.playerId,
                    nickname = first.nickname.ifBlank { key },
                    userid = first.userid,
                    speakingMs = segs.sumOf { (it.endMs - it.startMs).coerceAtLeast(0L) },
                    segments = segs.sortedBy { it.startMs },
                )
            }
        }
        return lanes.values.toList()
    }

    /**
     * What the recordings screen may preview or download for one list item.
     * Live mix requires a finalized `player_tracks` round with `mix_available`.
     * Legacy 2.6.3 archives (`legacy_channels` or `mix_available: false`) keep ZIP download only.
     */
    data class PlaybackPlan(
        val previewMix: Boolean,
        val previewTracks: Boolean,
        val downloadMix: Boolean,
        val downloadTracks: Boolean,
        val downloadSpeakers: Boolean,
        val downloadZip: Boolean,
        val legacyZipOnly: Boolean,
    )

    fun playbackPlan(summary: RecordingSummary): PlaybackPlan {
        val legacy = summary.isLegacyChannels
        val playerTracks = summary.isPlayerTracks
        val previewMix = summary.finalized && summary.mixAvailable && playerTracks && !legacy
        val previewTracks = summary.finalized && playerTracks && !legacy && summary.tracks.isNotEmpty()
        val downloadZip = summary.finalized && summary.files.zip != null
        return PlaybackPlan(
            previewMix = previewMix,
            previewTracks = previewTracks,
            downloadMix = previewMix,
            downloadTracks = previewTracks,
            downloadSpeakers = summary.finalized && summary.speakersAvailable && playerTracks && !legacy,
            downloadZip = downloadZip,
            legacyZipOnly = summary.finalized && !previewMix && downloadZip,
        )
    }

    /** `speakers.json` v2 player-track timeline (section 2.3). */
    fun isSpeakersV2(timeline: RecordingTimelineData): Boolean =
        timeline.version >= 2 && timeline.layout == RecordingSummary.LAYOUT_PLAYER_TRACKS

/** Formats milliseconds as `mm:ss` or `h:mm:ss`. */
    fun formatMillis(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
