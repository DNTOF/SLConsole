// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.microsoft.clarity.modifiers.clarityMask
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.data.model.HitboxSummaryCompact
import com.dntof.slconsole.data.model.HitboxZones
import com.dntof.slconsole.data.model.LogStatusData
import com.dntof.slconsole.data.model.ServerData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.model.parseHitboxSummary
import com.dntof.slconsole.data.remote.LogWarningFormat
import com.dntof.slconsole.data.remote.LogWarningStore
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.MonitorEngine
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.LocalTopChrome
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.withBottomChrome
import com.dntof.slconsole.ui.Routes
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.ErrorPanel
import com.dntof.slconsole.ui.components.GlassRole
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.PromptDialog
import com.dntof.slconsole.ui.components.ShortcutTile
import com.dntof.slconsole.ui.components.PromptField
import com.dntof.slconsole.ui.components.ButtonLabel
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.StatusDot
import com.dntof.slconsole.ui.components.TeamBar
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.components.showOutcome
import com.dntof.slconsole.ui.components.teamColor
import com.dntof.slconsole.ui.overview.OverviewAction
import com.dntof.slconsole.ui.overview.OverviewActionId
import com.dntof.slconsole.ui.overview.OverviewActions
import com.dntof.slconsole.ui.overview.OverviewAvailability
import com.dntof.slconsole.ui.overview.OverviewTarget
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.dntof.slconsole.R
import com.dntof.slconsole.util.appString
import androidx.annotation.StringRes

@Composable
fun DashboardScreen(
    onOpenPlayers: () -> Unit,
    onOpenControl: () -> Unit,
    onAddServer: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val server = rememberActiveServer()
    val monitorState by MonitorEngine.state.collectAsState()
    val refreshTicks by MonitorEngine.refreshTicks.collectAsState()
    val warnings by LogWarningStore.warnings.collectAsState()
    val activeWarning = server?.id?.let { warnings[it] }?.takeIf { it.warning }

    LaunchedEffect(server?.id) {
        LogWarningStore.clearExcept(server?.id)
    }
    LaunchedEffect(
        server?.id,
        server?.host,
        server?.port,
        server?.apiKey,
        server?.controlTransport,
        server?.certFingerprint,
        server?.tlsSeen,
        refreshTicks,
    ) {
        val current = server
        if (current == null) {
            LogWarningStore.reset()
            return@LaunchedEffect
        }
        ControlRepository.refreshLogStatus(current)
    }

    Column(Modifier.fillMaxSize()) {
        if (activeWarning != null) {
            Box(Modifier.belowTopBar()) {
                LogSizeWarningBanner(activeWarning)
            }
        }
        CompositionLocalProvider(
            LocalTopChrome provides if (activeWarning != null) 0.dp else LocalTopChrome.current,
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (val state = monitorState) {
                    is MonitorEngine.MonitorState.Idle -> EmptyState(
                        Icons.Outlined.SpaceDashboard,
                        stringResource(R.string.common_no_servers_yet),
                        stringResource(R.string.dashboard_add_game_server_running_sldataapi),
                        stringResource(R.string.common_add_server),
                        onAddServer,
                    )
                    is MonitorEngine.MonitorState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    is MonitorEngine.MonitorState.Error -> ErrorPanel(state.message) { MonitorEngine.refreshNow() }
                    is MonitorEngine.MonitorState.Ready -> DashboardContent(state, onOpenPlayers, onOpenControl, onNavigate)
                }
            }
        }
    }
}

@Composable
private fun LogSizeWarningBanner(status: LogStatusData) {
    val dark = isSystemInDarkTheme()
    val containerColor = if (dark) Color(0xFF3E2E08) else Color(0xFFFEF3C7)
    val borderColor = if (dark) Color(0xFFF59E0B).copy(alpha = 0.65f) else Color(0xFFD97706).copy(alpha = 0.55f)
    val accentColor = if (dark) Color(0xFFFCD34D) else Color(0xFF92400E)
    val bodyColor = if (dark) Color(0xFFFEF3C7) else Color(0xFF78350F)
    val configuration = LocalConfiguration.current
    val lines = remember(status, configuration) { LogWarningFormat.formatLines(status) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.Warning,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.padding(top = 2.dp).size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f).clarityMask(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.log_warning_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                )
                lines.forEach { line ->
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = bodyColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun DashboardContent(
    state: MonitorEngine.MonitorState.Ready,
    onOpenPlayers: () -> Unit,
    onOpenControl: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    val server = rememberActiveServer()
    val data = state.data
    val hitbox = parseHitboxSummary(data.hitboxSummary)
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }

    var showPrompt by remember { mutableStateOf<OverviewAction?>(null) }
    var showConfirm by remember { mutableStateOf<OverviewAction?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHost.current
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { StatusCard(state, data, server, now) }
        item { StatGrid(data, state, now) }
        if (hitbox != null) {
            item { HitboxSummaryCard(hitbox) { onNavigate(Routes.hitbox()) } }
        }
        item { ShortcutGrid(onNavigate) }
        item {
            SectionCard(stringResource(R.string.dashboard_teams), subtitle = pluralStringResource(R.plurals.dashboard_players_total, data.playersCount.toInt(), data.playersCount)) {
                TeamBar(stringResource(R.string.dashboard_class_d), data.dCount, data.playersCount, teamColor("D级"))
                TeamBar(stringResource(R.string.dashboard_foundation), data.foundationCount, data.playersCount, teamColor("基金会"))
                TeamBar("SCP", data.scpCount, data.playersCount, teamColor("SCP"))
                TeamBar(stringResource(R.string.dashboard_spectators), data.spectatorCount, data.playersCount, teamColor("观众"))
            }
        }
        item {
            QuickActionsCard(
                hasApiKey = server?.hasControl == true,
                onOpenAllControls = onOpenControl,
                onAction = { action ->
                    if (!action.canInvoke) {
                        scope.launch { snackbar.showSnackbar(appString(R.string.overview_needs_api_key)) }
                    } else when (val target = action.target) {
                        is OverviewTarget.Navigate -> onNavigate(target.route)
                        OverviewTarget.DangerZone -> DangerZoneAuth.requestEntry(
                            context = context,
                            onGranted = { onNavigate(Routes.DANGER_ZONE) },
                            onBlocked = { message -> scope.launch { snackbar.showSnackbar(message) } },
                        )
                        is OverviewTarget.Control -> if (action.confirms) showConfirm = action else showPrompt = action
                    }
                },
            )
        }
        if (data.players.isNotEmpty()) {
            item {
                SectionCard(
                    stringResource(R.string.dashboard_online_players),
                    actions = { TextButton(onClick = onOpenPlayers) { Text(stringResource(R.string.dashboard_all, data.players.size)) } },
                ) {
                    data.players.take(5).forEach { player ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clarityMask(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    player.nickname.firstOrNull()?.toString() ?: "?",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(player.nickname, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(
                                    player.role,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            InfoChip(player.team.ifBlank { stringResource(R.string.common_unknown) }, teamColor(player.team))
                        }
                    }
                }
            }
        }
        if (data.adaptedPlugins.isNotEmpty()) {
            item {
                SectionCard(stringResource(R.string.common_adapted_plugins)) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        data.adaptedPlugins.forEach { plugin ->
                            InfoChip(
                                "${plugin.name ?: plugin.id} ${plugin.version ?: ""}".trim(),
                                onClick = if (plugin.id.isBlank()) null else {
                                    { onNavigate(Routes.adaptedDetail(plugin.id)) }
                                },
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(32.dp)) }
    }

    showPrompt?.let { action ->
        val fields = when (action.id) {
            OverviewActionId.BROADCAST -> listOf(
                PromptField("message", stringResource(R.string.common_broadcast_message)),
                PromptField("duration", stringResource(R.string.common_seconds_display_1_60), initial = "5", keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            )
            OverviewActionId.CASSIE -> listOf(
                PromptField("message", stringResource(R.string.remote_announcement_text_english)),
                PromptField("translation", stringResource(R.string.remote_subtitle_translation_optional)),
            )
            else -> listOf(PromptField("message", stringResource(R.string.remote_admin_chat_message)))
        }
        PromptDialog(
            title = stringResource(action.label),
            subtitle = stringResource(
                if (action.id == OverviewActionId.BROADCAST) R.string.dashboard_shown_center_every_players_screen
                else R.string.overview_prompt_subtitle,
            ),
            confirmLabel = stringResource(R.string.common_send),
            fields = fields,
            onConfirm = { values ->
                val message = values["message"].orEmpty().trim()
                if (message.isEmpty()) {
                    scope.launch { snackbar.showSnackbar(appString(R.string.dashboard_broadcast_empty_not_sent)) }
                } else {
                    val target = server
                    val body = OverviewActions.commandPayload(
                        action,
                        message = message,
                        durationSeconds = values["duration"]?.toFloatOrNull() ?: 5f,
                        translation = values["translation"].orEmpty().trim(),
                    )
                    if (target != null && body != null) {
                        val path = (action.target as OverviewTarget.Control).path
                        scope.launch {
                            snackbar.showOutcome(
                                ControlRepository.call(target, path, body),
                                appString(successText(action.id)),
                            )
                        }
                    }
                }
            },
            onDismiss = { showPrompt = null },
        )
    }
    showConfirm?.let { action ->
        val body = OverviewActions.commandPayload(action)
        val path = (action.target as? OverviewTarget.Control)?.path
        com.dntof.slconsole.ui.components.ConfirmDialog(
            title = stringResource(confirmTitle(action.id)),
            text = when (action.id) {
                OverviewActionId.ROUND_RESTART -> stringResource(R.string.dashboard_all_players_will_moved_back)
                OverviewActionId.WARHEAD_DETONATE -> stringResource(R.string.remote_warhead_will_detonate_immediately_cant)
                else -> null
            },
            confirmLabel = stringResource(action.label),
            danger = action.danger,
            onConfirm = {
                val target = server
                if (target != null && body != null && path != null) {
                    scope.launch {
                        snackbar.showOutcome(
                            ControlRepository.call(target, path, body),
                            appString(successText(action.id)),
                        )
                    }
                }
            },
            onDismiss = { showConfirm = null },
        )
    }
}

@Composable
private fun QuickActionsCard(
    hasApiKey: Boolean,
    onOpenAllControls: () -> Unit,
    onAction: (OverviewAction) -> Unit,
) {
    val actions = OverviewActions.catalog(hasApiKey)
    SectionCard(
        title = stringResource(R.string.dashboard_quick_actions),
        actions = {
            TextButton(onClick = onOpenAllControls) {
                Text(stringResource(R.string.dashboard_all_controls))
            }
        },
    ) {
        if (actions.any { it.availability == OverviewAvailability.NeedsApiKey }) {
            Text(
                stringResource(R.string.overview_needs_api_key),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }
        actions.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { action ->
                    if (action.id == OverviewActionId.WARHEAD_DETONATE) {
                        Button(
                            onClick = { onAction(action) },
                            enabled = action.canInvoke,
                            modifier = Modifier.weight(1f),
                        ) { ButtonLabel(stringResource(action.label)) }
                    } else {
                        OutlinedButton(
                            onClick = { onAction(action) },
                            enabled = action.canInvoke,
                            modifier = Modifier.weight(1f),
                        ) { ButtonLabel(stringResource(action.label)) }
                    }
                }
                repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@StringRes
private fun confirmTitle(id: OverviewActionId): Int = when (id) {
    OverviewActionId.ROUND_START -> R.string.remote_round_start_title
    OverviewActionId.ROUND_END -> R.string.remote_round_end_title
    OverviewActionId.ROUND_RESTART -> R.string.dashboard_restart_current_round
    OverviewActionId.WARHEAD_START -> R.string.remote_warhead_start_title
    OverviewActionId.WARHEAD_STOP -> R.string.remote_warhead_stop_title
    OverviewActionId.WARHEAD_DETONATE -> R.string.remote_warhead_detonate_title
    else -> R.string.dashboard_quick_actions
}

@StringRes
private fun successText(id: OverviewActionId): Int = when (id) {
    OverviewActionId.BROADCAST -> R.string.common_broadcast_sent
    OverviewActionId.STAFF_CHAT -> R.string.remote_sent_admin_chat
    OverviewActionId.CASSIE -> R.string.remote_cassie_announcement_sent
    OverviewActionId.ROUND_START -> R.string.remote_round_started
    OverviewActionId.ROUND_END -> R.string.remote_round_ended
    OverviewActionId.ROUND_RESTART -> R.string.dashboard_round_restarted
    else -> R.string.remote_warhead_command_executed
}

@Composable
private fun StatusCard(
    state: MonitorEngine.MonitorState.Ready,
    data: ServerData,
    server: ServerConfig?,
    now: Long,
) {
    val nukeActive = !data.nukeStatus.isNullOrBlank() && data.nukeStatus != "未激活"
    AppSurface(Modifier.fillMaxWidth(), role = GlassRole.Panel) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (data.online) UiColors.Online else UiColors.Offline, 14.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clarityMask()) {
                    Text(
                        data.serverName ?: server?.displayName ?: stringResource(R.string.dashboard_unknown_server),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        server?.addressText ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${data.playersCount}/${data.maxPlayers}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (data.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(stringResource(R.string.dashboard_online_players), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoChip(if (data.online) stringResource(R.string.dashboard_online) else stringResource(R.string.dashboard_offline), if (data.online) UiColors.Online else UiColors.Offline)
                InfoChip(data.currentPhase ?: stringResource(R.string.dashboard_unknown_phase), MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Warning,
                    null,
                    Modifier.size(16.dp),
                    tint = if (nukeActive) UiColors.Nuke else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (nukeActive) {
                        val countdown = data.nukeCountdown?.takeIf { it > 0 }?.let { stringResource(R.string.dashboard_left, it) } ?: ""
                        "${data.nukeStatus}$countdown"
                    } else {
                        stringResource(R.string.dashboard_warhead_not_active)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (nukeActive) UiColors.Nuke else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.dashboard_polling_every_updated, server?.refetchIntervalMs?.div(1000) ?: 5, Format.relative(state.fetchedAt, now)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatGrid(
    data: ServerData,
    state: MonitorEngine.MonitorState.Ready,
    now: Long,
) {
    val duration = if (data.roundStarted) {
        val live = data.roundDuration + ((now - state.fetchedAt).coerceAtLeast(0) / 1000).toInt()
        Format.duration(live)
    } else {
        stringResource(R.string.common_not_started)
    }
    val stats = listOf(
        stringResource(R.string.common_phase) to (data.currentPhase ?: stringResource(R.string.common_unknown)),
        stringResource(R.string.dashboard_round) to duration,
        stringResource(R.string.dashboard_latency) to "${data.ping} ms",
        stringResource(R.string.dashboard_round_trip) to "${state.rttMs} ms",
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 720.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            stats.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (label, value) ->
                        AppSurface(Modifier.weight(1f), role = GlassRole.Row) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    value,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HitboxSummaryCard(summary: HitboxSummaryCompact, onOpen: () -> Unit) {
    SectionCard(
        title = stringResource(R.string.hitbox_dashboard_title),
        subtitle = when {
            !summary.enabled -> stringResource(R.string.hitbox_dashboard_disabled)
            summary.totalHits <= 0 -> stringResource(R.string.hitbox_dashboard_empty)
            else -> stringResource(
                R.string.hitbox_dashboard_summary,
                summary.totalHits,
                stringResource(R.string.hitbox_percent, "%.1f".format(summary.headshotRate)),
            )
        },
        actions = {
            TextButton(onClick = onOpen) { Text(stringResource(R.string.hitbox_open)) }
        },
    ) {
        if (summary.enabled && summary.totalHits > 0) {
            listOf(
                HitboxZones.HEAD to R.string.hitbox_zone_head,
                HitboxZones.BODY to R.string.hitbox_coarse_body,
                HitboxZones.LIMB to R.string.hitbox_coarse_limb,
            ).forEach { (key, label) ->
                val stat = HitboxZones.coarse(summary.coarse, key)
                Text(
                    stringResource(
                        R.string.hitbox_dashboard_zone,
                        stringResource(label),
                        stat.hits,
                        stringResource(R.string.hitbox_percent, "%.1f".format(stat.hitPercent)),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private data class DashShortcut(val route: String, @StringRes val label: Int, val icon: ImageVector)

private val DASH_SHORTCUTS = listOf(
    DashShortcut(Routes.PLAYERS, R.string.common_players, Icons.Outlined.Groups),
    DashShortcut(Routes.CONSOLE, R.string.common_console, Icons.Outlined.Terminal),
    DashShortcut(Routes.MAPS, R.string.common_map, Icons.Outlined.Map),
    DashShortcut(Routes.EVENTS, R.string.dashboard_events, Icons.Outlined.Bolt),
    DashShortcut(Routes.REMOTE, R.string.dashboard_remote, Icons.Outlined.SettingsRemote),
    DashShortcut(Routes.VOICE, R.string.dashboard_voice, Icons.Outlined.GraphicEq),
    DashShortcut(Routes.BANS, R.string.dashboard_bans, Icons.Outlined.Gavel),
    DashShortcut(Routes.LOGS, R.string.dashboard_logs, Icons.AutoMirrored.Outlined.Article),
)

@Composable
private fun ShortcutGrid(onNavigate: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.dashboard_go), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 840.dp) 8 else 4
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DASH_SHORTCUTS.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { item ->
                            ShortcutTile(
                                icon = item.icon,
                                label = stringResource(item.label),
                                modifier = Modifier.weight(1f),
                                onClick = { onNavigate(item.route) },
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
