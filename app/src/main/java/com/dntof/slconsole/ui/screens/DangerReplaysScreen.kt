// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Forward5
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay5
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.R
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.ReplayListData
import com.dntof.slconsole.data.model.ReplayMapData
import com.dntof.slconsole.data.model.ReplayRoomMeta
import com.dntof.slconsole.data.model.ReplaySummary
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.RecordingHelpers
import com.dntof.slconsole.data.remote.ReplayEngine
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.DangerReplaysRepo
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.GlassRole
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.KeyValueRow
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.StatusDot
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.ui.withBottomChrome
import com.dntof.slconsole.util.Format
import com.microsoft.clarity.modifiers.clarityMask
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val REPLAY_ZONES = listOf(
    "All" to R.string.map_all,
    "LightContainment" to R.string.map_light_containment,
    "HeavyContainment" to R.string.map_heavy_containment,
    "Entrance" to R.string.map_entrance_zone,
    "Surface" to R.string.danger_replays_zone_surface,
)

private val PLAYBACK_SPEEDS = listOf(0.5f, 1f, 2f, 4f)

@Composable
fun DangerReplaysScreen(
    onExit: () -> Unit,
) {
    if (!DangerZoneAuth.isAuthorized()) {
        LaunchedEffect(Unit) { onExit() }
        return
    }

    val server = rememberActiveServer()
    if (server == null) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp)) {
            EmptyState(
                Icons.Outlined.Map,
                stringResource(R.string.common_no_server_selected),
                stringResource(R.string.common_add_select_server_top_bar),
            )
        }
        return
    }

    val savedRootKey by remember(server.id) {
        ServiceLocator.serverStore.rootKeyFlow(server.id)
    }.collectAsState(initial = null)

    val rootKey = savedRootKey
    if (rootKey == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (rootKey.isBlank()) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp)) {
            EmptyState(
                Icons.Outlined.Warning,
                stringResource(R.string.danger_zone_root_key_not_configured),
                stringResource(R.string.danger_zone_root_key_missing),
            )
        }
        return
    }

    var statusLoading by remember(server.id) { mutableStateOf(true) }
    var dangerStatus by remember(server.id) { mutableStateOf<DangerStatusData?>(null) }
    var listLoading by remember(server.id) { mutableStateOf(false) }
    var listData by remember(server.id) { mutableStateOf<ReplayListData?>(null) }
    var listError by remember(server.id) { mutableStateOf<DangerZoneError?>(null) }
    var refreshTick by remember(server.id) { mutableIntStateOf(0) }
    var selectedReplay by remember(server.id) { mutableStateOf<ReplaySummary?>(null) }

    LaunchedEffect(server.id, rootKey, refreshTick) {
        statusLoading = true
        listError = null
        when (val statusRes = ControlRepository.dangerStatus(server, rootKey)) {
            is ControlRepository.ProbeResult.Success -> {
                dangerStatus = statusRes.data
                statusLoading = false
                if (!statusRes.data.enabled || !statusRes.data.replaysEnabled) {
                    listData = null
                    listLoading = false
                    return@LaunchedEffect
                }
            }
            is ControlRepository.ProbeResult.Failure -> {
                dangerStatus = null
                statusLoading = false
                listError = statusRes.error
                return@LaunchedEffect
            }
        }
        listLoading = true
        when (val res = DangerReplaysRepo.list(server, rootKey, limit = 50)) {
            is DangerReplaysRepo.Result.Ok -> {
                listData = res.data
                listError = null
                selectedReplay?.let { cur ->
                    selectedReplay = res.data.items.find { it.id == cur.id } ?: cur
                }
            }
            is DangerReplaysRepo.Result.Failed -> {
                listError = res.error
            }
        }
        listLoading = false
    }

    if (statusLoading && listData == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val status = dangerStatus
    if (status != null && (!status.enabled || !status.replaysEnabled)) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp).clarityMask()) {
            SectionCard(
                title = stringResource(R.string.danger_replays_title),
                subtitle = "${server.displayName} · ${server.addressText}",
            ) {
                ReplayNoticeBanner(
                    message = stringResource(R.string.danger_replays_disabled_hint),
                    isError = false,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { refreshTick += 1 }) {
                    Text(stringResource(R.string.common_refresh))
                }
            }
        }
        return
    }

    val current = selectedReplay
    if (current != null) {
        ReplayPlayerView(
            server = server,
            rootKey = rootKey,
            summary = current,
            serverMaxFrames = status?.limits?.replayMaxFrames ?: 0,
            onBack = { selectedReplay = null },
        )
    } else {
        ReplaysListView(
            server = server,
            loading = listLoading,
            data = listData,
            error = listError,
            onRefresh = { refreshTick += 1 },
            onSelect = { selectedReplay = it },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplaysListView(
    server: ServerConfig,
    loading: Boolean,
    data: ReplayListData?,
    error: DangerZoneError?,
    onRefresh: () -> Unit,
    onSelect: (ReplaySummary) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().clarityMask(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = stringResource(R.string.danger_replays_title),
                subtitle = "${server.displayName} · ${server.addressText}",
                actions = {
                    TextButton(onClick = onRefresh, enabled = !loading) {
                        Text(stringResource(R.string.common_refresh))
                    }
                },
            ) {
                if (loading && data == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.common_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                error?.let {
                    ReplayNoticeBanner(message = it.userMessage(), isError = true)
                    Spacer(Modifier.height(8.dp))
                }
                data?.let { list ->
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        InfoChip(
                            text = stringResource(R.string.danger_replays_beta_badge),
                            color = UiColors.Pending,
                        )
                        InfoChip(
                            text = stringResource(
                                if (list.recordingEnabled) R.string.danger_replays_capture_on
                                else R.string.danger_replays_capture_off,
                            ),
                            color = if (list.recordingEnabled) UiColors.Online else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        InfoChip(
                            text = stringResource(R.string.danger_replays_count_badge, list.count),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        val items = data?.items.orEmpty()
        if (!loading && error == null && data != null && items.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.Map,
                    title = stringResource(R.string.danger_replays_empty_title),
                    subtitle = stringResource(R.string.danger_replays_empty_subtitle),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                )
            }
        } else {
            items(items, key = { it.id }) { item ->
                ReplaySummaryCard(summary = item, onClick = { onSelect(item) })
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplaySummaryCard(
    summary: ReplaySummary,
    onClick: () -> Unit,
) {
    AppSurface(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        role = GlassRole.Row,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.danger_recordings_round_title, summary.roundNumber),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        summary.id,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                InfoChip(
                    text = stringResource(
                        if (summary.finalized) R.string.danger_recordings_status_finalized
                        else R.string.danger_recordings_status_recording,
                    ),
                    color = if (summary.finalized) UiColors.Online else UiColors.Pending,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    Format.isoTime(summary.startedAt).ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (summary.finalized && summary.durationMs > 0L) {
                    Text(
                        RecordingHelpers.formatMillis(summary.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Format.bytes(summary.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (summary.finalized) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    InfoChip(
                        text = stringResource(R.string.danger_replays_frames_players_chip, summary.frameCount, summary.playerCount),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (summary.truncated) {
                        InfoChip(
                            text = stringResource(R.string.danger_replays_truncated_badge),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Text(
                    stringResource(R.string.danger_replays_unfinished_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayPlayerView(
    server: ServerConfig,
    rootKey: String,
    summary: ReplaySummary,
    serverMaxFrames: Int,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    var mapLoading by remember(summary.id) { mutableStateOf(false) }
    var mapData by remember(summary.id) { mutableStateOf<ReplayMapData?>(null) }
    var framesLoading by remember(summary.id) { mutableStateOf(false) }
    var loadError by remember(summary.id) { mutableStateOf<DangerZoneError?>(null) }
    var timeline by remember(summary.id) { mutableStateOf(ReplayEngine.Timeline.empty()) }
    var pagesLoaded by remember(summary.id) { mutableIntStateOf(0) }
    var hasMorePages by remember(summary.id) { mutableStateOf(false) }
    var nextPageFromMs by remember(summary.id) { mutableStateOf<Long?>(null) }

    var currentMs by remember(summary.id) { mutableLongStateOf(0L) }
    var playing by remember(summary.id) { mutableStateOf(false) }
    var speed by remember(summary.id) { mutableFloatStateOf(1f) }
    var zoneFilter by remember(summary.id) { mutableStateOf("All") }
    var selectedPlayerId by remember(summary.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(summary.id, summary.finalized) {
        if (!summary.finalized) return@LaunchedEffect
        mapLoading = true
        framesLoading = true
        loadError = null
        playing = false
        currentMs = 0L

        val mapRes = DangerReplaysRepo.map(server, rootKey, summary.id)
        mapLoading = false
        val loadedMap = when (mapRes) {
            is DangerReplaysRepo.Result.Ok -> {
                mapData = mapRes.data
                mapRes.data
            }
            is DangerReplaysRepo.Result.Failed -> {
                loadError = mapRes.error
                framesLoading = false
                return@LaunchedEffect
            }
        }

        val framesRes = DangerReplaysRepo.loadFramesPaged(
            server = server,
            rootKey = rootKey,
            id = summary.id,
            fromMs = 0L,
            serverMaxFrames = serverMaxFrames,
            onPage = { acc, pages, more ->
                pagesLoaded = pages
                hasMorePages = more
                timeline = ReplayEngine.Timeline.build(acc, loadedMap.players)
            },
        )
        framesLoading = false
        when (framesRes) {
            is DangerReplaysRepo.Result.Ok -> {
                timeline = ReplayEngine.Timeline.build(framesRes.data.frames, loadedMap.players)
                pagesLoaded = framesRes.data.pagesLoaded
                hasMorePages = framesRes.data.truncatedByClientCap
                nextPageFromMs = framesRes.data.nextFromMs
            }
            is DangerReplaysRepo.Result.Failed -> {
                loadError = framesRes.error
            }
        }
    }

    val durationMs = remember(summary.durationMs, mapData, timeline) {
        maxOf(summary.durationMs, mapData?.durationMs ?: 0L, timeline.maxTimeMs)
    }
    val tickMs = (mapData?.tickMs ?: 200).coerceAtLeast(50).toLong()

    // Playback loop
    LaunchedEffect(playing, speed, durationMs) {
        if (!playing || durationMs <= 0L) return@LaunchedEffect
        while (playing) {
            val stepMs = (50f * speed).toLong().coerceAtLeast(10L)
            delay(50L)
            val next = currentMs + stepMs
            if (next >= durationMs) {
                currentMs = durationMs
                playing = false
            } else {
                currentMs = next
            }
        }
    }

    // Seeded jump when seeking beyond the loaded frame window
    fun seekTo(targetMs: Long) {
        val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
        currentMs = clamped
        val loaded = mapData ?: return
        if (!framesLoading && hasMorePages && clamped > timeline.maxTimeMs) {
            framesLoading = true
            scope.launch {
                val res = DangerReplaysRepo.loadFramesPaged(
                    server = server,
                    rootKey = rootKey,
                    id = summary.id,
                    fromMs = clamped,
                    serverMaxFrames = serverMaxFrames,
                    maxPages = 10,
                )
                framesLoading = false
                if (res is DangerReplaysRepo.Result.Ok) {
                    timeline = ReplayEngine.Timeline.build(res.data.frames, loaded.players)
                    pagesLoaded = res.data.pagesLoaded
                    hasMorePages = res.data.truncatedByClientCap
                    nextPageFromMs = res.data.nextFromMs
                } else if (res is DangerReplaysRepo.Result.Failed) {
                    loadError = res.error
                }
            }
        }
    }

    val activePlayers = remember(timeline, currentMs) {
        timeline.stateAt(currentMs)
    }
    val filteredRooms = remember(mapData, zoneFilter) {
        val all = mapData?.rooms.orEmpty()
        if (zoneFilter == "All") all else all.filter { it.zone.equals(zoneFilter, ignoreCase = true) }
    }
    val filteredPlayers = remember(activePlayers, zoneFilter) {
        if (zoneFilter == "All") activePlayers
        else activePlayers.filter { it.zoneCode.equals(zoneFilter, ignoreCase = true) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().clarityMask(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header card
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        playing = false
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back_list))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.danger_recordings_round_title, summary.roundNumber),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            summary.id,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    InfoChip(
                        text = stringResource(R.string.danger_replays_beta_badge),
                        color = UiColors.Pending,
                    )
                }

                if (!summary.finalized) {
                    Spacer(Modifier.height(8.dp))
                    ReplayNoticeBanner(
                        message = stringResource(R.string.danger_error_replay_not_finalized),
                        isError = false,
                    )
                } else {
                    mapData?.let { map ->
                        Spacer(Modifier.height(8.dp))
                        KeyValueRow(stringResource(R.string.danger_replays_field_coord_space), "${map.coordSpace} (${map.units})", mono = true)
                        KeyValueRow(
                            stringResource(R.string.danger_replays_field_sampling),
                            stringResource(R.string.danger_replays_sampling_value, map.tickMs, map.keyframeMs),
                            mono = true,
                        )
                        KeyValueRow(
                            stringResource(R.string.danger_replays_field_loaded_frames),
                            stringResource(R.string.danger_replays_loaded_frames_value, timeline.frameCount, pagesLoaded),
                            mono = true,
                        )
                        if (map.truncated) {
                            Spacer(Modifier.height(6.dp))
                            ReplayNoticeBanner(
                                message = stringResource(R.string.danger_replays_truncated_notice),
                                isError = false,
                            )
                        }
                    }
                    if (mapLoading || framesLoading) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (mapLoading) {
                                    stringResource(R.string.danger_replays_loading_map)
                                } else {
                                    stringResource(R.string.danger_replays_loading_frames, timeline.frameCount)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    loadError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        ReplayNoticeBanner(message = err.userMessage(), isError = true)
                    }
                }
            }
        }

        if (summary.finalized && mapData != null) {
            // 2D Canvas map + players card
            item {
                ReplayCanvasCard(
                    rooms = filteredRooms,
                    players = filteredPlayers,
                    zoneFilter = zoneFilter,
                    selectedPlayerId = selectedPlayerId,
                    onZoneChange = { zoneFilter = it },
                )
            }

            // Playback controls card
            item {
                SectionCard(
                    title = stringResource(R.string.danger_replays_controls_title),
                    subtitle = stringResource(
                        R.string.danger_replays_active_players_subtitle,
                        activePlayers.size,
                        RecordingHelpers.formatMillis(currentMs),
                        RecordingHelpers.formatMillis(durationMs),
                    ),
                ) {
                    Slider(
                        value = if (durationMs > 0L) currentMs.toFloat().coerceIn(0f, durationMs.toFloat()) else 0f,
                        onValueChange = {
                            playing = false
                            seekTo(it.toLong())
                        },
                        valueRange = 0f..(durationMs.coerceAtLeast(1L).toFloat()),
                        enabled = durationMs > 0L,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            RecordingHelpers.formatMillis(currentMs),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${currentMs} ms",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            RecordingHelpers.formatMillis(durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { playing = false; seekTo(currentMs - 5_000L) }) {
                            Icon(Icons.Outlined.Replay5, stringResource(R.string.danger_replays_back_5s))
                        }
                        IconButton(onClick = { playing = false; seekTo(currentMs - tickMs) }) {
                            Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.danger_replays_prev_tick))
                        }
                        Button(
                            onClick = {
                                if (!playing && currentMs >= durationMs) currentMs = 0L
                                playing = !playing
                            },
                            enabled = durationMs > 0L,
                        ) {
                            Icon(
                                if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (playing) R.string.danger_recordings_pause
                                    else R.string.danger_recordings_play,
                                ),
                            )
                        }
                        IconButton(onClick = { playing = false; seekTo(currentMs + tickMs) }) {
                            Icon(Icons.Outlined.SkipNext, stringResource(R.string.danger_replays_next_tick))
                        }
                        IconButton(onClick = { playing = false; seekTo(currentMs + 5_000L) }) {
                            Icon(Icons.Outlined.Forward5, stringResource(R.string.danger_replays_forward_5s))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PLAYBACK_SPEEDS.forEach { sp ->
                            FilterChip(
                                selected = speed == sp,
                                onClick = { speed = sp },
                                label = { Text("${if (sp == sp.toInt().toFloat()) sp.toInt() else sp}x") },
                            )
                        }
                    }

                    if (hasMorePages && nextPageFromMs != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.danger_replays_more_pages_hint, RecordingHelpers.formatMillis(timeline.maxTimeMs)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Active players roster at current timestamp
            item {
                Text(
                    stringResource(R.string.danger_replays_players_at_time, activePlayers.size),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (activePlayers.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.danger_replays_no_active_players),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(activePlayers, key = { it.playerId }) { p ->
                    val isSelected = selectedPlayerId == p.playerId
                    AppSurface(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { selectedPlayerId = if (isSelected) null else p.playerId },
                        role = GlassRole.Row,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    else Color.Transparent,
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusDot(color = replayTeamColor(p.teamCode), size = 10.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        p.nickname,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (p.npc) {
                                        InfoChip(text = "NPC", color = Color(0xFFA78BFA))
                                    }
                                    if (!p.alive) {
                                        InfoChip(
                                            text = stringResource(R.string.danger_replays_player_dead),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    "${p.roleCode} · ${p.zoneCode} / ${p.roomCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val gridText = if (p.hasRoomGrid) {
                                    stringResource(R.string.danger_replays_grid_coords, p.gx!!, p.gz!!)
                                } else {
                                    stringResource(R.string.danger_replays_off_grid_surface)
                                }
                                Text(
                                    "$gridText · (%.1f, %.1f) · %d°".format(p.x, p.z, p.yaw),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplayCanvasCard(
    rooms: List<ReplayRoomMeta>,
    players: List<ReplayEngine.PlayerState>,
    zoneFilter: String,
    selectedPlayerId: Int?,
    onZoneChange: (String) -> Unit,
) {
    val darkTheme = isSystemInDarkTheme()
    val panelBg = MaterialTheme.colorScheme.surfaceContainerLow
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val labelTextColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val roomLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val selectedRingColor = MaterialTheme.colorScheme.onSurface

    val zoneFillColors = mapOf(
        "LightContainment" to if (darkTheme) Color(0xFF1E3A5F) else Color(0xFFBFDBFE),
        "HeavyContainment" to if (darkTheme) Color(0xFF3B2446) else Color(0xFFE9D5FF),
        "Entrance" to if (darkTheme) Color(0xFF1F4037) else Color(0xFFA7F3D0),
        "Surface" to if (darkTheme) Color(0xFF374151) else Color(0xFFE5E7EB),
    )
    val zoneStrokeColors = mapOf(
        "LightContainment" to Color(0xFF60A5FA),
        "HeavyContainment" to Color(0xFFC084FC),
        "Entrance" to Color(0xFF34D399),
        "Surface" to Color(0xFF9CA3AF),
    )

    var zoom by remember(zoneFilter) { mutableFloatStateOf(1f) }
    var panX by remember(zoneFilter) { mutableFloatStateOf(0f) }
    var panY by remember(zoneFilter) { mutableFloatStateOf(0f) }

    val bounds = remember(rooms, players.isEmpty(), zoneFilter) {
        // 初始视图贴合房间包围盒:只留半个房间格子的边距,设施铺满卡片宽度
        ReplayEngine.computeBounds(rooms, players, paddingMeters = 8.0)
    }
    val useGridFallback = remember(rooms) {
        rooms.isNotEmpty() && rooms.all { it.x == 0.0 && it.z == 0.0 }
    }
    // 画布宽高比跟着地图范围走,地图铺满卡片宽度,不再被固定高度压成窄条
    val mapAspect = remember(bounds) {
        val sx = (bounds.maxX - bounds.minX).coerceAtLeast(10.0)
        val sz = (bounds.maxZ - bounds.minZ).coerceAtLeast(10.0)
        (sx / sz).toFloat().coerceIn(0.85f, 1.8f)
    }
    val roomLabels = remember(rooms) { rooms.map { ReplayMapLabels.displayName(it.name, it.shape) } }

    SectionCard(
        title = stringResource(R.string.danger_replays_map_canvas_title),
        subtitle = stringResource(R.string.danger_replays_map_canvas_subtitle, rooms.size, players.size),
        actions = {
            IconButton(onClick = { zoom = 1f; panX = 0f; panY = 0f }) {
                Icon(Icons.Outlined.CenterFocusWeak, stringResource(R.string.danger_replays_reset_view))
            }
        },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            REPLAY_ZONES.forEach { (key, labelRes) ->
                FilterChip(
                    selected = zoneFilter == key,
                    onClick = { onZoneChange(key) },
                    label = { Text(stringResource(labelRes)) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(mapAspect)
                .clip(RoundedCornerShape(12.dp))
                .background(panelBg)
                .clipToBounds()
                .pointerInput(zoneFilter) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                zoom = (zoom * zoomChange).coerceIn(0.6f, 6f)
                                panX += panChange.x
                                panY += panChange.y
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val spanX = (bounds.maxX - bounds.minX).coerceAtLeast(10.0)
                val spanZ = (bounds.maxZ - bounds.minZ).coerceAtLeast(10.0)
                val baseScale = min(size.width / spanX, size.height / spanZ).toFloat()
                val scale = baseScale * zoom
                val worldCenterX = (bounds.minX + bounds.maxX) / 2.0
                val worldCenterZ = (bounds.minZ + bounds.maxZ) / 2.0
                val canvasCenterX = size.width / 2f + panX
                val canvasCenterY = size.height / 2f + panY

                fun toCanvas(wx: Double, wz: Double): Offset {
                    val cx = canvasCenterX + ((wx - worldCenterX) * scale).toFloat()
                    val cy = canvasCenterY - ((wz - worldCenterZ) * scale).toFloat()
                    return Offset(cx, cy)
                }

                // Subtle background grid
                val gridStepMeters = 15.0
                val firstX = kotlin.math.floor(bounds.minX / gridStepMeters) * gridStepMeters
                var gxLine = firstX
                while (gxLine <= bounds.maxX) {
                    val pTop = toCanvas(gxLine, bounds.maxZ)
                    val pBot = toCanvas(gxLine, bounds.minZ)
                    drawLine(gridColor, Offset(pTop.x, 0f), Offset(pBot.x, size.height), strokeWidth = 1f)
                    gxLine += gridStepMeters
                }
                val firstZ = kotlin.math.floor(bounds.minZ / gridStepMeters) * gridStepMeters
                var gzLine = firstZ
                while (gzLine <= bounds.maxZ) {
                    val pLeft = toCanvas(bounds.minX, gzLine)
                    val pRight = toCanvas(bounds.maxX, gzLine)
                    drawLine(gridColor, Offset(0f, pLeft.y), Offset(size.width, pRight.y), strokeWidth = 1f)
                    gzLine += gridStepMeters
                }

                // Draw rooms on grid
                // 房间格子是 13.5 m 见方,屏幕边长随缩放等比变化(不再封顶),标签字号跟着格子走
                val roomSizePx = (13.5f * scale).coerceAtLeast(2f)
                val halfRoom = roomSizePx / 2f
                val corner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                val roomPaint = Paint().apply {
                    isAntiAlias = true
                    color = roomLabelColor
                    textAlign = Paint.Align.CENTER
                }
                val labelMeasurer = ReplayMapLabels.Measurer { text, fontPx ->
                    roomPaint.textSize = fontPx
                    roomPaint.measureText(text)
                }

                rooms.forEach { room ->
                    val rx = if (useGridFallback && room.gx != null) room.gx * 15.0 else room.x
                    val rz = if (useGridFallback && room.gz != null) room.gz * 15.0 else room.z
                    val center = toCanvas(rx, rz)
                    val fill = zoneFillColors[room.zone] ?: Color(0xFF475569)
                    val stroke = zoneStrokeColors[room.zone] ?: Color(0xFF94A3B8)
                    drawRoundRect(
                        color = fill.copy(alpha = 0.72f),
                        topLeft = Offset(center.x - halfRoom, center.y - halfRoom),
                        size = Size(roomSizePx, roomSizePx),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = stroke.copy(alpha = 0.65f),
                        topLeft = Offset(center.x - halfRoom, center.y - halfRoom),
                        size = Size(roomSizePx, roomSizePx),
                        cornerRadius = corner,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }

                // 房间名(第二遍,压在所有格子之上):字号是格子边长的固定比例,随格子一起缩放;
                // 放不进格子就不画,画的时候再按格子裁剪。同一位置叠放的房间只画第一个标签,避免重影。
                // 玩家在这之后绘制,名字永远在房间文字之上。
                val labelCenters = ArrayList<Offset>()
                rooms.forEachIndexed { roomIndex, room ->
                    val rx = if (useGridFallback && room.gx != null) room.gx * 15.0 else room.x
                    val rz = if (useGridFallback && room.gz != null) room.gz * 15.0 else room.z
                    val center = toCanvas(rx, rz)
                    val layout = ReplayMapLabels.fit(roomLabels.getOrElse(roomIndex) { "" }, roomSizePx, labelMeasurer)
                    if (layout == null) return@forEachIndexed
                    if (labelCenters.any { kotlin.math.abs(it.x - center.x) < halfRoom && kotlin.math.abs(it.y - center.y) < halfRoom }) {
                        return@forEachIndexed
                    }
                    labelCenters += center
                    val nc = drawContext.canvas.nativeCanvas
                    nc.save()
                    nc.clipRect(center.x - halfRoom, center.y - halfRoom, center.x + halfRoom, center.y + halfRoom)
                    roomPaint.textSize = layout.fontPx
                    val blockH = layout.lineHeightPx * layout.lines.size
                    val fm = roomPaint.fontMetrics
                    var baseline = center.y - blockH / 2f + (layout.lineHeightPx - (fm.descent - fm.ascent)) / 2f - fm.ascent
                    layout.lines.forEach { line ->
                        nc.drawText(line, center.x, baseline, roomPaint)
                        baseline += layout.lineHeightPx
                    }
                    nc.restore()
                }
                // Draw players with yaw arrows & Surface/off-grid indication
                val namePaint = Paint().apply {
                    isAntiAlias = true
                    color = labelTextColor
                    textSize = 10.dp.toPx()
                    textAlign = Paint.Align.LEFT
                }
                // 玩家名带一圈面板底色描边,压在房间格子上也读得清
                val nameHaloPaint = Paint(namePaint).apply {
                    color = panelBg.toArgb()
                    style = Paint.Style.STROKE
                    strokeWidth = 3.dp.toPx()
                    strokeJoin = Paint.Join.ROUND
                }
                val dotRadius = 5.5.dp.toPx()

                players.forEach { p ->
                    val pt = toCanvas(p.x, p.z)
                    val baseColor = replayTeamColor(p.teamCode)
                    val drawColor = if (p.alive) baseColor else baseColor.copy(alpha = 0.4f)
                    val isSelected = selectedPlayerId == p.playerId

                    // Yaw direction arrow (Unity yaw: 0° = +Z, 90° = +X)
                    val rad = Math.toRadians(p.yaw.toDouble())
                    val dx = sin(rad).toFloat()
                    val dy = -cos(rad).toFloat()
                    val arrowLen = dotRadius * 2.2f
                    drawLine(
                        color = drawColor,
                        start = pt,
                        end = Offset(pt.x + dx * arrowLen, pt.y + dy * arrowLen),
                        strokeWidth = 2.dp.toPx(),
                    )

                    if (p.npc) {
                        // Diamond marker for NPCs
                        val r = dotRadius * 1.15f
                        val path = Path().apply {
                            moveTo(pt.x, pt.y - r)
                            lineTo(pt.x + r, pt.y)
                            lineTo(pt.x, pt.y + r)
                            lineTo(pt.x - r, pt.y)
                            close()
                        }
                        drawPath(path, color = drawColor)
                    } else {
                        drawCircle(color = drawColor, radius = dotRadius, center = pt)
                    }

                    // Surface / off-grid ring when gx/gz are null
                    if (!p.hasRoomGrid) {
                        drawCircle(
                            color = Color(0xFFF59E0B),
                            radius = dotRadius + 2.5.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 1.2.dp.toPx()),
                        )
                    }

                    if (isSelected) {
                        drawCircle(
                            color = selectedRingColor,
                            radius = dotRadius + 4.5.dp.toPx(),
                            center = pt,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }

                    val nameX = pt.x + dotRadius + 4.dp.toPx()
                    val nameY = pt.y + 3.dp.toPx()
                    val nick = p.nickname.take(14)
                    drawContext.canvas.nativeCanvas.drawText(nick, nameX, nameY, nameHaloPaint)
                    drawContext.canvas.nativeCanvas.drawText(nick, nameX, nameY, namePaint)
                }
            }
        }
    }
}

@Composable
private fun ReplayNoticeBanner(
    message: String,
    isError: Boolean,
) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    }
    val border = if (isError) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val tint = if (isError) MaterialTheme.colorScheme.error else Color(0xFFF59E0B)
    val textColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.Warning,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.padding(top = 1.dp).size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
            )
        }
    }
}

private fun replayTeamColor(teamCode: String): Color = when (teamCode.lowercase()) {
    "classd" -> Color(0xFFF59E0B)
    "chaosinsurgency" -> Color(0xFF34D399)
    "foundationforces", "scientists" -> Color(0xFF60A5FA)
    "scps" -> Color(0xFFEF4444)
    "dead", "spectator" -> Color(0xFF9CA3AF)
    "otheralive", "tutorial" -> Color(0xFFA78BFA)
    else -> Color(0xFF2DD4BF)
}
