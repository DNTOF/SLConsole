// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Single round entry in `POST /control/danger/replays/list` (section 4.5). */
@Serializable
data class ReplaySummary(
    val id: String = "",
    @SerialName("round_number") val roundNumber: Int = 0,
    @SerialName("started_at") val startedAt: String = "",
    val finalized: Boolean = false,
    @SerialName("duration_ms") val durationMs: Long = 0,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val sha256: String? = null,
    @SerialName("frame_count") val frameCount: Int = 0,
    @SerialName("player_count") val playerCount: Int = 0,
    val truncated: Boolean = false,
    val beta: Boolean = true,
)

/** Response `data` of `POST /control/danger/replays/list` (section 4.5). */
@Serializable
data class ReplayListData(
    @SerialName("dir_configured") val dirConfigured: Boolean = false,
    @SerialName("recording_enabled") val recordingEnabled: Boolean = false,
    val count: Int = 0,
    val items: List<ReplaySummary> = emptyList(),
)

/** Player summary entry in `map.json` (section 4.3). */
@Serializable
data class ReplayPlayerMeta(
    @SerialName("player_id") val playerId: Int = 0,
    val userid: String = "",
    val nickname: String = "",
)

/** 2D world bounds inside `map.json` layout object (section 4.3). */
@Serializable
data class ReplayBounds(
    @SerialName("min_x") val minX: Double = 0.0,
    @SerialName("max_x") val maxX: Double = 0.0,
    @SerialName("min_z") val minZ: Double = 0.0,
    @SerialName("max_z") val maxZ: Double = 0.0,
)

/** Layout snapshot captured by `MapLayoutService.GetLayout()` in `map.json` (section 4.3). */
@Serializable
data class ReplayLayoutMeta(
    val seed: Int? = null,
    val ready: Boolean = false,
    val count: Int = 0,
    val bounds: ReplayBounds? = null,
    val rooms: List<JsonElement> = emptyList(),
)

/** Room entry captured by `MapLayoutService.ExportRooms()` in `map.json` (sections 4.2 & 4.3). */
@Serializable
data class ReplayRoomMeta(
    val name: String = "",
    val zone: String = "",
    val shape: String = "",
    val gx: Int? = null,
    val gz: Int? = null,
    @SerialName("rot_y") val rotY: Double = 0.0,
    val x: Double = 0.0,
    val z: Double = 0.0,
    val y: Double = 0.0,
)

/** Response `data` of `POST /control/danger/replays/map` (`map.json`, sections 4.3 & 4.7). */
@Serializable
data class ReplayMapData(
    val version: Int = 1,
    @SerialName("coord_space") val coordSpace: String = "unity_world_xz",
    val units: String = "meters",
    @SerialName("tick_ms") val tickMs: Int = 200,
    @SerialName("keyframe_ms") val keyframeMs: Int = 5000,
    @SerialName("round_number") val roundNumber: Int = 0,
    @SerialName("started_at") val startedAt: String = "",
    @SerialName("duration_ms") val durationMs: Long = 0,
    val seed: Int? = null,
    @SerialName("frame_count") val frameCount: Int = 0,
    @SerialName("player_count") val playerCount: Int = 0,
    @SerialName("dropped_ticks") val droppedTicks: Int = 0,
    val truncated: Boolean = false,
    val players: List<ReplayPlayerMeta> = emptyList(),
    val layout: ReplayLayoutMeta? = null,
    val rooms: List<ReplayRoomMeta> = emptyList(),
)

/** Header summary returned alongside `POST /control/danger/replays/frames` (section 4.6). */
@Serializable
data class ReplayFramesHeader(
    val version: Int = 1,
    @SerialName("coord_space") val coordSpace: String = "unity_world_xz",
    val units: String = "meters",
    @SerialName("tick_ms") val tickMs: Int = 200,
    @SerialName("keyframe_ms") val keyframeMs: Int = 5000,
)

/**
 * Single frame object from `frames.jsonl` / `POST /control/danger/replays/frames` (sections 4.4 & 4.6).
 * May be a periodic/forced keyframe (`kf: true`), a seek seed keyframe (`seed: true`),
 * a movement delta frame (`kf: false`), or a leave event (`event: "leave"`).
 */
@Serializable
data class ReplayFrame(
    @SerialName("t_ms") val tMs: Long = 0,
    @SerialName("player_id") val playerId: Int = 0,
    val event: String? = null,
    @SerialName("zone_code") val zoneCode: String? = null,
    @SerialName("room_code") val roomCode: String? = null,
    val gx: Int? = null,
    val gz: Int? = null,
    val x: Double? = null,
    val z: Double? = null,
    val yaw: Int? = null,
    val kf: Boolean = false,
    val seed: Boolean = false,
    val npc: Boolean? = null,
    @SerialName("role_code") val roleCode: String? = null,
    @SerialName("team_code") val teamCode: String? = null,
    val userid: String? = null,
    val nickname: String? = null,
    val alive: Boolean? = null,
) {
    val isLeave: Boolean get() = event == EVENT_LEAVE

    companion object {
        const val EVENT_LEAVE = "leave"
    }
}

/** Response `data` of `POST /control/danger/replays/frames` (section 4.6). */
@Serializable
data class ReplayFramesData(
    val id: String = "",
    val header: ReplayFramesHeader = ReplayFramesHeader(),
    @SerialName("from_ms") val fromMs: Long = 0,
    @SerialName("to_ms") val toMs: Long? = null,
    val frames: List<ReplayFrame> = emptyList(),
    @SerialName("next_from_ms") val nextFromMs: Long? = null,
    @SerialName("truncated_window") val truncatedWindow: Boolean = false,
)
