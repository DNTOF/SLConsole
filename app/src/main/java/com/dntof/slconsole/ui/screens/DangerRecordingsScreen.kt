// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.R
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.RecordingListData
import com.dntof.slconsole.data.model.RecordingSegment
import com.dntof.slconsole.data.model.RecordingSpeakerSnapshot
import com.dntof.slconsole.data.model.RecordingSummary
import com.dntof.slconsole.data.model.RecordingTimelineData
import com.dntof.slconsole.data.model.RecordingTrackInfo
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.RecordingAudioPlayer
import com.dntof.slconsole.data.remote.RecordingHelpers
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.DangerRecordingsRepo
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.ButtonLabel
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.GlassRole
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.KeyValueRow
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.ui.withBottomChrome
import com.dntof.slconsole.util.Format
import com.dntof.slconsole.util.appString
import com.microsoft.clarity.modifiers.clarityMask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private data class SaveDocRequest(
    val filename: String,
    val mimeType: String,
)

private class CreateRecordingDocumentContract : ActivityResultContract<SaveDocRequest, Uri?>() {
    override fun createIntent(context: Context, input: SaveDocRequest): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.filename)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

private data class PendingDownload(
    val recordingId: String,
    val file: String,
    val trackId: String? = null,
    val include: List<String> = emptyList(),
    val exclude: List<String> = emptyList(),
    val suggestedName: String,
)

private data class DownloadProgressState(
    val label: String,
    val doneBytes: Long,
    val totalBytes: Long,
)

@Composable
fun DangerRecordingsScreen(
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
                Icons.Outlined.GraphicEq,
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
    var listData by remember(server.id) { mutableStateOf<RecordingListData?>(null) }
    var listError by remember(server.id) { mutableStateOf<DangerZoneError?>(null) }
    var refreshTick by remember(server.id) { mutableIntStateOf(0) }
    var selectedRecording by remember(server.id) { mutableStateOf<RecordingSummary?>(null) }

    LaunchedEffect(server.id, rootKey, refreshTick) {
        statusLoading = true
        listError = null
        val statusRes = ControlRepository.dangerStatus(server, rootKey)
        when (statusRes) {
            is ControlRepository.ProbeResult.Success -> {
                dangerStatus = statusRes.data
                statusLoading = false
                if (!statusRes.data.enabled || !statusRes.data.recordingsEnabled) {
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
        when (val res = DangerRecordingsRepo.list(server, rootKey, limit = 50)) {
            is DangerRecordingsRepo.Result.Ok -> {
                listData = res.data
                listError = null
                selectedRecording?.let { current ->
                    selectedRecording = res.data.recordings.find { it.id == current.id } ?: current
                }
            }
            is DangerRecordingsRepo.Result.Failed -> {
                listError = res.error
            }
        }
        listLoading = false
    }

    val status = dangerStatus
    if (statusLoading && listData == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (status != null && (!status.enabled || !status.recordingsEnabled)) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp).clarityMask()) {
            SectionCard(
                title = stringResource(R.string.danger_recordings_title),
                subtitle = "${server.displayName} · ${server.addressText}",
            ) {
                RecordingsBanner(
                    message = stringResource(R.string.danger_recordings_disabled_hint),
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

    val currentDetail = selectedRecording
    if (currentDetail != null) {
        RecordingDetailView(
            server = server,
            rootKey = rootKey,
            recording = currentDetail,
            serverChunkCap = status?.limits?.recordingChunkBytes ?: 0L,
            onBack = { selectedRecording = null },
        )
    } else {
        RecordingsListView(
            server = server,
            loading = listLoading,
            data = listData,
            error = listError,
            onRefresh = { refreshTick += 1 },
            onSelect = { selectedRecording = it },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingsListView(
    server: ServerConfig,
    loading: Boolean,
    data: RecordingListData?,
    error: DangerZoneError?,
    onRefresh: () -> Unit,
    onSelect: (RecordingSummary) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().clarityMask(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = stringResource(R.string.danger_recordings_title),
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
                    RecordingsBanner(message = it.userMessage(), isError = true)
                    Spacer(Modifier.height(8.dp))
                }
                data?.let { list ->
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        InfoChip(
                            text = stringResource(
                                if (list.recordingEnabled) R.string.danger_recordings_capture_on
                                else R.string.danger_recordings_capture_off,
                            ),
                            color = if (list.recordingEnabled) UiColors.Online else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        InfoChip(
                            text = stringResource(R.string.danger_recordings_count_badge, list.count),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (!list.dirConfigured) {
                            InfoChip(
                                text = stringResource(R.string.danger_recordings_dir_missing),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        val items = data?.recordings.orEmpty()
        if (!loading && error == null && data != null && items.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.GraphicEq,
                    title = stringResource(R.string.danger_recordings_empty_title),
                    subtitle = stringResource(R.string.danger_recordings_empty_subtitle),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                )
            }
        } else {
            items(items, key = { it.id }) { rec ->
                RecordingSummaryCard(recording = rec, onClick = { onSelect(rec) })
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingSummaryCard(
    recording: RecordingSummary,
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
            val playback = RecordingHelpers.playbackPlan(recording)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.danger_recordings_round_title, recording.roundNumber),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        recording.id,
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
                        if (recording.finalized) R.string.danger_recordings_status_finalized
                        else R.string.danger_recordings_status_recording,
                    ),
                    color = if (recording.finalized) UiColors.Online else UiColors.Pending,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val layoutLabel = when {
                    recording.isPlayerTracks -> stringResource(R.string.danger_recordings_layout_player_tracks)
                    recording.isLegacyChannels -> stringResource(R.string.danger_recordings_layout_legacy_channels)
                    else -> stringResource(R.string.danger_recordings_layout_pending)
                }
                val layoutColor = when {
                    recording.isPlayerTracks -> MaterialTheme.colorScheme.primary
                    recording.isLegacyChannels -> UiColors.Pending
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                InfoChip(text = layoutLabel, color = layoutColor)

                if (recording.finalized) {
                    InfoChip(
                        text = stringResource(
                            if (playback.previewMix) R.string.danger_recordings_mixable
                            else R.string.danger_recordings_not_mixable,
                        ),
                        color = if (playback.previewMix) {
                            UiColors.Online
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    Format.isoTime(recording.startedAt).ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (recording.durationMs > 0L) {
                    Text(
                        RecordingHelpers.formatMillis(recording.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    Format.bytes(recording.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (recording.tracks.isNotEmpty() || recording.participants.isNotEmpty()) {
                Text(
                    stringResource(
                        R.string.danger_recordings_tracks_participants_summary,
                        recording.tracks.size,
                        recording.participants.size,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (recording.participants.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    recording.participants.take(8).forEach { p ->
                        val label = "${p.nickname.ifBlank { p.trackId }} · ${RecordingHelpers.formatMillis(p.speakingMs)}"
                        InfoChip(text = label, color = MaterialTheme.colorScheme.secondary)
                    }
                    if (recording.participants.size > 8) {
                        InfoChip(
                            text = "+${recording.participants.size - 8}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (!recording.finalized) {
                Text(
                    stringResource(R.string.danger_recordings_unfinished_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (recording.isLegacyChannels) {
                Text(
                    stringResource(R.string.danger_recordings_legacy_not_mixable_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (playback.legacyZipOnly) {
                Text(
                    stringResource(R.string.danger_recordings_mix_unavailable_zip_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingDetailView(
    server: ServerConfig,
    rootKey: String,
    recording: RecordingSummary,
    serverChunkCap: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()

    val player = remember(server.id, recording.id) { RecordingAudioPlayer() }
    val playerState by player.uiState.collectAsState()

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    // Timeline state
    var timelineLoading by remember(recording.id) { mutableStateOf(false) }
    var timelineData by remember(recording.id) { mutableStateOf<RecordingTimelineData?>(null) }
    var timelineError by remember(recording.id) { mutableStateOf<DangerZoneError?>(null) }
    var selectedSegment by remember(recording.id) { mutableStateOf<RecordingSegment?>(null) }

    // Preview source state: null = mix, non-null = track_id
    val playback = RecordingHelpers.playbackPlan(recording)
    val defaultTrackId = remember(recording.id) {
        if (playback.previewMix) null
        else recording.tracks.firstOrNull()?.trackId
    }
    var activeTrackId by remember(recording.id) { mutableStateOf(defaultTrackId) }
    var soloTracks by remember(recording.id) { mutableStateOf(setOf<String>()) }
    var mutedTracks by remember(recording.id) { mutableStateOf(setOf<String>()) }

    // Download state
    var pendingSafDownload by remember(recording.id) { mutableStateOf<PendingDownload?>(null) }
    var downloadProgress by remember(recording.id) { mutableStateOf<DownloadProgressState?>(null) }
    var downloadError by remember(recording.id) { mutableStateOf<String?>(null) }
    var downloadJob by remember(recording.id) { mutableStateOf<Job?>(null) }

    DisposableEffect(recording.id) {
        onDispose { downloadJob?.cancel() }
    }

    fun runDownloadToSaf(req: PendingDownload, uri: Uri) {
        downloadJob?.cancel()
        downloadError = null
        downloadProgress = DownloadProgressState(req.suggestedName, 0L, 0L)
        downloadJob = scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: return@withContext DangerRecordingsRepo.Result.Failed(
                            DangerZoneError.Other(appString(R.string.danger_recordings_download_open_failed)),
                        )
                    out.use { stream ->
                        DangerRecordingsRepo.downloadToStream(
                            server = server,
                            rootKey = rootKey,
                            id = req.recordingId,
                            file = req.file,
                            output = stream,
                            trackId = req.trackId,
                            include = req.include,
                            exclude = req.exclude,
                            serverChunkCap = serverChunkCap,
                            onProgress = { done, total ->
                                downloadProgress = DownloadProgressState(req.suggestedName, done, total)
                            },
                        )
                    }
                }
                downloadProgress = null
                when (res) {
                    is DangerRecordingsRepo.Result.Ok -> {
                        snackbar.showSnackbar(
                            appString(
                                R.string.danger_recordings_download_done,
                                req.suggestedName,
                                Format.bytes(res.data.totalBytes),
                            ),
                            withDismissAction = true,
                        )
                    }
                    is DangerRecordingsRepo.Result.Failed -> {
                        downloadError = res.error.userMessage()
                    }
                }
            } catch (_: CancellationException) {
                downloadProgress = null
                snackbar.showSnackbar(appString(R.string.danger_recordings_download_cancelled))
            }
        }
    }

    fun runDownloadToAppStorage(req: PendingDownload) {
        downloadJob?.cancel()
        downloadError = null
        downloadProgress = DownloadProgressState(req.suggestedName, 0L, 0L)
        downloadJob = scope.launch {
            try {
                val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                val targetDir = File(baseDir, "recordings").apply { mkdirs() }
                val targetFile = File(targetDir, req.suggestedName)
                val tempFile = File(targetDir, "${req.suggestedName}.part")
                val res = withContext(Dispatchers.IO) {
                    try {
                        FileOutputStream(tempFile).use { stream ->
                            DangerRecordingsRepo.downloadToStream(
                                server = server,
                                rootKey = rootKey,
                                id = req.recordingId,
                                file = req.file,
                                output = stream,
                                trackId = req.trackId,
                                include = req.include,
                                exclude = req.exclude,
                                serverChunkCap = serverChunkCap,
                                onProgress = { done, total ->
                                    downloadProgress = DownloadProgressState(req.suggestedName, done, total)
                                },
                            )
                        }.also { outcome ->
                            if (outcome is DangerRecordingsRepo.Result.Ok) {
                                if (targetFile.exists()) targetFile.delete()
                                tempFile.renameTo(targetFile)
                            } else {
                                tempFile.delete()
                            }
                        }
                    } catch (e: CancellationException) {
                        tempFile.delete()
                        throw e
                    } catch (e: Exception) {
                        tempFile.delete()
                        DangerRecordingsRepo.Result.Failed(
                            DangerZoneError.Other(e.message ?: appString(R.string.common_unknown_error)),
                        )
                    }
                }
                downloadProgress = null
                when (res) {
                    is DangerRecordingsRepo.Result.Ok -> {
                        snackbar.showSnackbar(
                            appString(
                                R.string.danger_recordings_download_saved_app_dir,
                                targetFile.absolutePath,
                            ),
                            withDismissAction = true,
                        )
                    }
                    is DangerRecordingsRepo.Result.Failed -> {
                        downloadError = res.error.userMessage()
                    }
                }
            } catch (_: CancellationException) {
                downloadProgress = null
                snackbar.showSnackbar(appString(R.string.danger_recordings_download_cancelled))
            }
        }
    }

    val safLauncher = rememberLauncherForActivityResult(CreateRecordingDocumentContract()) { uri ->
        val pending = pendingSafDownload
        pendingSafDownload = null
        if (uri != null && pending != null) {
            runDownloadToSaf(pending, uri)
        }
    }

    fun requestSafDownload(file: String, trackId: String? = null) {
        val suggested = RecordingHelpers.suggestedDownloadName(recording.id, file, trackId)
        val req = PendingDownload(
            recordingId = recording.id,
            file = file,
            trackId = trackId,
            include = if (file == "mix") soloTracks.toList() else emptyList(),
            exclude = if (file == "mix") mutedTracks.toList() else emptyList(),
            suggestedName = suggested,
        )
        pendingSafDownload = req
        safLauncher.launch(SaveDocRequest(suggested, RecordingHelpers.mimeTypeForFile(file)))
    }

    fun requestAppDirDownload(file: String, trackId: String? = null) {
        val suggested = RecordingHelpers.suggestedDownloadName(recording.id, file, trackId)
        runDownloadToAppStorage(
            PendingDownload(
                recordingId = recording.id,
                file = file,
                trackId = trackId,
                include = if (file == "mix") soloTracks.toList() else emptyList(),
                exclude = if (file == "mix") mutedTracks.toList() else emptyList(),
                suggestedName = suggested,
            ),
        )
    }

    // Load timeline for finalized non-legacy recordings
    LaunchedEffect(recording.id, recording.finalized, recording.isLegacyChannels, recording.speakersAvailable) {
        if (!recording.finalized) {
            timelineData = null
            timelineError = null
            return@LaunchedEffect
        }
        if (recording.isLegacyChannels && !recording.speakersAvailable) {
            timelineData = null
            timelineError = null
            return@LaunchedEffect
        }
        timelineLoading = true
        when (val res = DangerRecordingsRepo.timeline(server, rootKey, recording.id)) {
            is DangerRecordingsRepo.Result.Ok -> {
                timelineData = res.data
                timelineError = null
            }
            is DangerRecordingsRepo.Result.Failed -> {
                timelineData = null
                timelineError = res.error
            }
        }
        timelineLoading = false
    }

    val effectiveTracks: List<RecordingTrackInfo> = remember(recording.tracks, timelineData) {
        if (timelineData != null && timelineData!!.tracks.isNotEmpty()) timelineData!!.tracks
        else recording.tracks
    }

    val effectiveDurationMs = remember(recording.durationMs, timelineData, activeTrackId, effectiveTracks) {
        if (activeTrackId == null) {
            (timelineData?.durationMs ?: recording.durationMs).coerceAtLeast(0L)
        } else {
            effectiveTracks.find { it.trackId == activeTrackId }?.durationMs
                ?: (timelineData?.durationMs ?: recording.durationMs).coerceAtLeast(0L)
        }
    }

    fun startPlayback(trackIdOverride: String? = activeTrackId, startMs: Long = 0L) {
        if (!recording.finalized) return
        val file = if (trackIdOverride == null) "mix" else "track"
        if (file == "mix" && (!recording.mixAvailable || recording.isLegacyChannels)) return
        val inc = if (file == "mix") soloTracks.toList() else emptyList()
        val exc = if (file == "mix") mutedTracks.toList() else emptyList()
        val streamPath = RecordingHelpers.buildStreamPath(
            id = recording.id,
            file = file,
            trackId = trackIdOverride,
            include = inc,
            exclude = exc,
        )
        val sourceKey = "$file:${trackIdOverride ?: "all"}:${inc.sorted()}:${exc.sorted()}"
        val hintMs = if (trackIdOverride == null) {
            (timelineData?.durationMs ?: recording.durationMs).coerceAtLeast(0L)
        } else {
            effectiveTracks.find { it.trackId == trackIdOverride }?.durationMs ?: recording.durationMs
        }
        player.playStream(
            server = server,
            rootKey = rootKey,
            streamPath = streamPath,
            sourceKey = sourceKey,
            hintDurationMs = hintMs,
            startMs = startMs,
        )
    }

    val lanes = remember(timelineData) {
        timelineData?.let { RecordingHelpers.buildSpeakerLanes(it) }.orEmpty()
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
                        player.stop()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back_list))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.danger_recordings_round_title, recording.roundNumber),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            recording.id,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    InfoChip(
                        text = stringResource(
                            if (recording.finalized) R.string.danger_recordings_status_finalized
                            else R.string.danger_recordings_status_recording,
                        ),
                        color = if (recording.finalized) UiColors.Online else UiColors.Pending,
                    )
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow(
                    stringResource(R.string.danger_recordings_field_layout),
                    when {
                        recording.isPlayerTracks -> stringResource(R.string.danger_recordings_layout_player_tracks)
                        recording.isLegacyChannels -> stringResource(R.string.danger_recordings_layout_legacy_channels)
                        else -> stringResource(R.string.danger_recordings_layout_pending)
                    },
                )
                KeyValueRow(
                    stringResource(R.string.danger_recordings_field_started_at),
                    recording.startedAt.ifBlank { "-" },
                    mono = true,
                )
                KeyValueRow(
                    stringResource(R.string.danger_recordings_field_duration),
                    RecordingHelpers.formatMillis(timelineData?.durationMs ?: recording.durationMs),
                    mono = true,
                )
                KeyValueRow(
                    stringResource(R.string.danger_recordings_field_size),
                    Format.bytes(recording.sizeBytes),
                    mono = true,
                )
                recording.sha256?.takeIf { it.isNotBlank() }?.let { hash ->
                    KeyValueRow(
                        stringResource(R.string.danger_recordings_field_sha256),
                        hash.take(16) + "…",
                        mono = true,
                    )
                }
                if (!recording.finalized) {
                    Spacer(Modifier.height(8.dp))
                    RecordingsBanner(
                        message = stringResource(R.string.danger_recordings_unfinished_detail_notice),
                        isError = false,
                    )
                } else if (recording.isLegacyChannels) {
                    Spacer(Modifier.height(8.dp))
                    RecordingsBanner(
                        message = stringResource(R.string.danger_recordings_legacy_detail_notice),
                        isError = false,
                    )
                } else if (playback.legacyZipOnly) {
                    Spacer(Modifier.height(8.dp))
                    RecordingsBanner(
                        message = stringResource(R.string.danger_recordings_mix_unavailable_zip_hint),
                        isError = false,
                    )
                }
            }
        }

        // Online preview player card (2.8)
        item {
            PreviewPlayerCard(
                recording = recording,
                tracks = effectiveTracks,
                activeTrackId = activeTrackId,
                soloTracks = soloTracks,
                mutedTracks = mutedTracks,
                hintDurationMs = effectiveDurationMs,
                playerState = playerState,
                onSelectSource = { newTrackId ->
                    activeTrackId = newTrackId
                    player.stop()
                },
                onToggleSolo = { tid ->
                    soloTracks = if (tid in soloTracks) soloTracks - tid else soloTracks + tid
                    if (activeTrackId == null && playerState.state == RecordingAudioPlayer.PlaybackState.PLAYING) {
                        startPlayback(null, playerState.positionMs)
                    }
                },
                onToggleMute = { tid ->
                    mutedTracks = if (tid in mutedTracks) mutedTracks - tid else mutedTracks + tid
                    if (activeTrackId == null && playerState.state == RecordingAudioPlayer.PlaybackState.PLAYING) {
                        startPlayback(null, playerState.positionMs)
                    }
                },
                onPlayOrToggle = {
                    when (playerState.state) {
                        RecordingAudioPlayer.PlaybackState.PLAYING,
                        RecordingAudioPlayer.PlaybackState.PAUSED,
                        RecordingAudioPlayer.PlaybackState.ENDED,
                        -> player.togglePlayPause()
                        else -> startPlayback(activeTrackId, 0L)
                    }
                },
                onStop = { player.stop() },
                onSeekMs = { targetMs ->
                    if (playerState.state == RecordingAudioPlayer.PlaybackState.IDLE ||
                        playerState.state == RecordingAudioPlayer.PlaybackState.ERROR
                    ) {
                        startPlayback(activeTrackId, targetMs)
                    } else {
                        player.seekToMs(targetMs)
                    }
                },
            )
        }

        // Speaker timeline section (2.6 + 2.3)
        if (recording.finalized && !recording.isLegacyChannels) {
            item {
                SpeakerTimelineCard(
                    loading = timelineLoading,
                    timeline = timelineData,
                    lanes = lanes,
                    error = timelineError,
                    playheadMs = if (activeTrackId == null) playerState.positionMs else -1L,
                    selectedSegment = selectedSegment,
                    onSelectSegment = { seg ->
                        selectedSegment = seg
                        if (recording.mixAvailable && activeTrackId == null) {
                            if (playerState.state == RecordingAudioPlayer.PlaybackState.PLAYING ||
                                playerState.state == RecordingAudioPlayer.PlaybackState.PAUSED
                            ) {
                                player.seekToMs(seg.startMs)
                            }
                        }
                    },
                    onSeekTimelineMs = { tMs ->
                        if (recording.mixAvailable) {
                            activeTrackId = null
                            if (playerState.state == RecordingAudioPlayer.PlaybackState.PLAYING ||
                                playerState.state == RecordingAudioPlayer.PlaybackState.PAUSED
                            ) {
                                player.seekToMs(tMs)
                            } else {
                                startPlayback(null, tMs)
                            }
                        }
                    },
                )
            }

            if (lanes.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.danger_recordings_speakers_heading, lanes.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(lanes, key = { it.trackId }) { lane ->
                    val trackInfo = effectiveTracks.find { it.trackId == lane.trackId }
                    SpeakerLaneCard(
                        lane = lane,
                        trackInfo = trackInfo,
                        snapshots = timelineData?.snapshots.orEmpty(),
                        finalized = recording.finalized,
                        mixAvailable = recording.mixAvailable && !recording.isLegacyChannels,
                        isSolo = lane.trackId in soloTracks,
                        isMuted = lane.trackId in mutedTracks,
                        downloading = downloadProgress != null,
                        onPlayTrack = {
                            activeTrackId = lane.trackId
                            startPlayback(lane.trackId, 0L)
                        },
                        onToggleSolo = {
                            soloTracks = if (lane.trackId in soloTracks) soloTracks - lane.trackId else soloTracks + lane.trackId
                        },
                        onToggleMute = {
                            mutedTracks = if (lane.trackId in mutedTracks) mutedTracks - lane.trackId else mutedTracks + lane.trackId
                        },
                        onDownloadTrack = { requestSafDownload("track", lane.trackId) },
                        onTapSegment = { seg ->
                            selectedSegment = seg
                            if (recording.mixAvailable) {
                                activeTrackId = null
                                if (playerState.state == RecordingAudioPlayer.PlaybackState.PLAYING ||
                                    playerState.state == RecordingAudioPlayer.PlaybackState.PAUSED
                                ) {
                                    player.seekToMs(seg.startMs)
                                } else {
                                    startPlayback(null, seg.startMs)
                                }
                            }
                        },
                    )
                }
            }
        }

        // Downloads section (2.7 read_chunk)
        item {
            RecordingDownloadsCard(
                recording = recording,
                downloadProgress = downloadProgress,
                downloadError = downloadError,
                onDownloadSaf = { file -> requestSafDownload(file) },
                onDownloadAppDir = { file -> requestAppDirDownload(file) },
                onCancelDownload = { downloadJob?.cancel() },
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewPlayerCard(
    recording: RecordingSummary,
    tracks: List<RecordingTrackInfo>,
    activeTrackId: String?,
    soloTracks: Set<String>,
    mutedTracks: Set<String>,
    hintDurationMs: Long,
    playerState: RecordingAudioPlayer.UiState,
    onSelectSource: (String?) -> Unit,
    onToggleSolo: (String) -> Unit,
    onToggleMute: (String) -> Unit,
    onPlayOrToggle: () -> Unit,
    onStop: () -> Unit,
    onSeekMs: (Long) -> Unit,
) {
    val playback = RecordingHelpers.playbackPlan(recording)
    val canPreview = (playback.previewMix && activeTrackId == null) ||
        (playback.previewTracks && activeTrackId != null && tracks.any { it.trackId == activeTrackId })
    val durationMs = playerState.durationMs.takeIf { it > 0L } ?: hintDurationMs
    var dragging by remember { mutableStateOf(false) }
    var dragPosMs by remember { mutableFloatStateOf(0f) }
    val displayPosMs = if (dragging) dragPosMs.toLong() else playerState.positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))

    SectionCard(
        title = stringResource(R.string.danger_recordings_preview_title),
        subtitle = if (!recording.finalized) {
            stringResource(R.string.danger_recordings_preview_disabled_unfinished)
        } else if (recording.isLegacyChannels || (!playback.previewMix && !playback.previewTracks)) {
            stringResource(
                if (recording.isLegacyChannels) R.string.danger_recordings_preview_disabled_legacy
                else R.string.danger_recordings_mix_unavailable_zip_hint,
            )
        } else {
            stringResource(R.string.danger_recordings_preview_subtitle)
        },
    ) {
        if (!recording.finalized) {
            RecordingsBanner(
                message = stringResource(R.string.danger_recordings_preview_disabled_unfinished),
                isError = false,
            )
            return@SectionCard
        }

        // Source chips: Mix + single tracks
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = activeTrackId == null,
                enabled = playback.previewMix,
                onClick = { onSelectSource(null) },
                label = { Text(stringResource(R.string.danger_recordings_source_mix)) },
            )
            tracks.forEach { t ->
                FilterChip(
                    selected = activeTrackId == t.trackId,
                    onClick = { onSelectSource(t.trackId) },
                    label = {
                        Text(
                            "${t.nickname.ifBlank { t.trackId }} (${t.trackId})",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }

        // Mix include/exclude filter chips
        if (activeTrackId == null && recording.mixAvailable && !recording.isLegacyChannels && tracks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.danger_recordings_mix_filter_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tracks.forEach { t ->
                    val solo = t.trackId in soloTracks
                    val muted = t.trackId in mutedTracks
                    val chipText = buildString {
                        append(t.nickname.ifBlank { t.trackId })
                        if (solo) append(" [S]")
                        if (muted) append(" [M]")
                    }
                    InfoChip(
                        text = chipText,
                        color = when {
                            muted -> MaterialTheme.colorScheme.error
                            solo -> UiColors.Online
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        onClick = {
                            when {
                                !solo && !muted -> onToggleSolo(t.trackId)
                                solo -> {
                                    onToggleSolo(t.trackId)
                                    onToggleMute(t.trackId)
                                }
                                else -> onToggleMute(t.trackId)
                            }
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Seek slider + timestamps
        Slider(
            value = if (durationMs > 0L) displayPosMs.toFloat().coerceIn(0f, durationMs.toFloat()) else 0f,
            onValueChange = {
                dragging = true
                dragPosMs = it
            },
            onValueChangeFinished = {
                val target = dragPosMs.toLong()
                dragging = false
                onSeekMs(target)
            },
            valueRange = 0f..(durationMs.coerceAtLeast(1L).toFloat()),
            enabled = canPreview && durationMs > 0L && playerState.state != RecordingAudioPlayer.PlaybackState.LOADING,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                RecordingHelpers.formatMillis(displayPosMs),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (playerState.totalBytes > 0L) {
                val currentByte = RecordingHelpers.clampedMsToByteOffset(displayPosMs, playerState.totalBytes)
                Text(
                    "${Format.bytes(currentByte)} / ${Format.bytes(playerState.totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                RecordingHelpers.formatMillis(durationMs),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(8.dp))

        // Playback controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { onSeekMs((displayPosMs - 10_000L).coerceAtLeast(0L)) },
                enabled = canPreview && durationMs > 0L,
            ) {
                Icon(Icons.Outlined.Replay10, stringResource(R.string.danger_recordings_seek_back_10s))
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onPlayOrToggle,
                enabled = canPreview && playerState.state != RecordingAudioPlayer.PlaybackState.LOADING,
            ) {
                if (playerState.state == RecordingAudioPlayer.PlaybackState.LOADING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.common_loading))
                } else {
                    val isPlaying = playerState.state == RecordingAudioPlayer.PlaybackState.PLAYING
                    Icon(
                        if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (isPlaying) R.string.danger_recordings_pause
                            else R.string.danger_recordings_play,
                        ),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = onStop,
                enabled = playerState.state != RecordingAudioPlayer.PlaybackState.IDLE,
            ) {
                Icon(Icons.Outlined.Stop, stringResource(R.string.danger_recordings_stop))
            }
            IconButton(
                onClick = { onSeekMs((displayPosMs + 10_000L).coerceAtMost(durationMs)) },
                enabled = canPreview && durationMs > 0L,
            ) {
                Icon(Icons.Outlined.Forward10, stringResource(R.string.danger_recordings_seek_forward_10s))
            }
        }

        playerState.errorMessage?.let { err ->
            Spacer(Modifier.height(8.dp))
            RecordingsBanner(message = err, isError = true)
        }
    }
}

@Composable
private fun SpeakerTimelineCard(
    loading: Boolean,
    timeline: RecordingTimelineData?,
    lanes: List<RecordingHelpers.SpeakerLane>,
    error: DangerZoneError?,
    playheadMs: Long,
    selectedSegment: RecordingSegment?,
    onSelectSegment: (RecordingSegment) -> Unit,
    onSeekTimelineMs: (Long) -> Unit,
) {
    SectionCard(
        title = stringResource(R.string.danger_recordings_timeline_title),
        subtitle = timeline?.let {
            stringResource(
                R.string.danger_recordings_timeline_subtitle,
                it.segments.size,
                RecordingHelpers.formatMillis(it.durationMs),
            )
        },
    ) {
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.common_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@SectionCard
        }

        error?.let {
            RecordingsBanner(message = it.userMessage(), isError = true)
            return@SectionCard
        }

        val data = timeline ?: return@SectionCard
        if (RecordingHelpers.isSpeakersV2(data)) {
            InfoChip(
                text = stringResource(R.string.danger_recordings_speakers_v2),
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (data.unknownIds.isNotEmpty()) {
            RecordingsBanner(
                message = stringResource(R.string.danger_recordings_unknown_ids, data.unknownIds.joinToString(", ")),
                isError = false,
            )
            Spacer(Modifier.height(8.dp))
        }

        if (lanes.isEmpty() || data.durationMs <= 0L) {
            Text(
                stringResource(R.string.danger_recordings_timeline_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }

        // Horizontal timeline: fixed left speaker column + horizontally scrollable tracks canvas
        val durationMs = data.durationMs.coerceAtLeast(1L)
        val totalSeconds = (durationMs / 1000f).coerceAtLeast(1f)
        val timelineWidthDp = (totalSeconds * 3.5f).coerceIn(300f, 3200f).dp
        val laneHeightDp = 32.dp
        val rulerHeightDp = 24.dp
        val scrollState = rememberScrollState()
        val density = LocalDensity.current
        val trackBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        val playheadColor = MaterialTheme.colorScheme.error
        val selectedBorderColor = MaterialTheme.colorScheme.onSurface

        val tickStepMs = when {
            durationMs <= 60_000L -> 10_000L
            durationMs <= 300_000L -> 30_000L
            durationMs <= 900_000L -> 60_000L
            else -> 120_000L
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            // Left fixed speaker labels column
            Column(modifier = Modifier.width(86.dp)) {
                Box(
                    modifier = Modifier.height(rulerHeightDp).fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        stringResource(R.string.danger_recordings_timeline_speaker_col),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                lanes.forEach { lane ->
                    Box(
                        modifier = Modifier
                            .height(laneHeightDp)
                            .fillMaxWidth()
                            .padding(end = 6.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            lane.nickname,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Right horizontally scrollable timeline lanes
            Column(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
            ) {
                // Time ruler row
                Box(
                    modifier = Modifier
                        .width(timelineWidthDp)
                        .height(rulerHeightDp),
                ) {
                    var tick = 0L
                    while (tick <= durationMs) {
                        val frac = tick.toFloat() / durationMs.toFloat()
                        val offsetDp = timelineWidthDp * frac
                        Text(
                            RecordingHelpers.formatMillis(tick),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = offsetDp.coerceAtMost(timelineWidthDp - 42.dp)),
                        )
                        tick += tickStepMs
                    }
                }

                // Lanes canvas
                val canvasHeightDp = laneHeightDp * lanes.size
                Canvas(
                    modifier = Modifier
                        .width(timelineWidthDp)
                        .height(canvasHeightDp)
                        .clip(RoundedCornerShape(8.dp))
                        .pointerInput(lanes, durationMs) {
                            detectTapGestures { pos ->
                                val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                val lanePx = with(density) { laneHeightDp.toPx() }
                                val laneIdx = (pos.y / lanePx).toInt().coerceIn(0, lanes.lastIndex)
                                val tappedMs = ((pos.x / widthPx).coerceIn(0f, 1f) * durationMs).toLong()
                                val hit = lanes[laneIdx].segments.firstOrNull { seg ->
                                    tappedMs in seg.startMs..seg.endMs
                                }
                                if (hit != null) {
                                    onSelectSegment(hit)
                                } else {
                                    onSeekTimelineMs(tappedMs)
                                }
                            }
                        },
                ) {
                    val lanePx = laneHeightDp.toPx()
                    val padY = 5.dp.toPx()
                    val barHeight = (lanePx - padY * 2f).coerceAtLeast(6f)
                    val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                    // Lane backgrounds
                    lanes.forEachIndexed { idx, _ ->
                        val top = idx * lanePx
                        if (idx % 2 == 0) {
                            drawRect(
                                color = trackBg,
                                topLeft = Offset(0f, top),
                                size = Size(size.width, lanePx),
                            )
                        }
                        if (idx > 0) {
                            drawLine(
                                color = gridLineColor,
                                start = Offset(0f, top),
                                end = Offset(size.width, top),
                                strokeWidth = 1f,
                            )
                        }
                    }

                    // Vertical time grid lines
                    var tick = tickStepMs
                    while (tick < durationMs) {
                        val x = (tick.toFloat() / durationMs.toFloat()) * size.width
                        drawLine(
                            color = gridLineColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1f,
                        )
                        tick += tickStepMs
                    }

                    // Segment bars
                    lanes.forEachIndexed { idx, lane ->
                        val top = idx * lanePx + padY
                        lane.segments.forEach { seg ->
                            val x1 = (seg.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val x2 = (seg.endMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                            val w = (x2 - x1).coerceAtLeast(4.dp.toPx())
                            val color = channelColor(seg.channelCode)
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(x1, top),
                                size = Size(w, barHeight),
                                cornerRadius = corner,
                            )
                            if (seg == selectedSegment) {
                                drawRoundRect(
                                    color = selectedBorderColor,
                                    topLeft = Offset(x1, top),
                                    size = Size(w, barHeight),
                                    cornerRadius = corner,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }
                    }

                    // Playhead line
                    if (playheadMs >= 0L) {
                        val px = (playheadMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) * size.width
                        drawLine(
                            color = playheadColor,
                            start = Offset(px, 0f),
                            end = Offset(px, size.height),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }
                }
            }
        }

        // Selected segment inspector
        selectedSegment?.let { seg ->
            Spacer(Modifier.height(10.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            SegmentDetailBox(
                segment = seg,
                snapshot = seg.snapshotId?.let { data.snapshots[it] },
                onSeekTo = { onSeekTimelineMs(seg.startMs) },
            )
        }
    }
}

@Composable
private fun SegmentDetailBox(
    segment: RecordingSegment,
    snapshot: RecordingSpeakerSnapshot?,
    onSeekTo: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${segment.nickname.ifBlank { segment.trackId }} · ${RecordingHelpers.formatMillis(segment.startMs)} – ${RecordingHelpers.formatMillis(segment.endMs)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onSeekTo) {
                    Text(stringResource(R.string.danger_recordings_jump_here))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoChip(
                    text = channelLabel(segment.channelCode),
                    color = channelColor(segment.channelCode),
                )
                if (segment.parts.isNotEmpty()) {
                    InfoChip(
                        text = stringResource(R.string.danger_recordings_parts_count, segment.parts.size),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            snapshot?.let { snap ->
                val roleText = snap.role.ifBlank { snap.roleCode }
                val zoneText = snap.zone.ifBlank { snap.zoneCode }
                val roomText = snap.room.ifBlank { snap.roomCode }
                val summary = listOfNotNull(
                    roleText.takeIf { it.isNotBlank() },
                    zoneText.takeIf { it.isNotBlank() },
                    roomText.takeIf { it.isNotBlank() },
                    snap.health?.let { "HP ${it.toInt()}" },
                ).joinToString(" · ")
                if (summary.isNotBlank()) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (snap.items.isNotEmpty()) {
                    Text(
                        stringResource(
                            R.string.danger_recordings_snapshot_items,
                            snap.items.joinToString(", ") { it.item.ifBlank { it.itemCode } },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeakerLaneCard(
    lane: RecordingHelpers.SpeakerLane,
    trackInfo: RecordingTrackInfo?,
    snapshots: Map<String, RecordingSpeakerSnapshot>,
    finalized: Boolean,
    mixAvailable: Boolean,
    isSolo: Boolean,
    isMuted: Boolean,
    downloading: Boolean,
    onPlayTrack: () -> Unit,
    onToggleSolo: () -> Unit,
    onToggleMute: () -> Unit,
    onDownloadTrack: () -> Unit,
    onTapSegment: (RecordingSegment) -> Unit,
) {
    var expanded by remember(lane.trackId) { mutableStateOf(false) }

    AppSurface(
        modifier = Modifier.fillMaxWidth(),
        role = GlassRole.Row,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        lane.nickname,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            append(lane.trackId)
                            if (lane.userid.isNotBlank()) append(" · ${lane.userid}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                InfoChip(
                    text = stringResource(
                        R.string.danger_recordings_speaking_time,
                        RecordingHelpers.formatMillis(lane.speakingMs),
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
                InfoChip(
                    text = stringResource(R.string.danger_recordings_segments_count, lane.segments.size),
                    color = MaterialTheme.colorScheme.secondary,
                )
                trackInfo?.let {
                    InfoChip(
                        text = Format.bytes(it.sizeBytes),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = onPlayTrack,
                    enabled = finalized && trackInfo != null,
                ) {
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.danger_recordings_play_track))
                }
                if (mixAvailable) {
                    FilterChip(
                        selected = isSolo,
                        onClick = onToggleSolo,
                        label = { Text(stringResource(R.string.danger_recordings_solo)) },
                    )
                    FilterChip(
                        selected = isMuted,
                        onClick = onToggleMute,
                        label = { Text(stringResource(R.string.danger_recordings_mute)) },
                    )
                }
                OutlinedButton(
                    onClick = onDownloadTrack,
                    enabled = finalized && trackInfo != null && !downloading,
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.danger_recordings_download_track))
                }
            }

            if (expanded && lane.segments.isNotEmpty()) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    lane.segments.forEach { seg ->
                        val snap = seg.snapshotId?.let { snapshots[it] }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onTapSegment(seg) }
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(channelColor(seg.channelCode), CircleShape),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${RecordingHelpers.formatMillis(seg.startMs)} – ${RecordingHelpers.formatMillis(seg.endMs)} · ${channelLabel(seg.channelCode)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                                snap?.let {
                                    val info = listOfNotNull(
                                        it.role.ifBlank { it.roleCode }.takeIf { s -> s.isNotBlank() },
                                        it.room.ifBlank { it.roomCode }.takeIf { s -> s.isNotBlank() },
                                    ).joinToString(" · ")
                                    if (info.isNotBlank()) {
                                        Text(
                                            info,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordingDownloadsCard(
    recording: RecordingSummary,
    downloadProgress: DownloadProgressState?,
    downloadError: String?,
    onDownloadSaf: (String) -> Unit,
    onDownloadAppDir: (String) -> Unit,
    onCancelDownload: () -> Unit,
) {
    val playback = RecordingHelpers.playbackPlan(recording)
    val busy = downloadProgress != null
    SectionCard(
        title = stringResource(R.string.danger_recordings_downloads_title),
        subtitle = stringResource(R.string.danger_recordings_downloads_subtitle),
    ) {
        downloadProgress?.let { prog ->
            Text(
                stringResource(
                    R.string.danger_recordings_downloading_progress,
                    prog.label,
                    Format.bytes(prog.doneBytes),
                    if (prog.totalBytes > 0L) Format.bytes(prog.totalBytes) else "?",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            if (prog.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { (prog.doneBytes.toFloat() / prog.totalBytes.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onCancelDownload) {
                Text(stringResource(R.string.common_cancel))
            }
            Spacer(Modifier.height(10.dp))
        }

        downloadError?.let { err ->
            RecordingsBanner(message = err, isError = true)
            Spacer(Modifier.height(10.dp))
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DownloadActionRow(
                label = stringResource(R.string.danger_recordings_download_mix),
                enabled = playback.downloadMix && !busy,
                onSaf = { onDownloadSaf("mix") },
                onAppDir = { onDownloadAppDir("mix") },
            )
            DownloadActionRow(
                label = stringResource(R.string.danger_recordings_download_zip),
                enabled = playback.downloadZip && !busy,
                onSaf = { onDownloadSaf("zip") },
                onAppDir = { onDownloadAppDir("zip") },
            )
            DownloadActionRow(
                label = stringResource(R.string.danger_recordings_download_speakers),
                enabled = playback.downloadSpeakers && !busy,
                onSaf = { onDownloadSaf("speakers") },
                onAppDir = { onDownloadAppDir("speakers") },
            )
        }
    }
}

@Composable
private fun DownloadActionRow(
    label: String,
    enabled: Boolean,
    onSaf: () -> Unit,
    onAppDir: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onSaf,
            enabled = enabled,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            ButtonLabel(label)
        }
        OutlinedButton(
            onClick = onAppDir,
            enabled = enabled,
        ) {
            Icon(Icons.Outlined.Save, null, Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.danger_recordings_save_app_storage))
        }
    }
}

@Composable
private fun RecordingsBanner(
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

private fun channelColor(code: String): Color = when (code.lowercase()) {
    "proximity" -> Color(0xFF38BDF8)
    "radio" -> Color(0xFF34D399)
    "scpchat", "scp" -> Color(0xFFEF4444)
    "intercom" -> Color(0xFFF59E0B)
    "spectator" -> Color(0xFF9CA3AF)
    "mimicry" -> Color(0xFFA78BFA)
    else -> Color(0xFF60A5FA)
}

@Composable
private fun channelLabel(code: String): String = when (code.lowercase()) {
    "proximity" -> stringResource(R.string.voice_proximity)
    "radio" -> stringResource(R.string.voice_radio)
    "scpchat", "scp" -> stringResource(R.string.voice_scp_chat)
    "" -> stringResource(R.string.common_unknown)
    else -> code
}
