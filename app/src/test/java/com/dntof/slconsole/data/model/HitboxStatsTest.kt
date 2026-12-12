// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.remote.AppJson
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HitboxStatsTest {
    init {
        TestStrings.install()
    }

    @Test
    fun snapshot_parsesElevenZonesWeaponsPlayersAndRecent() {
        val raw = """
            {
              "success": true,
              "lang": "en",
              "enabled": true,
              "fine_capture": "active",
              "round_started": true,
              "summary": {
                "total_hits": 11,
                "total_damage": 110.0,
                "headshot_rate": 9.1,
                "granularity": "fine",
                "fine_hits": 11,
                "coarse_only_hits": 0,
                "coarse": {
                  "head": { "hits": 1, "damage": 10.0, "hit_percent": 9.1, "damage_percent": 9.1 },
                  "body": { "hits": 4, "damage": 40.0, "hit_percent": 36.4, "damage_percent": 36.4 },
                  "limb": { "hits": 6, "damage": 60.0, "hit_percent": 54.5, "damage_percent": 54.5 }
                },
                "fine": {
                  "head": { "hits": 1, "damage": 1.0, "hit_percent": 1.0, "damage_percent": 1.0 },
                  "chest": { "hits": 2, "damage": 2.0, "hit_percent": 2.0, "damage_percent": 2.0 },
                  "stomach": { "hits": 3, "damage": 3.0, "hit_percent": 3.0, "damage_percent": 3.0 },
                  "left_upper_arm": { "hits": 4, "damage": 4.0, "hit_percent": 4.0, "damage_percent": 4.0 },
                  "left_forearm": { "hits": 5, "damage": 5.0, "hit_percent": 5.0, "damage_percent": 5.0 },
                  "right_upper_arm": { "hits": 6, "damage": 6.0, "hit_percent": 6.0, "damage_percent": 6.0 },
                  "right_forearm": { "hits": 7, "damage": 7.0, "hit_percent": 7.0, "damage_percent": 7.0 },
                  "left_thigh": { "hits": 8, "damage": 8.0, "hit_percent": 8.0, "damage_percent": 8.0 },
                  "left_calf": { "hits": 9, "damage": 9.0, "hit_percent": 9.0, "damage_percent": 9.0 },
                  "right_thigh": { "hits": 10, "damage": 10.0, "hit_percent": 10.0, "damage_percent": 10.0 },
                  "right_calf": { "hits": 11, "damage": 11.0, "hit_percent": 11.0, "damage_percent": 11.0 },
                  "unknown": { "hits": 12, "damage": 12.0, "hit_percent": 12.0, "damage_percent": 12.0 }
                },
                "by_weapon": [
                  { "weapon": "GunCOM15", "hits": 8, "damage": 80.0, "headshots": 1, "headshot_rate": 12.5 }
                ]
              },
              "players": [
                {
                  "player_id": 7,
                  "user_id": "76561198000000007-steam",
                  "nickname": "Alice",
                  "dealt": { "total_hits": 4, "total_damage": 40.0, "headshot_rate": 25.0, "granularity": "fine", "coarse": { "head": { "hits": 1, "hit_percent": 25.0 } }, "fine": { "head": { "hits": 1, "hit_percent": 25.0 } } },
                  "taken": { "total_hits": 2, "total_damage": 20.0, "headshot_rate": 0.0, "granularity": "coarse" }
                }
              ],
              "players_truncated": false,
              "recent": [
                {
                  "time_utc": "2026-12-12T00:00:00.0000000Z",
                  "weapon": "GunCOM15",
                  "coarse": "head",
                  "fine": "head",
                  "source": "name",
                  "hitbox_name": "Head",
                  "hitbox_index": 0,
                  "height_ratio": 0.9,
                  "lateral_m": 0.01,
                  "damage": 25.0,
                  "attacker_player_id": 7,
                  "attacker_user_id": "76561198000000007-steam",
                  "victim_player_id": 12,
                  "victim_user_id": "76561198000000012-steam"
                }
              ]
            }
        """.trimIndent()
        val snap = AppJson.json.decodeFromString(HitboxStatsSnapshot.serializer(), raw)
        assertTrue(snap.enabled)
        assertEquals("active", snap.fineCapture)
        assertEquals(11, snap.summary.totalHits)
        assertEquals("GunCOM15", snap.summary.byWeapon.single().weapon)
        assertEquals(1, snap.summary.byWeapon.single().headshots)
        HitboxZones.ANATOMICAL.forEachIndexed { index, key ->
            assertEquals(key, index + 1, HitboxZones.fine(snap.summary.fine, key).hits)
        }
        assertEquals(12, HitboxZones.fine(snap.summary.fine, HitboxZones.UNKNOWN).hits)
        assertEquals(6, HitboxZones.coarse(snap.summary.coarse, HitboxZones.LIMB).hits)
        assertEquals(0.11f, HitboxZones.intensity(HitboxZones.fine(snap.summary.fine, HitboxZones.RIGHT_CALF)), 0.001f)
        val alice = snap.players.single()
        assertEquals(7, alice.playerId)
        assertEquals(4, alice.dealt.totalHits)
        assertEquals(2, alice.taken.totalHits)
        assertEquals(1, alice.dealt.fine.head.hits)
        assertEquals("head", snap.recent.single().fine)
        assertEquals(25.0, snap.recent.single().damage, 0.001)
    }

    @Test
    fun snapshot_disabledAndEmpty_keepZeroZones() {
        val disabled = AppJson.json.decodeFromString(
            HitboxStatsSnapshot.serializer(),
            """
            {
              "success": true,
              "enabled": false,
              "fine_capture": "disabled",
              "round_started": false,
              "summary": {
                "total_hits": 0,
                "total_damage": 0.0,
                "headshot_rate": 0.0,
                "granularity": "none",
                "fine_hits": 0,
                "coarse_only_hits": 0,
                "coarse": {
                  "head": { "hits": 0, "damage": 0.0, "hit_percent": 0.0, "damage_percent": 0.0 },
                  "body": { "hits": 0, "damage": 0.0, "hit_percent": 0.0, "damage_percent": 0.0 },
                  "limb": { "hits": 0, "damage": 0.0, "hit_percent": 0.0, "damage_percent": 0.0 }
                },
                "fine": {},
                "by_weapon": []
              },
              "players": [],
              "players_truncated": false,
              "recent": []
            }
            """.trimIndent(),
        )
        assertFalse(disabled.enabled)
        assertEquals(0, disabled.summary.totalHits)
        assertEquals("none", disabled.summary.granularity)
        assertTrue(disabled.players.isEmpty())
        assertTrue(disabled.summary.byWeapon.isEmpty())
        HitboxZones.ANATOMICAL.forEach { key ->
            assertEquals(0, HitboxZones.fine(disabled.summary.fine, key).hits)
            assertEquals(0f, HitboxZones.intensity(HitboxZones.fine(disabled.summary.fine, key)))
        }
        assertEquals(HitboxZones.ANATOMICAL.toSet(), HitboxBodyLayout.shapes.map { it.key }.toSet())
        assertEquals(11, HitboxBodyLayout.shapes.size)
        assertEquals(HitboxZones.HEAD, HitboxBodyLayout.hitTest(0.50f, 0.08f))
        assertEquals(HitboxZones.CHEST, HitboxBodyLayout.hitTest(0.50f, 0.28f))
        assertEquals(HitboxZones.STOMACH, HitboxBodyLayout.hitTest(0.50f, 0.46f))
        assertEquals(HitboxZones.LEFT_UPPER_ARM, HitboxBodyLayout.hitTest(0.82f, 0.27f))
        assertEquals(HitboxZones.RIGHT_CALF, HitboxBodyLayout.hitTest(0.40f, 0.88f))
        assertNull(HitboxBodyLayout.hitTest(0.01f, 0.01f))
    }

    @Test
    fun queryPath_playerUserAndRecent() {
        assertEquals("/get_hitbox_stats", HitboxStatsPaths.path(null, null, false))
        assertEquals("/get_hitbox_stats?player_id=7", HitboxStatsPaths.path(7, null, false))
        assertEquals(
            "/get_hitbox_stats?userid=76561198000000007-steam",
            HitboxStatsPaths.path(null, "76561198000000007-steam", false),
        )
        assertEquals(
            "/get_hitbox_stats?player_id=7&userid=76561198000000007%40steam&recent=1",
            HitboxStatsPaths.path(7, "76561198000000007@steam", true),
        )
        assertEquals("/get_hitbox_stats?recent=1", HitboxStatsPaths.path(null, "  ", true))
    }

    @Test
    fun slData_hitboxSummary_optionalMalformedAndCompact() {
        val missing = AppJson.json.decodeFromString(
            ServerData.serializer(),
            """{"server_name":"Test","online":true,"players_count":1}""",
        )
        assertNull(parseHitboxSummary(missing.hitboxSummary))
        assertTrue(missing.online)

        val wrongType = missing.copy(hitboxSummary = JsonPrimitive("nope"))
        assertNull(parseHitboxSummary(wrongType.hitboxSummary))

        val compact = buildJsonObject {
            put("enabled", true)
            put("total_hits", 4)
            put("headshot_rate", 25.0)
            put("granularity", "mixed")
            put(
                "coarse",
                buildJsonObject {
                    put("head", buildJsonObject { put("hits", 1); put("hit_percent", 25.0) })
                    put("body", buildJsonObject { put("hits", 2); put("hit_percent", 50.0) })
                    put("limb", buildJsonObject { put("hits", 1); put("hit_percent", 25.0) })
                },
            )
        }
        val parsed = parseHitboxSummary(compact)
        assertEquals(true, parsed?.enabled)
        assertEquals(4, parsed?.totalHits)
        assertEquals(25.0, parsed?.headshotRate ?: 0.0, 0.001)
        assertEquals(2, HitboxZones.coarse(parsed!!.coarse, HitboxZones.BODY).hits)
        assertEquals(0.5f, HitboxZones.intensity(HitboxZones.coarse(parsed.coarse, HitboxZones.BODY)), 0.001f)

        val disabled = parseHitboxSummary(
            buildJsonObject {
                put("enabled", false)
                put("total_hits", 0)
                put("headshot_rate", 0.0)
                put("granularity", "none")
            },
        )
        assertEquals(false, disabled?.enabled)
        assertEquals(0, disabled?.totalHits)
    }
}
