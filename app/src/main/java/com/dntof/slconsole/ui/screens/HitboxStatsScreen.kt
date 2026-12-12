// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.HitboxPlayerStats
import com.dntof.slconsole.data.model.HitboxRecentHit
import com.dntof.slconsole.data.model.HitboxStatsSnapshot
import com.dntof.slconsole.data.model.HitboxWeaponStat
import com.dntof.slconsole.data.model.HitboxZoneBlock
import com.dntof.slconsole.data.model.HitboxZoneStat
import com.dntof.slconsole.data.model.HitboxZones
import com.dntof.slconsole.data.repo.HitboxStatsRepo
import com.dntof.slconsole.data.repo.MonitorEngine
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.ErrorPanel
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.ui.withBottomChrome
import com.microsoft.clarity.modifiers.clarityMask

private const val SIDE_GLOBAL = "global"
private const val SIDE_DEALT = "dealt"
private const val SIDE_TAKEN = "taken"

@Composable
fun HitboxStatsScreen(
    initialPlayerId: Int? = null,
    initialUserId: String? = null,
) {
    val server = rememberActiveServer()
    val refreshTicks by MonitorEngine.refreshTicks.collectAsState()
    var filterPlayerId by rememberSaveable { mutableStateOf(initialPlayerId?.toString().orEmpty()) }
    var filterUserId by rememberSaveable { mutableStateOf(initialUserId.orEmpty()) }
    var recent by rememberSaveable { mutableStateOf(false) }
    var side by rememberSaveable { mutableStateOf(SIDE_GLOBAL) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedZone by rememberSaveable { mutableStateOf(HitboxZones.CHEST) }
    var loading by rememberSaveable { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<HitboxStatsSnapshot?>(null) }
    var unsupported by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var generation by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(server?.id, filterPlayerId, filterUserId, recent, refreshTicks, generation) {
        val target = server
        if (target == null) {
            snapshot = null
            unsupported = false
            error = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        unsupported = false
        when (
            val result = HitboxStatsRepo.load(
                server = target,
                playerId = filterPlayerId.toIntOrNull(),
                userId = filterUserId.ifBlank { null },
                recent = recent,
            )
        ) {
            is HitboxStatsRepo.Result.Ready -> {
                snapshot = result.snapshot
                val only = result.snapshot.players.singleOrNull()
                if (only != null && (filterPlayerId.isNotBlank() || filterUserId.isNotBlank())) {
                    selectedKey = only.key
                    if (side == SIDE_GLOBAL) side = SIDE_DEALT
                }
            }
            HitboxStatsRepo.Result.Unsupported -> {
                snapshot = null
                unsupported = true
            }
            is HitboxStatsRepo.Result.Failed -> error = result.message
        }
        loading = false
    }

    when {
        server == null -> EmptyState(
            Icons.Outlined.Accessibility,
            stringResource(R.string.hitbox_no_server),
            stringResource(R.string.hitbox_unsupported_body),
        )
        unsupported -> EmptyState(
            Icons.Outlined.Accessibility,
            stringResource(R.string.hitbox_unsupported_title),
            stringResource(R.string.hitbox_unsupported_body),
            actionLabel = stringResource(R.string.widgets_retry),
            onAction = { generation++ },
        )
        snapshot == null && error != null -> ErrorPanel(error.orEmpty()) { generation++ }
        snapshot == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        else -> HitboxStatsContent(
            snapshot = snapshot ?: return,
            loading = loading,
            error = error,
            recent = recent,
            side = side,
            selectedKey = selectedKey,
            selectedZone = selectedZone,
            filterActive = filterPlayerId.isNotBlank() || filterUserId.isNotBlank(),
            onRefresh = { generation++ },
            onToggleRecent = { recent = !recent },
            onSide = { side = it },
            onSelectPlayer = { player ->
                selectedKey = player.key
                if (side == SIDE_GLOBAL) side = SIDE_DEALT
            },
            onClearPlayer = { selectedKey = null; side = SIDE_GLOBAL },
            onClearFilter = {
                filterPlayerId = ""
                filterUserId = ""
                selectedKey = null
                side = SIDE_GLOBAL
            },
            onSelectZone = { selectedZone = it },
        )
    }
}

@Composable
private fun HitboxStatsContent(
    snapshot: HitboxStatsSnapshot,
    loading: Boolean,
    error: String?,
    recent: Boolean,
    side: String,
    selectedKey: String?,
    selectedZone: String,
    filterActive: Boolean,
    onRefresh: () -> Unit,
    onToggleRecent: () -> Unit,
    onSide: (String) -> Unit,
    onSelectPlayer: (HitboxPlayerStats) -> Unit,
    onClearPlayer: () -> Unit,
    onClearFilter: () -> Unit,
    onSelectZone: (String) -> Unit,
) {
    val player = snapshot.players.firstOrNull { it.key == selectedKey }
    val block = when {
        side == SIDE_DEALT && player != null -> player.dealt
        side == SIDE_TAKEN && player != null -> player.taken
        else -> snapshot.summary
    }
    val scheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = stringResource(R.string.hitbox_title),
                subtitle = stringResource(R.string.hitbox_subtitle),
                actions = {
                    TextButton(onClick = onRefresh, enabled = !loading) {
                        Text(stringResource(R.string.common_refresh))
                    }
                },
            ) {
                if (loading) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.common_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                error?.let {
                    Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoChip(
                        text = fineCaptureLabel(snapshot.fineCapture),
                        color = if (snapshot.enabled) scheme.primary else scheme.onSurfaceVariant,
                    )
                    InfoChip(
                        text = granularityLabel(block.granularity),
                        color = scheme.secondary,
                    )
                }
            }
        }

        if (!snapshot.enabled) {
            item {
                EmptyState(
                    Icons.Outlined.Accessibility,
                    stringResource(R.string.hitbox_disabled_title),
                    stringResource(R.string.hitbox_disabled_body),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
            return@LazyColumn
        }

        item {
            SectionCard(
                title = stringResource(R.string.hitbox_diagram_title),
                subtitle = stringResource(R.string.hitbox_front_view),
            ) {
                Text(
                    stringResource(R.string.hitbox_tap_zone),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                HitboxBodyDiagram(
                    fine = block.fine,
                    selectedKey = selectedZone,
                    baseColor = scheme.surfaceContainerHighest,
                    hotColor = scheme.error,
                    strokeColor = scheme.onSurface,
                    onSelect = onSelectZone,
                )
                Spacer(Modifier.height(10.dp))
                val zoneStat = HitboxZones.fine(block.fine, selectedZone)
                Text(
                    stringResource(R.string.hitbox_selected_zone),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    zoneLabel(selectedZone),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    zoneDetail(zoneStat),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                if (snapshot.summary.totalHits <= 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.hitbox_empty_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.hitbox_coarse_breakdown)) {
                HitboxZones.COARSE.forEach { key ->
                    ZoneMeter(
                        label = coarseLabel(key),
                        stat = HitboxZones.coarse(block.coarse, key),
                        color = scheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    StatPill(stringResource(R.string.hitbox_total_hits), block.totalHits.toString())
                    StatPill(stringResource(R.string.hitbox_total_damage), formatNumber(block.totalDamage))
                    StatPill(
                        stringResource(R.string.hitbox_headshot_rate),
                        stringResource(R.string.hitbox_percent, formatNumber(block.headshotRate)),
                    )
                }
            }
        }

        item {
            SectionCard(stringResource(R.string.hitbox_fine_breakdown)) {
                HitboxZones.ANATOMICAL.forEach { key ->
                    ZoneMeter(
                        label = zoneLabel(key),
                        stat = HitboxZones.fine(block.fine, key),
                        color = if (key == selectedZone) scheme.error else scheme.tertiary,
                        emphasize = key == selectedZone,
                    )
                }
                val unknown = block.fine.unknown
                if (unknown.hits > 0) {
                    ZoneMeter(
                        label = stringResource(R.string.hitbox_zone_unknown),
                        stat = unknown,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(
                title = stringResource(R.string.hitbox_weapons),
                subtitle = stringResource(R.string.hitbox_weapons_global),
            ) {
                if (snapshot.summary.byWeapon.isEmpty()) {
                    Text(
                        stringResource(R.string.hitbox_weapons_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    snapshot.summary.byWeapon.forEach { weapon ->
                        WeaponRow(weapon)
                    }
                }
            }
        }

        item {
            SectionCard(
                title = stringResource(R.string.hitbox_players),
                subtitle = if (player != null) {
                    stringResource(R.string.hitbox_filtered_player, player.nickname.ifBlank { player.userId.ifBlank { "#${player.playerId}" } })
                } else {
                    stringResource(R.string.hitbox_players_hint)
                },
                actions = {
                    if (selectedKey != null) {
                        TextButton(onClick = onClearPlayer) {
                            Text(stringResource(R.string.hitbox_clear_player))
                        }
                    }
                },
            ) {
                if (snapshot.playersTruncated) {
                    Text(
                        stringResource(R.string.hitbox_players_truncated),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (filterActive) {
                    TextButton(onClick = onClearFilter) {
                        Text(stringResource(R.string.hitbox_clear_filter))
                    }
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InfoChip(
                        text = stringResource(R.string.hitbox_filter_global),
                        color = if (side == SIDE_GLOBAL || player == null) scheme.primary else scheme.onSurfaceVariant,
                        onClick = { onSide(SIDE_GLOBAL) },
                    )
                    InfoChip(
                        text = stringResource(R.string.hitbox_filter_dealt),
                        color = if (side == SIDE_DEALT && player != null) scheme.primary else scheme.onSurfaceVariant,
                        onClick = { if (player != null) onSide(SIDE_DEALT) },
                    )
                    InfoChip(
                        text = stringResource(R.string.hitbox_filter_taken),
                        color = if (side == SIDE_TAKEN && player != null) scheme.primary else scheme.onSurfaceVariant,
                        onClick = { if (player != null) onSide(SIDE_TAKEN) },
                    )
                }
                if (snapshot.players.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(
                            if (filterActive) R.string.hitbox_filter_miss else R.string.hitbox_players_empty,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }

        items(snapshot.players, key = { it.key }) { row ->
            PlayerHitboxRow(
                player = row,
                selected = row.key == selectedKey,
                onClick = { onSelectPlayer(row) },
            )
        }

        item {
            SectionCard(
                title = stringResource(R.string.hitbox_recent),
                actions = {
                    TextButton(onClick = onToggleRecent, enabled = !loading) {
                        Text(
                            stringResource(
                                if (recent) R.string.hitbox_recent_hide else R.string.hitbox_recent_toggle,
                            ),
                        )
                    }
                },
            ) {
                when {
                    !recent -> Text(
                        stringResource(R.string.hitbox_recent_off),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    snapshot.recent.isEmpty() -> Text(
                        stringResource(R.string.hitbox_recent_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        snapshot.recent.forEach { hit -> RecentHitRow(hit) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerHitboxRow(player: HitboxPlayerStats, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    com.dntof.slconsole.ui.components.AppSurface(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        role = com.dntof.slconsole.ui.components.GlassRole.Row,
    ) {
        Row(Modifier.padding(12.dp).clarityMask(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(
                    if (selected) scheme.primaryContainer else scheme.surfaceContainerHighest,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    player.nickname.firstOrNull()?.toString() ?: "?",
                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(player.nickname.ifBlank { stringResource(R.string.common_unknown) }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    player.userId.ifBlank { "#${player.playerId}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    stringResource(R.string.hitbox_dealt_short, player.dealt.totalHits),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    stringResource(R.string.hitbox_taken_short, player.taken.totalHits),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ZoneMeter(label: String, stat: HitboxZoneStat, color: androidx.compose.ui.graphics.Color, emphasize: Boolean = false) {
    val fraction = HitboxZones.intensity(stat)
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                modifier = Modifier.weight(1f),
                style = if (emphasize) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                zoneDetail(stat),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (emphasize) 8.dp else 6.dp)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(if (emphasize) 8.dp else 6.dp)
                    .background(color),
            )
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WeaponRow(weapon: HitboxWeaponStat) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(weapon.weapon.ifBlank { stringResource(R.string.hitbox_weapon_unknown) }, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            stringResource(
                R.string.hitbox_weapon_line,
                weapon.hits,
                formatNumber(weapon.damage),
                stringResource(R.string.hitbox_percent, formatNumber(weapon.headshotRate)),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecentHitRow(hit: HitboxRecentHit) {
    val zone = hit.fine?.takeIf { it.isNotBlank() } ?: hit.coarse
    Text(
        stringResource(
            R.string.hitbox_recent_line,
            hit.weapon.ifBlank { stringResource(R.string.hitbox_weapon_unknown) },
            zoneLabel(zone),
            formatNumber(hit.damage),
            "#${hit.attackerPlayerId} → #${hit.victimPlayerId}",
        ),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.clarityMask(),
    )
}

@Composable
private fun zoneDetail(stat: HitboxZoneStat): String = stringResource(
    R.string.hitbox_zone_detail,
    stat.hits,
    stringResource(R.string.hitbox_percent, formatNumber(stat.hitPercent)),
    formatNumber(stat.damage),
)

@Composable
private fun zoneLabel(key: String): String = stringResource(zoneLabelRes(key))

@Composable
private fun coarseLabel(key: String): String = when (key) {
    HitboxZones.BODY -> stringResource(R.string.hitbox_coarse_body)
    HitboxZones.LIMB -> stringResource(R.string.hitbox_coarse_limb)
    else -> zoneLabel(key)
}

@Composable
private fun granularityLabel(value: String): String = stringResource(
    when (value) {
        "fine" -> R.string.hitbox_granularity_fine
        "mixed" -> R.string.hitbox_granularity_mixed
        "coarse" -> R.string.hitbox_granularity_coarse
        else -> R.string.hitbox_granularity_none
    },
)

@Composable
private fun fineCaptureLabel(value: String): String = stringResource(
    when (value) {
        "active" -> R.string.hitbox_fine_capture_active
        "disabled" -> R.string.hitbox_fine_capture_disabled
        else -> R.string.hitbox_fine_capture_unavailable
    },
)

@StringRes
private fun zoneLabelRes(key: String): Int = when (key) {
    HitboxZones.HEAD -> R.string.hitbox_zone_head
    HitboxZones.CHEST -> R.string.hitbox_zone_chest
    HitboxZones.STOMACH -> R.string.hitbox_zone_stomach
    HitboxZones.LEFT_UPPER_ARM -> R.string.hitbox_zone_left_upper_arm
    HitboxZones.LEFT_FOREARM -> R.string.hitbox_zone_left_forearm
    HitboxZones.RIGHT_UPPER_ARM -> R.string.hitbox_zone_right_upper_arm
    HitboxZones.RIGHT_FOREARM -> R.string.hitbox_zone_right_forearm
    HitboxZones.LEFT_THIGH -> R.string.hitbox_zone_left_thigh
    HitboxZones.LEFT_CALF -> R.string.hitbox_zone_left_calf
    HitboxZones.RIGHT_THIGH -> R.string.hitbox_zone_right_thigh
    HitboxZones.RIGHT_CALF -> R.string.hitbox_zone_right_calf
    HitboxZones.UNKNOWN -> R.string.hitbox_zone_unknown
    HitboxZones.BODY -> R.string.hitbox_coarse_body
    HitboxZones.LIMB -> R.string.hitbox_coarse_limb
    else -> R.string.hitbox_zone_unknown
}

private fun formatNumber(value: Double): String {
    if (!value.isFinite()) return "0.0"
    return "%.1f".format(value)
}
