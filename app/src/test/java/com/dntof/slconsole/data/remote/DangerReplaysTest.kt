// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.model.ReplayFrame
import com.dntof.slconsole.data.model.ReplayFramesData
import com.dntof.slconsole.data.model.ReplayListData
import com.dntof.slconsole.data.model.ReplayMapData
import com.dntof.slconsole.data.model.ReplayPlayerMeta
import com.dntof.slconsole.util.appString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DangerReplaysTest {
    init {
        TestStrings.install()
    }

    @Test
    fun replayListAndMapAndFrames_parseAllContractFields() {
        val listRaw = """
            {
              "dir_configured": true,
              "recording_enabled": true,
              "count": 2,
              "items": [
                {
                  "id": "replay_round_4_20261205_180000",
                  "round_number": 4,
                  "started_at": "2026-12-05T10:00:00.0000000Z",
                  "finalized": false,
                  "size_bytes": 16384
                },
                {
                  "id": "replay_round_3_20261205_170000",
                  "round_number": 3,
                  "started_at": "2026-12-05T09:00:00.0000000Z",
                  "finalized": true,
                  "duration_ms": 185400,
                  "size_bytes": 128450,
                  "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                  "frame_count": 4210,
                  "player_count": 12,
                  "truncated": false
                }
              ]
            }
        """.trimIndent()
        val list = AppJson.json.decodeFromString(ReplayListData.serializer(), listRaw)
        assertEquals(2, list.count)
        assertFalse(list.items[0].finalized)
        assertTrue(list.items[1].finalized)
        assertEquals(4210, list.items[1].frameCount)
        assertTrue(list.items[1].finalized)

        val mapRaw = """
            {
              "version": 1,
              "coord_space": "unity_world_xz",
              "units": "meters",
              "tick_ms": 200,
              "keyframe_ms": 5000,
              "round_number": 3,
              "started_at": "2026-12-05T09:00:00.0000000Z",
              "duration_ms": 185400,
              "seed": 123456789,
              "frame_count": 4210,
              "player_count": 12,
              "dropped_ticks": 0,
              "truncated": false,
              "players": [
                { "player_id": 7, "userid": "76561198000000007-steam", "nickname": "Alice" }
              ],
              "layout": {
                "seed": 123456789,
                "ready": true,
                "count": 48,
                "bounds": { "min_x": -120.0, "max_x": 120.0, "min_z": -120.0, "max_z": 120.0 },
                "rooms": []
              },
              "rooms": [
                { "name": "LczClassDSpawn", "zone": "LightContainment", "shape": "Endroom", "gx": 2, "gz": -3, "rot_y": 90.0, "x": 10.0, "z": -20.0, "y": 0.0 }
              ]
            }
        """.trimIndent()
        val map = AppJson.json.decodeFromString(ReplayMapData.serializer(), mapRaw)
        assertEquals("unity_world_xz", map.coordSpace)
        assertEquals(200, map.tickMs)
        assertEquals(123456789, map.seed)
        assertEquals(1, map.rooms.size)
        assertEquals(2, map.rooms.single().gx)
        assertEquals(-3, map.rooms.single().gz)

        val framesRaw = """
            {
              "id": "replay_round_3_20261205_170000",
              "header": {
                "version": 1,
                "coord_space": "unity_world_xz",
                "units": "meters",
                "tick_ms": 200,
                "keyframe_ms": 5000
              },
              "from_ms": 15000,
              "to_ms": 30000,
              "frames": [
                {
                  "t_ms": 15000,
                  "player_id": 7,
                  "zone_code": "LightContainment",
                  "room_code": "LczClassDSpawn",
                  "gx": 2,
                  "gz": -3,
                  "x": 14.5,
                  "z": -18.2,
                  "yaw": 95,
                  "kf": true,
                  "role_code": "ClassD",
                  "team_code": "ClassD",
                  "userid": "76561198000000007-steam",
                  "nickname": "Alice",
                  "alive": true,
                  "seed": true
                },
                {
                  "t_ms": 15200,
                  "player_id": 7,
                  "zone_code": "LightContainment",
                  "room_code": "LczClassDSpawn",
                  "gx": 2,
                  "gz": -3,
                  "x": 15.1,
                  "z": -18.2,
                  "yaw": 95
                }
              ],
              "next_from_ms": 15400,
              "truncated_window": true
            }
        """.trimIndent()
        val frames = AppJson.json.decodeFromString(ReplayFramesData.serializer(), framesRaw)
        assertTrue(frames.truncatedWindow)
        assertEquals(15400L, frames.nextFromMs)
        assertEquals(2, frames.frames.size)
        assertTrue(frames.frames[0].seed)
        assertTrue(frames.frames[0].kf)
        assertFalse(frames.frames[1].kf)
    }

    @Test
    fun frameDeltaMerging_handlesSeedKeyframesDeltasSurfaceNullGridNpcAndLeave() {
        val frames = listOf(
            // Seed keyframe for player 7 inside LCZ room (gx=2, gz=-3)
            ReplayFrame(
                tMs = 1000L,
                playerId = 7,
                zoneCode = "LightContainment",
                roomCode = "LczClassDSpawn",
                gx = 2,
                gz = -3,
                x = 10.0,
                z = -20.0,
                yaw = 90,
                kf = true,
                seed = true,
                roleCode = "ClassD",
                teamCode = "ClassD",
                userid = "u7",
                nickname = "Alice",
                alive = true,
            ),
            // NPC spawns on Surface with gx=null, gz=null
            ReplayFrame(
                tMs = 1200L,
                playerId = 12,
                zoneCode = "Surface",
                roomCode = "Outside",
                gx = null,
                gz = null,
                x = 5.2,
                z = 12.8,
                yaw = 180,
                npc = true,
                kf = true,
                roleCode = "Tutorial",
                teamCode = "OtherAlive",
                userid = "",
                nickname = "Dummy",
                alive = true,
            ),
            // Delta frame for player 7 moving to Surface (gx=null, gz=null MUST overwrite stale gx=2, gz=-3!)
            ReplayFrame(
                tMs = 1400L,
                playerId = 7,
                zoneCode = "Surface",
                roomCode = "Outside",
                gx = null,
                gz = null,
                x = 25.0,
                z = 30.0,
                yaw = 270,
            ),
            // Delta frame for NPC keeps npc=true and role=Tutorial
            ReplayFrame(
                tMs = 1600L,
                playerId = 12,
                zoneCode = "Surface",
                roomCode = "Outside",
                gx = null,
                gz = null,
                x = 6.0,
                z = 13.0,
                yaw = 360, // normalizes to 0
            ),
            // Player 7 leaves at 2000 ms
            ReplayFrame(
                tMs = 2000L,
                playerId = 7,
                event = ReplayFrame.EVENT_LEAVE,
            ),
        )

        val timeline = ReplayEngine.Timeline.build(
            frames,
            roster = listOf(ReplayPlayerMeta(7, "u7", "Alice")),
        )

        // Before first frame -> empty
        assertTrue(timeline.stateAt(500L).isEmpty())

        // At 1000 ms: Alice in LCZ with grid (2, -3)
        val at1000 = timeline.stateAt(1000L)
        assertEquals(1, at1000.size)
        assertEquals("Alice", at1000[0].nickname)
        assertEquals(2, at1000[0].gx)
        assertEquals(-3, at1000[0].gz)
        assertTrue(at1000[0].hasRoomGrid)
        assertFalse(at1000[0].npc)

        // At 1400 ms: Alice moved to Surface -> gx/gz MUST be null, identity/role preserved from keyframe
        val at1400 = timeline.stateAt(1400L)
        assertEquals(2, at1400.size)
        val alice1400 = at1400.first { it.playerId == 7 }
        assertEquals("Surface", alice1400.zoneCode)
        assertNull(alice1400.gx)
        assertNull(alice1400.gz)
        assertFalse(alice1400.hasRoomGrid)
        assertTrue(alice1400.isSurface)
        assertEquals("ClassD", alice1400.roleCode)
        assertEquals("Alice", alice1400.nickname)
        assertEquals(25.0, alice1400.x, 0.001)
        assertEquals(270, alice1400.yaw)

        // At 1600 ms: NPC preserved npc=true & normalized yaw 360 -> 0
        val dummy1600 = timeline.stateAt(1600L).first { it.playerId == 12 }
        assertTrue(dummy1600.npc)
        assertEquals("Tutorial", dummy1600.roleCode)
        assertEquals(0, dummy1600.yaw)
        assertNull(dummy1600.gx)

        // At 2000 ms: Alice removed by leave event; only Dummy remains
        val at2000 = timeline.stateAt(2000L)
        assertEquals(1, at2000.size)
        assertEquals(12, at2000.single().playerId)
    }

    @Test
    fun timelineCheckpoints_handleManyTicksAndMultiPageBoundarySeeds() {
        val frames = mutableListOf<ReplayFrame>()
        // 60 ticks (crosses multiple checkpoints of stride 25)
        for (i in 0 until 60) {
            val t = i * 200L
            if (i == 0 || i == 30) {
                frames += ReplayFrame(
                    tMs = t,
                    playerId = 1,
                    zoneCode = "HeavyContainment",
                    roomCode = "HczHall",
                    gx = 1,
                    gz = 1,
                    x = i.toDouble(),
                    z = 0.0,
                    yaw = (i * 10) % 360,
                    kf = true,
                    seed = (i == 30), // simulated page 2 boundary seed frame
                    roleCode = "Scp173",
                    teamCode = "SCPs",
                    nickname = "Peanut",
                    alive = true,
                )
            } else {
                frames += ReplayFrame(
                    tMs = t,
                    playerId = 1,
                    zoneCode = "HeavyContainment",
                    roomCode = "HczHall",
                    gx = 1,
                    gz = 1,
                    x = i.toDouble(),
                    z = 0.0,
                    yaw = (i * 10) % 360,
                )
            }
        }
        val timeline = ReplayEngine.Timeline.build(frames)
        val mid = timeline.stateAt(5800L).single() // tick 29
        assertEquals(29.0, mid.x, 0.001)
        assertEquals("Peanut", mid.nickname)

        val afterSeed = timeline.stateAt(11800L).single() // tick 59
        assertEquals(59.0, afterSeed.x, 0.001)
        assertEquals("Scp173", afterSeed.roleCode)
    }

    @Test
    fun replayHelpersAndSection410ErrorCodes() {
        assertTrue(ReplayEngine.isValidReplayId("replay_round_3_20261205_170000"))
        assertFalse(ReplayEngine.isValidReplayId("voice_round_3_20261205_170000"))
        assertEquals(20000, ReplayEngine.clampMaxFrames(50000))
        assertEquals(3000, ReplayEngine.clampMaxFrames(5000, serverLimit = 3000))
        assertEquals(350, ReplayEngine.normalizeYaw(-10))

        // Surface players with empty rooms list still yield valid non-degenerate bounds
        val bounds = ReplayEngine.computeBounds(
            rooms = emptyList(),
            players = listOf(
                ReplayEngine.PlayerState(1, "Surface", "Outside", null, null, 10.0, 20.0, 0, "ClassD", "ClassD", "", "A", true, false, 0L),
            ),
        )
        assertTrue(bounds.maxX > bounds.minX)
        assertTrue(bounds.maxZ > bounds.minZ)

        val cases = listOf(
            Triple(400, DangerZoneError.CODE_INVALID_REPLAY_ID, R.string.danger_error_invalid_replay_id),
            Triple(404, DangerZoneError.CODE_REPLAY_NOT_FOUND, R.string.danger_error_replay_not_found),
            Triple(404, DangerZoneError.CODE_REPLAY_FILE_MISSING, R.string.danger_error_replay_file_missing),
            Triple(409, DangerZoneError.CODE_REPLAY_NOT_FINALIZED, R.string.danger_error_replay_not_finalized),
        )
        cases.forEach { (status, code, stringId) ->
            val err = DangerZoneError.from(status, code, "raw", null)
            assertEquals("Code $code", appString(stringId), err.userMessage())
        }
    }

    @Test
    fun replayList_ignoresRemovedBetaField() {
        val raw = """
            {
              "count": 1,
              "items": [
                {
                  "id": "replay_round_3_20261205_170000",
                  "finalized": true,
                  "truncated": false,
                  "beta": true
                }
              ]
            }
        """.trimIndent()
        val list = AppJson.json.decodeFromString(ReplayListData.serializer(), raw)
        assertTrue(list.items.single().finalized)
        assertFalse(list.items.single().truncated)
    }
}
