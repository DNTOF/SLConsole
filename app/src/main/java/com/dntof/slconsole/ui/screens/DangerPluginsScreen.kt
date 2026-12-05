// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.R
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.PluginInspectData
import com.dntof.slconsole.data.model.PluginInstallData
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.FileChunks
import com.dntof.slconsole.data.remote.PluginHelpers
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.DangerPluginsRepo
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.components.ButtonLabel
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.ImeDialogFrame
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.KeyValueRow
import com.dntof.slconsole.ui.components.LabeledSwitch
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.keepAboveIme
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.ui.withBottomChrome
import com.dntof.slconsole.util.Format
import com.dntof.slconsole.util.appString
import com.microsoft.clarity.modifiers.clarityMask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PickedDll(
    val fileName: String,
    val bytes: ByteArray,
    val sha256: String,
    val uploadId: String,
)

private data class UploadProgressUi(
    val sentBytes: Long,
    val totalBytes: Long,
    val resumedFromBytes: Long,
)

private enum class RestartDialogMode {
    INSTALL_AND_RESTART,
    MANUAL_RESTART,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DangerPluginsScreen(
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
                Icons.Outlined.Extension,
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

    val context = LocalContext.current
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()

    var statusLoading by remember(server.id) { mutableStateOf(true) }
    var dangerStatus by remember(server.id) { mutableStateOf<DangerStatusData?>(null) }
    var statusError by remember(server.id) { mutableStateOf<DangerZoneError?>(null) }
    var statusTick by remember(server.id) { mutableIntStateOf(0) }

    LaunchedEffect(server.id, rootKey, statusTick) {
        statusLoading = true
        statusError = null
        when (val res = ControlRepository.dangerStatus(server, rootKey)) {
            is ControlRepository.ProbeResult.Success -> {
                dangerStatus = res.data
                statusError = null
            }
            is ControlRepository.ProbeResult.Failure -> {
                dangerStatus = null
                statusError = res.error
            }
        }
        statusLoading = false
    }

    if (statusLoading && dangerStatus == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val status = dangerStatus
    if (status != null && (!status.enabled || !status.pluginsEnabled)) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp).clarityMask()) {
            SectionCard(
                title = stringResource(R.string.danger_plugins_title),
                subtitle = "${server.displayName} · ${server.addressText}",
            ) {
                PluginNoticeBanner(
                    message = stringResource(R.string.danger_plugins_disabled_hint),
                    isError = false,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { statusTick += 1 }) {
                    Text(stringResource(R.string.common_refresh))
                }
            }
        }
        return
    }

    var readingFile by remember(server.id) { mutableStateOf(false) }
    var pickError by remember(server.id) { mutableStateOf<String?>(null) }
    var pickedDll by remember(server.id) { mutableStateOf<PickedDll?>(null) }

    var uploadJob by remember(server.id) { mutableStateOf<Job?>(null) }
    var uploadProgress by remember(server.id) { mutableStateOf<UploadProgressUi?>(null) }
    var uploadError by remember(server.id) { mutableStateOf<String?>(null) }
    var stagedUploadId by remember(server.id) { mutableStateOf<String?>(null) }
    var uploadNote by remember(server.id) { mutableStateOf<String?>(null) }

    var targetOverride by remember(server.id) { mutableStateOf<String?>(null) }
    var inspecting by remember(server.id) { mutableStateOf(false) }
    var inspectData by remember(server.id) { mutableStateOf<PluginInspectData?>(null) }
    var inspectError by remember(server.id) { mutableStateOf<String?>(null) }

    var overwriteChecked by remember(server.id) { mutableStateOf(false) }
    var installing by remember(server.id) { mutableStateOf(false) }
    var installError by remember(server.id) { mutableStateOf<String?>(null) }
    var installResult by remember(server.id) { mutableStateOf<PluginInstallData?>(null) }

    var restarting by remember(server.id) { mutableStateOf(false) }
    var restartError by remember(server.id) { mutableStateOf<String?>(null) }
    var restartDialogMode by remember(server.id) { mutableStateOf<RestartDialogMode?>(null) }

    DisposableEffect(server.id) {
        onDispose { uploadJob?.cancel() }
    }

    fun runInspect(uploadId: String, target: String?) {
        scope.launch {
            inspecting = true
            inspectError = null
            when (val res = DangerPluginsRepo.inspect(server, rootKey, uploadId, target)) {
                is DangerPluginsRepo.Result.Ok -> {
                    inspectData = res.data
                    inspectError = null
                    overwriteChecked = false
                }
                is DangerPluginsRepo.Result.Failed -> {
                    res.inspect?.let { inspectData = it }
                    inspectError = res.error.userMessage()
                }
            }
            inspecting = false
        }
    }

    fun startUpload(dll: PickedDll) {
        uploadJob?.cancel()
        uploadError = null
        uploadNote = null
        installError = null
        installResult = null
        inspectError = null
        uploadProgress = UploadProgressUi(0L, dll.bytes.size.toLong(), 0L)
        uploadJob = scope.launch {
            try {
                val res = DangerPluginsRepo.uploadResumable(
                    server = server,
                    rootKey = rootKey,
                    uploadId = dll.uploadId,
                    bytes = dll.bytes,
                    sha256 = dll.sha256,
                    serverPluginMaxBytes = status?.limits?.pluginMaxBytes ?: 0L,
                    serverChunkCapBytes = status?.limits?.chunkBytes ?: 0L,
                    serverBodyCapBytes = status?.limits?.bodyBytes ?: 0L,
                    onProgress = { sent, total, resumedFrom ->
                        uploadProgress = UploadProgressUi(sent, total, resumedFrom)
                    },
                )
                uploadProgress = null
                when (res) {
                    is DangerPluginsRepo.Result.Ok -> {
                        stagedUploadId = res.data.uploadId
                        uploadNote = when {
                            res.data.alreadyStaged -> appString(R.string.danger_plugins_already_staged)
                            res.data.resumedFromBytes > 0L -> appString(
                                R.string.danger_plugins_resumed_upload_complete,
                                Format.bytes(res.data.resumedFromBytes),
                            )
                            else -> appString(R.string.danger_plugins_upload_complete)
                        }
                        runInspect(res.data.uploadId, targetOverride)
                    }
                    is DangerPluginsRepo.Result.Failed -> {
                        uploadError = res.error.userMessage()
                    }
                }
            } catch (_: CancellationException) {
                uploadProgress = null
            }
        }
    }

    fun cancelAndAbortUpload(uploadId: String) {
        uploadJob?.cancel()
        uploadJob = null
        uploadProgress = null
        scope.launch {
            withContext(NonCancellable) {
                DangerPluginsRepo.uploadAbort(server, rootKey, uploadId)
            }
            if (stagedUploadId == uploadId) stagedUploadId = null
            inspectData = null
            inspectError = null
            uploadError = null
            uploadNote = null
            snackbar.showSnackbar(appString(R.string.danger_plugins_upload_aborted))
        }
    }

    fun executeInstall(restartAfter: Boolean, confirmToken: String?) {
        val uploadId = stagedUploadId ?: return
        val currentInspect = inspectData ?: return
        scope.launch {
            installing = true
            installError = null
            val res = DangerPluginsRepo.install(
                server = server,
                rootKey = rootKey,
                uploadId = uploadId,
                target = targetOverride ?: currentInspect.target,
                overwrite = overwriteChecked,
                expectedSha256 = currentInspect.sha256.takeIf { it.isNotBlank() },
                restart = restartAfter,
                confirm = confirmToken,
            )
            installing = false
            when (res) {
                is DangerPluginsRepo.Result.Ok -> {
                    installResult = res.data
                    stagedUploadId = null
                    inspectData = null
                    uploadNote = null
                    snackbar.showSnackbar(
                        appString(
                            if (res.data.restartScheduled) R.string.danger_plugins_installed_and_restarting
                            else R.string.danger_plugins_installed_success,
                            res.data.name.ifBlank { currentInspect.assemblyName },
                        ),
                        withDismissAction = true,
                    )
                }
                is DangerPluginsRepo.Result.Failed -> {
                    res.inspect?.let { inspectData = it }
                    installError = res.error.userMessage()
                }
            }
        }
    }

    fun executeManualRestart(confirmToken: String) {
        scope.launch {
            restarting = true
            restartError = null
            when (val res = DangerPluginsRepo.restart(server, rootKey, confirmToken)) {
                is DangerPluginsRepo.Result.Ok -> {
                    snackbar.showSnackbar(
                        appString(R.string.danger_plugins_restart_scheduled_snackbar, res.data.restartInSeconds),
                        withDismissAction = true,
                    )
                }
                is DangerPluginsRepo.Result.Failed -> {
                    restartError = res.error.userMessage()
                }
            }
            restarting = false
        }
    }

    val dllPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        readingFile = true
        pickError = null
        uploadError = null
        uploadNote = null
        inspectData = null
        inspectError = null
        installError = null
        installResult = null
        stagedUploadId = null
        targetOverride = null
        overwriteChecked = false
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { readPickedDll(context, uri, status?.limits?.pluginMaxBytes ?: 0L) }
            readingFile = false
            loaded.onSuccess { dll ->
                pickedDll = dll
            }.onFailure { err ->
                pickedDll = null
                pickError = err.message ?: appString(R.string.common_unknown_error)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().clarityMask(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Overview & policy card
        item {
            SectionCard(
                title = stringResource(R.string.danger_plugins_title),
                subtitle = "${server.displayName} · ${server.addressText}",
                actions = {
                    TextButton(onClick = { statusTick += 1 }, enabled = !statusLoading) {
                        Text(stringResource(R.string.common_refresh))
                    }
                },
            ) {
                statusError?.let {
                    PluginNoticeBanner(message = it.userMessage(), isError = true)
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    stringResource(R.string.danger_plugins_policy_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                status?.limits?.pluginMaxBytes?.takeIf { it > 0L }?.let { maxB ->
                    Spacer(Modifier.height(6.dp))
                    KeyValueRow(
                        stringResource(R.string.danger_zone_limit_plugin_max),
                        Format.bytes(maxB),
                        mono = true,
                    )
                }
            }
        }

        // Step 1: Pick .dll & Resumable Upload (3.3 / 3.4)
        item {
            SectionCard(
                title = stringResource(R.string.danger_plugins_step_upload_title),
                subtitle = stringResource(R.string.danger_plugins_step_upload_subtitle),
            ) {
                val busyUploading = uploadProgress != null
                Button(
                    onClick = { dllPicker.launch(arrayOf("*/*")) },
                    enabled = !readingFile && !busyUploading && !installing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (readingFile) R.string.common_loading
                            else R.string.danger_plugins_pick_dll,
                        ),
                    )
                }

                pickError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    PluginNoticeBanner(message = err, isError = true)
                }

                pickedDll?.let { dll ->
                    Spacer(Modifier.height(10.dp))
                    KeyValueRow(stringResource(R.string.danger_plugins_field_filename), dll.fileName, mono = true)
                    KeyValueRow(stringResource(R.string.danger_plugins_field_size), Format.bytes(dll.bytes.size.toLong()), mono = true)
                    KeyValueRow(stringResource(R.string.danger_plugins_field_sha256), dll.sha256.take(16) + "…", mono = true)
                    KeyValueRow(stringResource(R.string.danger_plugins_field_upload_id), dll.uploadId, mono = true)

                    if (PluginHelpers.isSelfOverwriteFileName(dll.fileName)) {
                        Spacer(Modifier.height(8.dp))
                        PluginNoticeBanner(
                            message = stringResource(R.string.danger_error_plugin_self_overwrite_forbidden),
                            isError = true,
                        )
                    }

                    uploadProgress?.let { prog ->
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(
                                R.string.danger_plugins_uploading_progress,
                                Format.bytes(prog.sentBytes),
                                Format.bytes(prog.totalBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (prog.resumedFromBytes > 0L) {
                            Text(
                                stringResource(R.string.danger_plugins_resumed_from_hint, Format.bytes(prog.resumedFromBytes)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = {
                                if (prog.totalBytes > 0L) (prog.sentBytes.toFloat() / prog.totalBytes.toFloat()).coerceIn(0f, 1f)
                                else 0f
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    uploadNote?.let { note ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = UiColors.Online,
                        )
                    }

                    uploadError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        PluginNoticeBanner(message = err, isError = true)
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { startUpload(dll) },
                            enabled = !busyUploading && !installing && !inspecting,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.CloudUpload, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            ButtonLabel(
                                stringResource(
                                    if (uploadError != null) R.string.danger_plugins_resume_upload
                                    else R.string.danger_plugins_upload_and_inspect,
                                ),
                            )
                        }
                        OutlinedButton(
                            onClick = { cancelAndAbortUpload(dll.uploadId) },
                            enabled = busyUploading || stagedUploadId == dll.uploadId || uploadError != null,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.danger_plugins_abort_upload))
                        }
                    }
                }
            }
        }

        // Step 2: Dry-run Inspect & Install (3.5 / 3.6)
        if (stagedUploadId != null || inspectData != null || inspecting || inspectError != null) {
            item {
                SectionCard(
                    title = stringResource(R.string.danger_plugins_step_inspect_title),
                    subtitle = stringResource(R.string.danger_plugins_step_inspect_subtitle),
                ) {
                    if (stagedUploadId != null) {
                        Text(
                            stringResource(R.string.danger_plugins_target_override_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = targetOverride == null,
                                onClick = {
                                    targetOverride = null
                                    stagedUploadId?.let { runInspect(it, null) }
                                },
                                label = { Text(stringResource(R.string.danger_plugins_target_auto)) },
                            )
                            FilterChip(
                                selected = targetOverride == "labapi",
                                onClick = {
                                    targetOverride = "labapi"
                                    stagedUploadId?.let { runInspect(it, "labapi") }
                                },
                                label = { Text("LabAPI") },
                            )
                            FilterChip(
                                selected = targetOverride == "exiled",
                                onClick = {
                                    targetOverride = "exiled"
                                    stagedUploadId?.let { runInspect(it, "exiled") }
                                },
                                label = { Text("EXILED") },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    if (inspecting) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.danger_plugins_inspecting),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    inspectError?.let { err ->
                        PluginNoticeBanner(message = err, isError = true)
                        Spacer(Modifier.height(8.dp))
                    }

                    inspectData?.let { info ->
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            InfoChip(
                                text = stringResource(
                                    if (info.installable && !info.selfOverwrite) R.string.danger_plugins_badge_installable
                                    else R.string.danger_plugins_badge_blocked,
                                ),
                                color = if (info.installable && !info.selfOverwrite) UiColors.Online else MaterialTheme.colorScheme.error,
                            )
                            InfoChip(
                                text = frameworkLabel(info.framework),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            InfoChip(
                                text = stringResource(
                                    if (info.restartNeeded) R.string.danger_plugins_restart_needed_yes
                                    else R.string.danger_plugins_restart_needed_no,
                                ),
                                color = UiColors.Pending,
                            )
                            InfoChip(
                                text = strongNameLabel(info.strongName),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        KeyValueRow(stringResource(R.string.danger_plugins_field_assembly_name), info.assemblyName.ifBlank { "-" }, mono = true)
                        KeyValueRow(stringResource(R.string.danger_plugins_field_version), info.version.ifBlank { "-" }, mono = true)
                        KeyValueRow(stringResource(R.string.danger_plugins_field_filename), info.fileName ?: "-", mono = true)
                        KeyValueRow(stringResource(R.string.danger_plugins_field_framework), frameworkLabel(info.framework))
                        KeyValueRow(stringResource(R.string.danger_plugins_field_target), info.target ?: "-", mono = true)
                        KeyValueRow(
                            stringResource(R.string.danger_plugins_field_overwrite),
                            stringResource(
                                if (info.overwriteRequired || info.exists) R.string.danger_plugins_overwrite_yes
                                else R.string.danger_plugins_overwrite_no,
                            ),
                        )
                        KeyValueRow(
                            stringResource(R.string.danger_plugins_field_restart_needed),
                            stringResource(if (info.restartNeeded) R.string.danger_zone_bool_yes else R.string.danger_zone_bool_no),
                        )
                        KeyValueRow(
                            stringResource(R.string.danger_plugins_field_exiled_installed),
                            stringResource(if (info.exiledInstalled) R.string.danger_zone_bool_yes else R.string.danger_zone_bool_no),
                        )
                        info.targetPath?.let { tp ->
                            KeyValueRow(stringResource(R.string.danger_plugins_field_target_path), tp, mono = true)
                        }
                        info.existingSha256?.takeIf { it.isNotBlank() }?.let { ex ->
                            KeyValueRow(stringResource(R.string.danger_plugins_field_existing_sha256), ex.take(16) + "…", mono = true)
                        }

                        if (info.selfOverwrite) {
                            Spacer(Modifier.height(8.dp))
                            PluginNoticeBanner(
                                message = stringResource(R.string.danger_error_plugin_self_overwrite_forbidden),
                                isError = true,
                            )
                        }

                        if (info.blockers.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                info.blockers.forEach { blocker ->
                                    PluginNoticeBanner(
                                        message = DangerZoneError.blockerMessage(blocker),
                                        isError = true,
                                    )
                                }
                            }
                        }

                        if (info.overwriteRequired && !info.selfOverwrite) {
                            Spacer(Modifier.height(8.dp))
                            LabeledSwitch(
                                title = stringResource(R.string.danger_plugins_allow_overwrite_title),
                                subtitle = stringResource(R.string.danger_plugins_allow_overwrite_subtitle),
                                checked = overwriteChecked,
                                onCheckedChange = { overwriteChecked = it },
                            )
                        }

                        installError?.let { err ->
                            Spacer(Modifier.height(8.dp))
                            PluginNoticeBanner(message = err, isError = true)
                        }

                        val canInstall = stagedUploadId != null &&
                            info.installable &&
                            !info.selfOverwrite &&
                            info.blockers.isEmpty() &&
                            (!info.overwriteRequired || overwriteChecked) &&
                            !installing &&
                            !inspecting

                        Spacer(Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { executeInstall(restartAfter = false, confirmToken = null) },
                                enabled = canInstall,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    stringResource(
                                        if (installing) R.string.danger_plugins_installing
                                        else R.string.danger_plugins_install_only,
                                    ),
                                )
                            }
                            OutlinedButton(
                                onClick = { restartDialogMode = RestartDialogMode.INSTALL_AND_RESTART },
                                enabled = canInstall,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.danger_plugins_install_and_restart))
                            }
                        }
                    }
                }
            }
        }

        // Installed summary card
        installResult?.let { done ->
            item {
                SectionCard(
                    title = stringResource(R.string.danger_plugins_install_result_title),
                    actions = {
                        InfoChip(
                            text = stringResource(R.string.danger_plugins_installed_badge),
                            color = UiColors.Online,
                        )
                    },
                ) {
                    KeyValueRow(stringResource(R.string.danger_plugins_field_assembly_name), done.name, mono = true)
                    KeyValueRow(stringResource(R.string.danger_plugins_field_version), done.version, mono = true)
                    KeyValueRow(stringResource(R.string.danger_plugins_field_framework), frameworkLabel(done.framework))
                    KeyValueRow(stringResource(R.string.danger_plugins_field_target_path), done.targetPath, mono = true)
                    KeyValueRow(
                        stringResource(R.string.danger_plugins_field_replaced),
                        stringResource(if (done.replaced) R.string.danger_zone_bool_yes else R.string.danger_zone_bool_no),
                    )
                    done.note?.takeIf { it.isNotBlank() }?.let { note ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Manual Server Restart card (section 3.7)
        item {
            SectionCard(
                title = stringResource(R.string.danger_plugins_restart_card_title),
                subtitle = stringResource(R.string.danger_plugins_restart_card_subtitle),
            ) {
                restartError?.let { err ->
                    PluginNoticeBanner(message = err, isError = true)
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedButton(
                    onClick = { restartDialogMode = RestartDialogMode.MANUAL_RESTART },
                    enabled = !restarting && !installing,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (restarting) R.string.danger_plugins_restarting
                            else R.string.danger_plugins_restart_server_button,
                        ),
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    restartDialogMode?.let { mode ->
        RestartConfirmDialog(
            title = stringResource(
                if (mode == RestartDialogMode.INSTALL_AND_RESTART) R.string.danger_plugins_confirm_install_restart_title
                else R.string.danger_plugins_confirm_restart_title,
            ),
            subtitle = stringResource(
                if (mode == RestartDialogMode.INSTALL_AND_RESTART) R.string.danger_plugins_confirm_install_restart_text
                else R.string.danger_plugins_confirm_restart_text,
            ),
            onConfirm = { confirmToken ->
                restartDialogMode = null
                when (mode) {
                    RestartDialogMode.INSTALL_AND_RESTART -> executeInstall(restartAfter = true, confirmToken = confirmToken)
                    RestartDialogMode.MANUAL_RESTART -> executeManualRestart(confirmToken)
                }
            },
            onDismiss = { restartDialogMode = null },
        )
    }
}

@Composable
private fun RestartConfirmDialog(
    title: String,
    subtitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val valid = PluginHelpers.isValidRestartConfirmation(input)

    ImeDialogFrame(onDismiss = onDismiss) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            singleLine = true,
            label = { Text(stringResource(R.string.danger_plugins_confirm_restart_field_label)) },
            supportingText = {
                Text(stringResource(R.string.danger_plugins_confirm_restart_field_helper))
            },
            modifier = Modifier.fillMaxWidth().keepAboveIme(),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
            TextButton(
                onClick = { onConfirm(input) },
                enabled = valid,
            ) {
                Text(
                    stringResource(R.string.danger_plugins_confirm_restart_action),
                    color = if (valid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PluginNoticeBanner(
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

@Composable
private fun frameworkLabel(code: String): String = when (code.lowercase()) {
    "labapi" -> "LabAPI"
    "exiled" -> "EXILED"
    "unknown", "" -> stringResource(R.string.danger_plugins_framework_unknown)
    else -> code
}

@Composable
private fun strongNameLabel(code: String): String = when (code.lowercase()) {
    "verified" -> stringResource(R.string.danger_plugins_strong_name_verified)
    "invalid" -> stringResource(R.string.danger_plugins_strong_name_invalid)
    "unavailable" -> stringResource(R.string.danger_plugins_strong_name_unavailable)
    else -> stringResource(R.string.danger_plugins_strong_name_unsigned)
}

private fun readPickedDll(context: Context, uri: Uri, maxBytes: Long): Result<PickedDll> = runCatching {
    val name = queryDisplayName(context, uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "plugin.dll"
    if (!PluginHelpers.isDllFileName(name)) {
        error(appString(R.string.danger_plugins_must_be_dll))
    }
    val hardLimit = if (maxBytes > 0L) maxBytes else 64L * 1024L * 1024L
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > hardLimit) {
                error(appString(R.string.danger_error_plugin_too_large_limit, Format.bytes(hardLimit)))
            }
            out.write(buf, 0, n)
        }
        out.toByteArray()
    } ?: error(appString(R.string.danger_plugins_read_file_failed))

    if (bytes.isEmpty()) {
        error(appString(R.string.danger_plugins_empty_file))
    }
    val sha = FileChunks.sha256Hex(bytes)
    PickedDll(
        fileName = name,
        bytes = bytes,
        sha256 = sha,
        uploadId = PluginHelpers.deterministicUploadId(sha),
    )
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
        } else {
            null
        }
    }
}.getOrNull()
