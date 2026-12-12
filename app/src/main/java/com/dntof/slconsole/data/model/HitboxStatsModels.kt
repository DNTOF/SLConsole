// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import com.dntof.slconsole.data.remote.AppJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

/**
 * One anatomical or coarse zone counter.
 * Full blocks include damage; the compact `/get_sl_data.hitbox_summary` coarse entries only send hits and hit_percent.
 * `Z = { hits, damage, hit_percent, damage_percent }` in `GET /get_hitbox_stats`.
 */
@Serializable
data class HitboxZoneStat(
    val hits: Int = 0,
    val damage: Double = 0.0,
    @SerialName("hit_percent") val hitPercent: Double = 0.0,
    @SerialName("damage_percent") val damagePercent: Double = 0.0,
)

@Serializable
data class HitboxCoarseZones(
    val head: HitboxZoneStat = HitboxZoneStat(),
    val body: HitboxZoneStat = HitboxZoneStat(),
    val limb: HitboxZoneStat = HitboxZoneStat(),
)

/**
 * Eleven anatomical zones plus the `unknown` fallback bucket.
 * Order matches `HitboxStatsPolicy.AllFineZones`.
 */
@Serializable
data class HitboxFineZones(
    val head: HitboxZoneStat = HitboxZoneStat(),
    val chest: HitboxZoneStat = HitboxZoneStat(),
    val stomach: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("left_upper_arm") val leftUpperArm: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("left_forearm") val leftForearm: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("right_upper_arm") val rightUpperArm: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("right_forearm") val rightForearm: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("left_thigh") val leftThigh: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("left_calf") val leftCalf: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("right_thigh") val rightThigh: HitboxZoneStat = HitboxZoneStat(),
    @SerialName("right_calf") val rightCalf: HitboxZoneStat = HitboxZoneStat(),
    val unknown: HitboxZoneStat = HitboxZoneStat(),
)

@Serializable
data class HitboxWeaponStat(
    val weapon: String = "",
    val hits: Int = 0,
    val damage: Double = 0.0,
    val headshots: Int = 0,
    @SerialName("headshot_rate") val headshotRate: Double = 0.0,
)

/** Shared zone block used by `summary`, `players[].dealt`, and `players[].taken`. */
@Serializable
data class HitboxZoneBlock(
    @SerialName("total_hits") val totalHits: Int = 0,
    @SerialName("total_damage") val totalDamage: Double = 0.0,
    @SerialName("headshot_rate") val headshotRate: Double = 0.0,
    val granularity: String = "none",
    @SerialName("fine_hits") val fineHits: Int = 0,
    @SerialName("coarse_only_hits") val coarseOnlyHits: Int = 0,
    val coarse: HitboxCoarseZones = HitboxCoarseZones(),
    val fine: HitboxFineZones = HitboxFineZones(),
    @SerialName("by_weapon") val byWeapon: List<HitboxWeaponStat> = emptyList(),
)

@Serializable
data class HitboxPlayerStats(
    @SerialName("player_id") val playerId: Int = 0,
    @SerialName("user_id") val userId: String = "",
    val nickname: String = "",
    val dealt: HitboxZoneBlock = HitboxZoneBlock(),
    val taken: HitboxZoneBlock = HitboxZoneBlock(),
) {
    val key: String get() = "$playerId|$userId"
}

/** Ring-buffer entry returned only when `?recent=1`. */
@Serializable
data class HitboxRecentHit(
    @SerialName("time_utc") val timeUtc: String = "",
    val weapon: String = "",
    val coarse: String = "",
    val fine: String? = null,
    val source: String = "",
    @SerialName("hitbox_name") val hitboxName: String? = null,
    @SerialName("hitbox_index") val hitboxIndex: Int? = null,
    @SerialName("height_ratio") val heightRatio: Double? = null,
    @SerialName("lateral_m") val lateralM: Double? = null,
    val damage: Double = 0.0,
    @SerialName("attacker_player_id") val attackerPlayerId: Int = 0,
    @SerialName("attacker_user_id") val attackerUserId: String = "",
    @SerialName("victim_player_id") val victimPlayerId: Int = 0,
    @SerialName("victim_user_id") val victimUserId: String = "",
)

/** `GET /get_hitbox_stats` body. `enabled: false` is still HTTP 200. */
@Serializable
data class HitboxStatsSnapshot(
    val success: Boolean = true,
    val lang: String? = null,
    val enabled: Boolean = false,
    @SerialName("fine_capture") val fineCapture: String = "unavailable",
    @SerialName("round_started") val roundStarted: Boolean = false,
    val summary: HitboxZoneBlock = HitboxZoneBlock(),
    val players: List<HitboxPlayerStats> = emptyList(),
    @SerialName("players_truncated") val playersTruncated: Boolean = false,
    val recent: List<HitboxRecentHit> = emptyList(),
)

/**
 * Additive `/get_sl_data.hitbox_summary`. Older servers omit the field; a malformed value must not fail the poll.
 */
@Serializable
data class HitboxSummaryCompact(
    val enabled: Boolean = false,
    @SerialName("total_hits") val totalHits: Int = 0,
    @SerialName("headshot_rate") val headshotRate: Double = 0.0,
    val granularity: String = "none",
    val coarse: HitboxCoarseZones = HitboxCoarseZones(),
)

fun parseHitboxSummary(element: JsonElement?): HitboxSummaryCompact? {
    if (element == null || element is JsonNull) return null
    val obj = element as? JsonObject ?: return null
    return runCatching {
        AppJson.json.decodeFromJsonElement(HitboxSummaryCompact.serializer(), obj)
    }.getOrNull()
}

/** Query string for `GET /get_hitbox_stats` (`player_id`, `userid`, `recent=1`). */
object HitboxStatsPaths {
    fun path(playerId: Int?, userId: String?, recent: Boolean): String {
        val params = ArrayList<String>(3)
        if (playerId != null) params += "player_id=$playerId"
        val user = userId?.trim().orEmpty()
        if (user.isNotEmpty()) {
            params += "userid=" + URLEncoder.encode(user, Charsets.UTF_8.name()).replace("+", "%20")
        }
        if (recent) params += "recent=1"
        return if (params.isEmpty()) "/get_hitbox_stats" else "/get_hitbox_stats?" + params.joinToString("&")
    }
}

object HitboxZones {
    const val HEAD = "head"
    const val CHEST = "chest"
    const val STOMACH = "stomach"
    const val LEFT_UPPER_ARM = "left_upper_arm"
    const val LEFT_FOREARM = "left_forearm"
    const val RIGHT_UPPER_ARM = "right_upper_arm"
    const val RIGHT_FOREARM = "right_forearm"
    const val LEFT_THIGH = "left_thigh"
    const val LEFT_CALF = "left_calf"
    const val RIGHT_THIGH = "right_thigh"
    const val RIGHT_CALF = "right_calf"
    const val UNKNOWN = "unknown"
    const val BODY = "body"
    const val LIMB = "limb"

    /** Eleven anatomical zones drawn on the body diagram. `unknown` is listed separately. */
    val ANATOMICAL: List<String> = listOf(
        HEAD,
        CHEST,
        STOMACH,
        LEFT_UPPER_ARM,
        LEFT_FOREARM,
        RIGHT_UPPER_ARM,
        RIGHT_FOREARM,
        LEFT_THIGH,
        LEFT_CALF,
        RIGHT_THIGH,
        RIGHT_CALF,
    )

    val COARSE: List<String> = listOf(HEAD, BODY, LIMB)

    fun fine(zones: HitboxFineZones, key: String): HitboxZoneStat = when (key) {
        HEAD -> zones.head
        CHEST -> zones.chest
        STOMACH -> zones.stomach
        LEFT_UPPER_ARM -> zones.leftUpperArm
        LEFT_FOREARM -> zones.leftForearm
        RIGHT_UPPER_ARM -> zones.rightUpperArm
        RIGHT_FOREARM -> zones.rightForearm
        LEFT_THIGH -> zones.leftThigh
        LEFT_CALF -> zones.leftCalf
        RIGHT_THIGH -> zones.rightThigh
        RIGHT_CALF -> zones.rightCalf
        UNKNOWN -> zones.unknown
        else -> HitboxZoneStat()
    }

    fun coarse(zones: HitboxCoarseZones, key: String): HitboxZoneStat = when (key) {
        HEAD -> zones.head
        BODY -> zones.body
        LIMB -> zones.limb
        else -> HitboxZoneStat()
    }

    /** 0..1 color intensity from `hit_percent` (0.0–100.0). */
    fun intensity(stat: HitboxZoneStat): Float {
        val pct = stat.hitPercent
        if (!pct.isFinite()) return 0f
        return (pct / 100.0).coerceIn(0.0, 1.0).toFloat()
    }
}
