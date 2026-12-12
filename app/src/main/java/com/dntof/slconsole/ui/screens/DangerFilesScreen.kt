// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.R
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.data.model.DangerFileEntry
import com.dntof.slconsole.data.model.DangerFileListData
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.remote.DangerFilePaths
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.DangerFilesRepo
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.ConfirmDialog
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.GlassRole
import com.dntof.slconsole.ui.components.PromptDialog
import com.dntof.slconsole.ui.components.PromptField
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.keepAboveIme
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

private data class DangerEditingFile(
    val path: String,
    val content: String,
    val size: Long,
    val isNew: Boolean = false,
)

private class CreateGenericDocumentContract : ActivityResultContract<String, Uri?>() {
    override fun createIntent(context: Context, input: String): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, input)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DangerFilesScreen(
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
                Icons.Outlined.Folder,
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
    var statusTick by remember(server.id) { mutableIntStateOf(0) }

    var currentPath by remember(server.id) { mutableStateOf("C:\\") }
    var pathInput by remember(server.id) { mutableStateOf("C:\\") }
    var listing by remember(server.id) { mutableStateOf<DangerFileListData?>(null) }
    var listLoading by remember(server.id) { mutableStateOf(false) }
    var listError by remember(server.id) { mutableStateOf<String?>(null) }
    var listTick by remember(server.id) { mutableIntStateOf(0) }

    var editing by remember(server.id) { mutableStateOf<DangerEditingFile?>(null) }
    var readError by remember(server.id) { mutableStateOf<String?>(null) }
    var transferProgress by remember(server.id) { mutableStateOf<Pair<Long, Long>?>(null) }
    var transferLabel by remember(server.id) { mutableStateOf<String?>(null) }
    var transferJob by remember(server.id) { mutableStateOf<Job?>(null) }
    var saving by remember(server.id) { mutableStateOf(false) }
    var confirmSave by remember(server.id) { mutableStateOf(false) }

    var showMkdirDialog by remember(server.id) { mutableStateOf(false) }
    var showNewFileDialog by remember(server.id) { mutableStateOf(false) }
    var deleteTarget by remember(server.id) { mutableStateOf<DangerFileEntry?>(null) }
    var moveTarget by remember(server.id) { mutableStateOf<DangerFileEntry?>(null) }
    var pendingDownloadEntry by remember(server.id) { mutableStateOf<DangerFileEntry?>(null) }

    DisposableEffect(server.id) {
        onDispose { transferJob?.cancel() }
    }

    LaunchedEffect(server.id, rootKey, statusTick) {
        statusLoading = true
        when (val res = ControlRepository.dangerStatus(server, rootKey)) {
            is ControlRepository.ProbeResult.Success -> dangerStatus = res.data
            is ControlRepository.ProbeResult.Failure -> {
                dangerStatus = null
                listError = res.error.userMessage()
            }
        }
        statusLoading = false
    }

    val status = dangerStatus
    LaunchedEffect(server.id, rootKey, currentPath, listTick, status?.filesEnabled) {
        if (status == null || !status.enabled || !status.filesEnabled) return@LaunchedEffect
        listLoading = true
        listError = null
        when (val res = DangerFilesRepo.list(server, rootKey, currentPath)) {
            is DangerFilesRepo.Result.Ok -> {
                listing = res.data
                if (res.data.path.isNotBlank()) {
                    pathInput = res.data.path
                }
                listError = null
            }
            is DangerFilesRepo.Result.Failed -> {
                listError = res.error.userMessage()
            }
        }
        listLoading = false
    }

    val safDownloadLauncher = rememberLauncherForActivityResult(CreateGenericDocumentContract()) { uri ->
        val entry = pendingDownloadEntry
        pendingDownloadEntry = null
        if (uri == null || entry == null) return@rememberLauncherForActivityResult
        transferJob?.cancel()
        transferLabel = appString(R.string.danger_recordings_downloading_progress, entry.name, "0 B", Format.bytes(entry.size))
        transferProgress = 0L to entry.size
        transferJob = scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri)
                        ?: return@withContext DangerFilesRepo.Result.Failed(
                            DangerZoneError.Other(appString(R.string.danger_recordings_download_open_failed)),
                        )
                    out.use { stream ->
                        DangerFilesRepo.downloadToStream(
                            server = server,
                            rootKey = rootKey,
                            path = entry.path.ifBlank { DangerFilePaths.join(currentPath, entry.name) },
                            output = stream,
                            chunkCap = status?.limits?.chunkBytes ?: 0L,
                            onProgress = { done, total ->
                                transferProgress = done to total
                                transferLabel = appString(
                                    R.string.danger_recordings_downloading_progress,
                                    entry.name,
                                    Format.bytes(done),
                                    Format.bytes(total),
                                )
                            },
                        )
                    }
                }
                transferProgress = null
                transferLabel = null
                when (res) {
                    is DangerFilesRepo.Result.Ok -> snackbar.showSnackbar(
                        appString(R.string.danger_recordings_download_done, entry.name, Format.bytes(res.data)),
                    )
                    is DangerFilesRepo.Result.Failed -> snackbar.showSnackbar(res.error.userMessage(), withDismissAction = true)
                }
            } catch (_: CancellationException) {
                transferProgress = null
                transferLabel = null
            }
        }
    }

    if (statusLoading && dangerStatus == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (status != null && (!status.enabled || !status.filesEnabled)) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp).clarityMask()) {
            SectionCard(
                title = stringResource(R.string.danger_files_title),
                subtitle = "${server.displayName} · ${server.addressText}",
            ) {
                DangerFilesBanner(
                    message = stringResource(R.string.danger_files_disabled_hint),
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

    fun navigateTo(raw: String) {
        val clean = DangerFilePaths.normalizeRoot(raw)
        if (!DangerFilePaths.isAbsolute(clean)) {
            listError = appString(R.string.danger_files_absolute_path_required)
            return
        }
        currentPath = clean
        pathInput = clean
        listTick += 1
    }

    fun openForEdit(entry: DangerFileEntry) {
        val fullPath = entry.path.ifBlank { DangerFilePaths.join(currentPath, entry.name) }
        editing = DangerEditingFile(path = fullPath, content = "", size = entry.size)
        readError = null
        transferProgress = null
        transferLabel = null
        transferJob?.cancel()
        transferJob = scope.launch {
            val res = DangerFilesRepo.readText(
                server = server,
                rootKey = rootKey,
                path = fullPath,
                knownSize = entry.size,
                wholeFileCap = status?.limits?.wholeFileBytes ?: 0L,
                chunkCap = status?.limits?.chunkBytes ?: 0L,
                onProgress = { done, total ->
                    transferProgress = done to total
                    transferLabel = appString(R.string.files_reading, Format.bytes(done), Format.bytes(total))
                },
            )
            transferProgress = null
            transferLabel = null
            when (res) {
                is DangerFilesRepo.Result.Ok -> editing = DangerEditingFile(fullPath, res.data.text, res.data.size)
                is DangerFilesRepo.Result.Failed -> readError = res.error.userMessage()
            }
        }
    }

    fun saveEditing(file: DangerEditingFile) {
        saving = true
        transferJob?.cancel()
        transferJob = scope.launch {
            val res = DangerFilesRepo.writeText(
                server = server,
                rootKey = rootKey,
                path = file.path,
                content = file.content,
                overwrite = !file.isNew,
                wholeFileCap = status?.limits?.wholeFileBytes ?: 0L,
                chunkCap = status?.limits?.chunkBytes ?: 0L,
                bodyCap = status?.limits?.bodyBytes ?: 0L,
                onProgress = { done, total ->
                    transferProgress = done to total
                    transferLabel = appString(R.string.files_saving, Format.bytes(done), Format.bytes(total))
                },
            )
            saving = false
            transferProgress = null
            transferLabel = null
            when (res) {
                is DangerFilesRepo.Result.Ok -> {
                    snackbar.showSnackbar(appString(R.string.files_saved))
                    editing = null
                    listTick += 1
                }
                is DangerFilesRepo.Result.Failed -> snackbar.showSnackbar(res.error.userMessage(), withDismissAction = true)
            }
        }
    }

    val activeEdit = editing
    if (activeEdit != null) {
        Column(
            Modifier
                .fillMaxSize()
                .clarityMask()
                .belowTopBar()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                .bottomChromePadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    transferJob?.cancel()
                    editing = null
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back_list))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        activeEdit.path,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        Format.bytes(activeEdit.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            readError?.let {
                Spacer(Modifier.height(6.dp))
                DangerFilesBanner(message = it, isError = true)
            }
            transferLabel?.let { lbl ->
                Spacer(Modifier.height(4.dp))
                Text(lbl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                transferProgress?.let { (done, total) ->
                    if (total > 0L) {
                        LinearProgressIndicator(
                            progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                }
            }
            OutlinedTextField(
                value = activeEdit.content,
                onValueChange = { editing = activeEdit.copy(content = it) },
                modifier = Modifier.fillMaxWidth().weight(1f).keepAboveIme(),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        transferJob?.cancel()
                        saving = false
                        editing = null
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.common_cancel)) }
                Button(
                    onClick = { confirmSave = true },
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Save, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (saving) stringResource(R.string.files_saving_2) else stringResource(R.string.common_save))
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize().clarityMask(),
            contentPadding = PaddingValues(16.dp).withBottomChrome(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                SectionCard(
                    title = stringResource(R.string.danger_files_title),
                    subtitle = stringResource(R.string.danger_files_unjailed_warning),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = pathInput,
                            onValueChange = { pathInput = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.danger_files_path_label)) },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { navigateTo(pathInput) }),
                            modifier = Modifier.weight(1f).keepAboveIme(),
                        )
                        Button(onClick = { navigateTo(pathInput) }) {
                            Text(stringResource(R.string.danger_files_go))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        OutlinedButton(onClick = { navigateTo(DangerFilePaths.parentOf(currentPath)) }) {
                            Text(stringResource(R.string.files_up))
                        }
                        OutlinedButton(onClick = { navigateTo("C:\\") }) {
                            Text("C:\\")
                        }
                        OutlinedButton(onClick = { navigateTo("/") }) {
                            Text("/")
                        }
                        OutlinedButton(onClick = { showMkdirDialog = true }) {
                            Icon(Icons.Outlined.CreateNewFolder, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.danger_files_new_folder))
                        }
                        OutlinedButton(onClick = { showNewFileDialog = true }) {
                            Icon(Icons.Outlined.NoteAdd, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.danger_files_new_file))
                        }
                        TextButton(onClick = { listTick += 1 }, enabled = !listLoading) {
                            Text(stringResource(R.string.common_refresh))
                        }
                    }

                    transferLabel?.let { lbl ->
                        Spacer(Modifier.height(8.dp))
                        Text(lbl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        transferProgress?.let { (done, total) ->
                            if (total > 0L) {
                                LinearProgressIndicator(
                                    progress = { (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                )
                            }
                        }
                    }

                    listError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        DangerFilesBanner(message = err, isError = true)
                    }
                }
            }

            if (listLoading && listing == null) {
                item {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.common_loading), style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                val entries = listing?.entries.orEmpty().sortedWith(
                    compareByDescending<DangerFileEntry> { it.isDir }.thenBy { it.name.lowercase() },
                )
                if (entries.isEmpty() && !listLoading) {
                    item {
                        EmptyState(
                            Icons.Outlined.Folder,
                            stringResource(R.string.files_folder_empty),
                            currentPath,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                        )
                    }
                } else {
                    items(entries, key = { "${it.isDir}:${it.path.ifBlank { it.name }}" }) { entry ->
                        DangerFileRow(
                            entry = entry,
                            onClick = {
                                val target = entry.path.ifBlank { DangerFilePaths.join(currentPath, entry.name) }
                                if (entry.isDir) navigateTo(target) else openForEdit(entry)
                            },
                            onDownload = {
                                pendingDownloadEntry = entry
                                safDownloadLauncher.launch(entry.name)
                            },
                            onMove = { moveTarget = entry },
                            onDelete = { deleteTarget = entry },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (confirmSave && activeEdit != null) {
        ConfirmDialog(
            title = stringResource(R.string.files_confirm_save),
            text = stringResource(R.string.files_save_changes, activeEdit.path),
            confirmLabel = stringResource(R.string.common_save),
            danger = true,
            onConfirm = { saveEditing(activeEdit) },
            onDismiss = { confirmSave = false },
        )
    }

    if (showMkdirDialog) {
        PromptDialog(
            title = stringResource(R.string.danger_files_new_folder),
            subtitle = currentPath,
            fields = listOf(PromptField("name", stringResource(R.string.danger_files_name_label))),
            onConfirm = { values ->
                val name = values["name"].orEmpty().trim()
                if (name.isNotEmpty()) {
                    val target = if (DangerFilePaths.isAbsolute(name)) name else DangerFilePaths.join(currentPath, name)
                    scope.launch {
                        when (val res = DangerFilesRepo.mkdir(server, rootKey, target)) {
                            is DangerFilesRepo.Result.Ok -> {
                                snackbar.showSnackbar(appString(R.string.danger_files_folder_created))
                                listTick += 1
                            }
                            is DangerFilesRepo.Result.Failed -> snackbar.showSnackbar(res.error.userMessage(), withDismissAction = true)
                        }
                    }
                }
            },
            onDismiss = { showMkdirDialog = false },
        )
    }

    if (showNewFileDialog) {
        PromptDialog(
            title = stringResource(R.string.danger_files_new_file),
            subtitle = currentPath,
            fields = listOf(PromptField("name", stringResource(R.string.danger_files_name_label))),
            onConfirm = { values ->
                val name = values["name"].orEmpty().trim()
                if (name.isNotEmpty()) {
                    val target = if (DangerFilePaths.isAbsolute(name)) name else DangerFilePaths.join(currentPath, name)
                    editing = DangerEditingFile(path = target, content = "", size = 0L, isNew = true)
                    readError = null
                }
            },
            onDismiss = { showNewFileDialog = false },
        )
    }

    moveTarget?.let { entry ->
        val srcPath = entry.path.ifBlank { DangerFilePaths.join(currentPath, entry.name) }
        PromptDialog(
            title = stringResource(R.string.danger_files_move_title),
            subtitle = srcPath,
            fields = listOf(PromptField("to", stringResource(R.string.danger_files_destination_label), initial = srcPath)),
            onConfirm = { values ->
                val dest = values["to"].orEmpty().trim()
                if (dest.isNotEmpty() && dest != srcPath) {
                    scope.launch {
                        when (val res = DangerFilesRepo.move(server, rootKey, srcPath, dest, overwrite = false)) {
                            is DangerFilesRepo.Result.Ok -> {
                                snackbar.showSnackbar(appString(R.string.danger_files_moved))
                                listTick += 1
                            }
                            is DangerFilesRepo.Result.Failed -> snackbar.showSnackbar(res.error.userMessage(), withDismissAction = true)
                        }
                    }
                }
            },
            onDismiss = { moveTarget = null },
        )
    }

    deleteTarget?.let { entry ->
        val fullPath = entry.path.ifBlank { DangerFilePaths.join(currentPath, entry.name) }
        ConfirmDialog(
            title = stringResource(R.string.danger_files_delete_title),
            text = stringResource(
                if (entry.isDir) R.string.danger_files_delete_dir_confirm
                else R.string.danger_files_delete_file_confirm,
                fullPath,
            ),
            confirmLabel = stringResource(R.string.danger_zone_root_key_delete),
            danger = true,
            onConfirm = {
                scope.launch {
                    when (val res = DangerFilesRepo.delete(server, rootKey, fullPath, recursive = entry.isDir)) {
                        is DangerFilesRepo.Result.Ok -> {
                            snackbar.showSnackbar(appString(R.string.danger_files_deleted))
                            listTick += 1
                        }
                        is DangerFilesRepo.Result.Failed -> snackbar.showSnackbar(res.error.userMessage(), withDismissAction = true)
                    }
                }
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun DangerFileRow(
    entry: DangerFileEntry,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    AppSurface(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        role = GlassRole.Row,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(
                        if (entry.isDir) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (entry.isDir) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (entry.isDir) "${entry.name}/" else entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    if (!entry.isDir) append(Format.bytes(entry.size))
                    val time = Format.isoTime(entry.modifiedUtc)
                    if (time.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(time)
                    }
                }
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = null)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!entry.isDir) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.danger_recordings_download_track)) },
                            leadingIcon = { Icon(Icons.Outlined.Download, null) },
                            onClick = { menuOpen = false; onDownload() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.danger_files_move_action)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, null) },
                        onClick = { menuOpen = false; onMove() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.danger_zone_root_key_delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun DangerFilesBanner(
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
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.Warning, null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = textColor)
        }
    }
}
