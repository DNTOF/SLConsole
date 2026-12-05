// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.data.model.ReplayFrame
import com.dntof.slconsole.data.model.ReplayPlayerMeta
import com.dntof.slconsole.data.model.ReplayRoomMeta

/**
 * Pure frame delta merging, seed-keyframe handling, leave-event processing, and
 * indexed timeline playback for SLDataAPI 2.6.4 Round Movement Replays [beta] (section 4).
 */
object ReplayEngine {
    private val REPLAY_ID_REGEX = Regex("^replay_round_[0-9]{1,9}_[0-9]{8}_[0-9]{6}$")
    const val DEFAULT_MAX_FRAMES = 5000
    const val MAX_FRAMES_HARD_CAP = 20_000
    const val CHECKPOINT_STRIDE = 25

    data class PlayerState(
        val playerId: Int,
        val zoneCode: String,
        val roomCode: String,
        val gx: Int?,
        val gz: Int?,
        val x: Double,
        val z: Double,
        val yaw: Int,
        val roleCode: String,
        val teamCode: String,
        val userid: String,
        val nickname: String,
        val alive: Boolean,
        val npc: Boolean,
        val lastUpdateMs: Long,
    ) {
        val hasRoomGrid: Boolean get() = gx != null && gz != null
        val isSurface: Boolean get() = zoneCode.equals("Surface", ignoreCase = true)
    }

    data class WorldBounds(
        val minX: Double,
        val maxX: Double,
        val minZ: Double,
        val maxZ: Double,
    )

    private data class TickGroup(
        val tMs: Long,
        val frames: List<ReplayFrame>,
    )

    private data class Checkpoint(
        val tickIndex: Int,
        val tMs: Long,
        val state: Map<Int, PlayerState>,
    )

    fun isValidReplayId(id: String): Boolean = REPLAY_ID_REGEX.matches(id)

    fun clampMaxFrames(requested: Int, serverLimit: Int = 0): Int {
        val cap = if (serverLimit in 1..MAX_FRAMES_HARD_CAP) serverLimit else MAX_FRAMES_HARD_CAP
        return requested.coerceIn(1, cap)
    }

    /**
     * Merges a single [frame] into [active] player map according to section 4.4 & 4.6 rules:
     * - `event == "leave"` removes the player.
     * - `kf == true` or `seed == true` writes the full player snapshot (including nullable `gx`/`gz` on Surface).
     * - Delta frames update coordinates, yaw, zone, room, and nullable `gx`/`gz` (explicitly overwriting stale
     *   interior grid coordinates with `null` when moving to Surface / off-grid) while preserving identity,
     *   role, team, alive, and npc from the previous state.
     */
    fun applyFrame(
        active: MutableMap<Int, PlayerState>,
        frame: ReplayFrame,
        roster: Map<Int, ReplayPlayerMeta> = emptyMap(),
    ) {
        if (frame.isLeave) {
            active.remove(frame.playerId)
            return
        }
        val prev = active[frame.playerId]
        val meta = roster[frame.playerId]
        val isKeyframe = frame.kf || frame.seed

        val merged = if (isKeyframe) {
            PlayerState(
                playerId = frame.playerId,
                zoneCode = frame.zoneCode ?: "unknown",
                roomCode = frame.roomCode ?: "unknown",
                gx = frame.gx,
                gz = frame.gz,
                x = frame.x ?: prev?.x ?: 0.0,
                z = frame.z ?: prev?.z ?: 0.0,
                yaw = normalizeYaw(frame.yaw ?: prev?.yaw ?: 0),
                roleCode = frame.roleCode ?: prev?.roleCode ?: "unknown",
                teamCode = frame.teamCode ?: prev?.teamCode ?: "unknown",
                userid = frame.userid ?: meta?.userid ?: prev?.userid ?: "",
                nickname = frame.nickname?.takeIf { it.isNotBlank() }
                    ?: meta?.nickname?.takeIf { it.isNotBlank() }
                    ?: prev?.nickname
                    ?: "#${frame.playerId}",
                alive = frame.alive ?: prev?.alive ?: true,
                // Regular players omit `npc` on keyframes; explicit `npc: true` marks NPCs.
                npc = frame.npc == true,
                lastUpdateMs = frame.tMs,
            )
        } else {
            PlayerState(
                playerId = frame.playerId,
                zoneCode = frame.zoneCode ?: prev?.zoneCode ?: "unknown",
                roomCode = frame.roomCode ?: prev?.roomCode ?: "unknown",
                // Every movement frame emits gx/gz (or null on Surface/off-grid); do NOT carry stale grid coords.
                gx = frame.gx,
                gz = frame.gz,
                x = frame.x ?: prev?.x ?: 0.0,
                z = frame.z ?: prev?.z ?: 0.0,
                yaw = normalizeYaw(frame.yaw ?: prev?.yaw ?: 0),
                roleCode = frame.roleCode ?: prev?.roleCode ?: "unknown",
                teamCode = frame.teamCode ?: prev?.teamCode ?: "unknown",
                userid = frame.userid ?: prev?.userid ?: meta?.userid ?: "",
                nickname = frame.nickname?.takeIf { it.isNotBlank() }
                    ?: prev?.nickname
                    ?: meta?.nickname?.takeIf { it.isNotBlank() }
                    ?: "#${frame.playerId}",
                alive = frame.alive ?: prev?.alive ?: true,
                npc = frame.npc ?: prev?.npc ?: false,
                lastUpdateMs = frame.tMs,
            )
        }
        active[frame.playerId] = merged
    }

    /**
     * Indexed replay timeline built from one or more paged `replays/frames` responses.
     * Uses periodic checkpoints for fast random-access scrubbing via [stateAt].
     */
    class Timeline private constructor(
        private val ticks: List<TickGroup>,
        private val checkpoints: List<Checkpoint>,
        private val roster: Map<Int, ReplayPlayerMeta>,
        val frameCount: Int,
        val minTimeMs: Long,
        val maxTimeMs: Long,
    ) {
        val isEmpty: Boolean get() = ticks.isEmpty()

        /** Returns sorted active player states at [targetMs] (by ascending `playerId`). */
        fun stateAt(targetMs: Long): List<PlayerState> {
            if (ticks.isEmpty()) return emptyList()
            if (targetMs < ticks.first().tMs) return emptyList()

            // Find the last tick with tMs <= targetMs
            val targetTickIdx = findLastTickAtOrBefore(targetMs)
            if (targetTickIdx < 0) return emptyList()

            // Start from the closest checkpoint at or before targetTickIdx
            val cpIdx = findCheckpointAtOrBefore(targetTickIdx)
            val state = LinkedHashMap<Int, PlayerState>()
            val startTickIdx: Int
            if (cpIdx >= 0) {
                state.putAll(checkpoints[cpIdx].state)
                startTickIdx = checkpoints[cpIdx].tickIndex + 1
            } else {
                startTickIdx = 0
            }

            for (i in startTickIdx..targetTickIdx) {
                for (frame in ticks[i].frames) {
                    applyFrame(state, frame, roster)
                }
            }
            return state.values.sortedBy { it.playerId }
        }

        private fun findLastTickAtOrBefore(targetMs: Long): Int {
            var lo = 0
            var hi = ticks.lastIndex
            var ans = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (ticks[mid].tMs <= targetMs) {
                    ans = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return ans
        }

        private fun findCheckpointAtOrBefore(tickIdx: Int): Int {
            var lo = 0
            var hi = checkpoints.lastIndex
            var ans = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (checkpoints[mid].tickIndex <= tickIdx) {
                    ans = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            return ans
        }

        companion object {
            fun empty(roster: List<ReplayPlayerMeta> = emptyList()): Timeline =
                Timeline(emptyList(), emptyList(), roster.associateBy { it.playerId }, 0, 0L, 0L)

            /**
             * Builds an indexed [Timeline] from frames (which may span multiple `next_from_ms` pages).
             * Within the same timestamp `t_ms`, seed keyframes are applied before non-seed frames,
             * and frames are ordered deterministically by `player_id`.
             */
            fun build(
                frames: List<ReplayFrame>,
                roster: List<ReplayPlayerMeta> = emptyList(),
            ): Timeline {
                if (frames.isEmpty()) return empty(roster)
                val rosterMap = roster.associateBy { it.playerId }

                // Group by t_ms preserving sorted order; within a tick, apply seed keyframes first,
                // then regular keyframes/deltas, then leave events (deterministic by player_id).
                val grouped = LinkedHashMap<Long, MutableList<ReplayFrame>>()
                for (f in frames) {
                    grouped.getOrPut(f.tMs) { ArrayList() }.add(f)
                }
                val ticks = grouped.entries
                    .sortedBy { it.key }
                    .map { (tMs, list) ->
                        val ordered = list.sortedWith(
                            compareBy<ReplayFrame> {
                                when {
                                    it.seed -> 0
                                    it.kf -> 1
                                    it.isLeave -> 3
                                    else -> 2
                                }
                            }.thenBy { it.playerId },
                        )
                        TickGroup(tMs, ordered)
                    }

                val checkpoints = ArrayList<Checkpoint>((ticks.size / CHECKPOINT_STRIDE) + 1)
                val running = LinkedHashMap<Int, PlayerState>()
                ticks.forEachIndexed { idx, tick ->
                    for (frame in tick.frames) {
                        applyFrame(running, frame, rosterMap)
                    }
                    if (idx % CHECKPOINT_STRIDE == 0) {
                        checkpoints.add(Checkpoint(idx, tick.tMs, HashMap(running)))
                    }
                }

                return Timeline(
                    ticks = ticks,
                    checkpoints = checkpoints,
                    roster = rosterMap,
                    frameCount = frames.size,
                    minTimeMs = ticks.first().tMs,
                    maxTimeMs = ticks.last().tMs,
                )
            }
        }
    }

    /**
     * Computes 2D world bounds across visible rooms and active players (including Surface players
     * whose `gx`/`gz` are `null`), with safe padding so the Canvas never divides by zero.
     */
    fun computeBounds(
        rooms: List<ReplayRoomMeta>,
        players: List<PlayerState>,
        paddingMeters: Double = 14.0,
    ): WorldBounds {
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minZ = Double.POSITIVE_INFINITY
        var maxZ = Double.NEGATIVE_INFINITY

        val useGridFallback = rooms.isNotEmpty() && rooms.all { it.x == 0.0 && it.z == 0.0 }
        for (r in rooms) {
            val rx = if (useGridFallback && r.gx != null) r.gx * 15.0 else r.x
            val rz = if (useGridFallback && r.gz != null) r.gz * 15.0 else r.z
            if (rx < minX) minX = rx
            if (rx > maxX) maxX = rx
            if (rz < minZ) minZ = rz
            if (rz > maxZ) maxZ = rz
        }
        for (p in players) {
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.z < minZ) minZ = p.z
            if (p.z > maxZ) maxZ = p.z
        }
        if (!minX.isFinite() || !maxX.isFinite() || !minZ.isFinite() || !maxZ.isFinite()) {
            return WorldBounds(-60.0, 60.0, -60.0, 60.0)
        }
        val pad = paddingMeters.coerceAtLeast(4.0)
        val spanX = (maxX - minX).coerceAtLeast(10.0)
        val spanZ = (maxZ - minZ).coerceAtLeast(10.0)
        val cx = (minX + maxX) / 2.0
        val cz = (minZ + maxZ) / 2.0
        return WorldBounds(
            minX = cx - spanX / 2.0 - pad,
            maxX = cx + spanX / 2.0 + pad,
            minZ = cz - spanZ / 2.0 - pad,
            maxZ = cz + spanZ / 2.0 + pad,
        )
    }

    /** Normalizes yaw angle into `0..359` degrees (section 4.2). */
    fun normalizeYaw(yaw: Int): Int {
        val m = yaw % 360
        return if (m < 0) m + 360 else m
    }
}
