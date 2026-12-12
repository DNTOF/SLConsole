// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** File reference inside `recordings/list` item `files` object (section 2.5). */
@Serializable
data class RecordingFileRef(
    val file: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0,
)

/** Fixed `{ zip, speakers }` file descriptor in `recordings/list` (section 2.5). */
@Serializable
data class RecordingFilesMap(
    val zip: RecordingFileRef? = null,
    val speakers: RecordingFileRef? = null,
)

/** Per-speaker summary in `recordings/list` and `speakers.json` v2 (sections 2.3 & 2.5). */
@Serializable
data class RecordingParticipant(
    @SerialName("player_id") val playerId: Int = 0,
    val userid: String = "",
    val nickname: String = "",
    @SerialName("track_id") val trackId: String = "",
    val segments: Int = 0,
    @SerialName("speaking_ms") val speakingMs: Long = 0,
)

/** Per-speaker raw WAV track descriptor in `recordings/list` and `speakers.json` v2 (sections 2.3 & 2.5). */
@Serializable
data class RecordingTrackInfo(
    @SerialName("track_id") val trackId: String = "",
    @SerialName("player_id") val playerId: Int = 0,
    val userid: String = "",
    val nickname: String = "",
    val file: String? = null,
    val samples: Long = 0,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val sha256: String? = null,
)

/** Single round entry returned by `POST /control/danger/recordings/list` (section 2.5). */
@Serializable
data class RecordingSummary(
    val id: String = "",
    @SerialName("round_number") val roundNumber: Int = 0,
    @SerialName("started_at") val startedAt: String = "",
    val finalized: Boolean = false,
    val layout: String? = null,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val sha256: String? = null,
    @SerialName("mix_available") val mixAvailable: Boolean = false,
    @SerialName("speakers_available") val speakersAvailable: Boolean = false,
    val participants: List<RecordingParticipant> = emptyList(),
    val tracks: List<RecordingTrackInfo> = emptyList(),
    val files: RecordingFilesMap = RecordingFilesMap(),
) {
    val isLegacyChannels: Boolean get() = layout == LAYOUT_LEGACY_CHANNELS
    val isPlayerTracks: Boolean get() = layout == LAYOUT_PLAYER_TRACKS

    companion object {
        const val LAYOUT_PLAYER_TRACKS = "player_tracks"
        const val LAYOUT_LEGACY_CHANNELS = "legacy_channels"
    }
}

/** Response `data` of `POST /control/danger/recordings/list` (section 2.5). */
@Serializable
data class RecordingListData(
    @SerialName("dir_configured") val dirConfigured: Boolean = false,
    @SerialName("recording_enabled") val recordingEnabled: Boolean = false,
    val count: Int = 0,
    val recordings: List<RecordingSummary> = emptyList(),
)

/** Audio format metadata inside `speakers.json` v2 (section 2.3). */
@Serializable
data class RecordingAudioMeta(
    @SerialName("sample_rate") val sampleRate: Int = 48000,
    val channels: Int = 1,
    @SerialName("bits_per_sample") val bitsPerSample: Int = 16,
    val format: String = "wav_pcm_s16le",
    @SerialName("data_offset") val dataOffset: Int = 44,
)

/** Held item in a deduplicated speaker snapshot (section 2.3). */
@Serializable
data class RecordingSnapshotItem(
    @SerialName("item_code") val itemCode: String = "",
    val item: String = "",
    val serial: Int? = null,
)

/** Deduplicated in-game state snapshot referenced by segment `snapshot_id` (section 2.3). */
@Serializable
data class RecordingSpeakerSnapshot(
    @SerialName("player_id") val playerId: Int = 0,
    val userid: String = "",
    val nickname: String = "",
    @SerialName("role_code") val roleCode: String = "",
    val role: String = "",
    @SerialName("team_code") val teamCode: String = "",
    val team: String = "",
    @SerialName("zone_code") val zoneCode: String = "",
    val zone: String = "",
    @SerialName("room_code") val roomCode: String = "",
    val room: String = "",
    val health: Double? = null,
    val items: List<RecordingSnapshotItem> = emptyList(),
)

/** Wall-clock placement anchor inside a speaking segment (section 2.3). */
@Serializable
data class RecordingSegmentPart(
    @SerialName("start_ms") val startMs: Long = 0,
    @SerialName("sample_offset") val sampleOffset: Long = 0,
    @SerialName("sample_count") val sampleCount: Long = 0,
)

/** Speaking segment inside `speakers.json` v2 / `recordings/timeline` (sections 2.3 & 2.6). */
@Serializable
data class RecordingSegment(
    @SerialName("start_ms") val startMs: Long = 0,
    @SerialName("end_ms") val endMs: Long = 0,
    @SerialName("player_id") val playerId: Int = 0,
    val nickname: String = "",
    val userid: String = "",
    @SerialName("track_id") val trackId: String = "",
    @SerialName("channel_code") val channelCode: String = "",
    @SerialName("snapshot_id") val snapshotId: String? = null,
    @SerialName("sample_offset") val sampleOffset: Long = 0,
    @SerialName("sample_count") val sampleCount: Long = 0,
    @SerialName("byte_offset") val byteOffset: Long = 0,
    @SerialName("byte_length") val byteLength: Long = 0,
    val parts: List<RecordingSegmentPart> = emptyList(),
)

/** Response `data` of `POST /control/danger/recordings/timeline` (sections 2.3 & 2.6). */
@Serializable
data class RecordingTimelineData(
    val version: Int = 2,
    val layout: String = "",
    @SerialName("round_number") val roundNumber: Int = 0,
    @SerialName("started_at") val startedAt: String = "",
    val timebase: String = "round_wall_ms",
    @SerialName("duration_ms") val durationMs: Long = 0,
    val audio: RecordingAudioMeta = RecordingAudioMeta(),
    val tracks: List<RecordingTrackInfo> = emptyList(),
    val snapshots: Map<String, RecordingSpeakerSnapshot> = emptyMap(),
    val segments: List<RecordingSegment> = emptyList(),
    val participants: List<RecordingParticipant> = emptyList(),
    @SerialName("unknown_ids") val unknownIds: List<String> = emptyList(),
)

/** Response `data` of `POST /control/danger/recordings/read_chunk` (sections 1.3 & 2.7). */
@Serializable
data class RecordingChunkData(
    val id: String = "",
    val file: String = "",
    val offset: Long = 0,
    val length: Int = 0,
    @SerialName("next_offset") val nextOffset: Long = 0,
    @SerialName("total_bytes") val totalBytes: Long = 0,
    val eof: Boolean = false,
    @SerialName("data_base64") val dataBase64: String = "",
    @SerialName("content_type") val contentType: String = "",
    @SerialName("track_id") val trackId: String? = null,
    @SerialName("unknown_ids") val unknownIds: List<String> = emptyList(),
)
