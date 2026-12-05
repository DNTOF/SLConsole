// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dntof.slconsole.R
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.model.WhoamiData
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.RootKeyValidator
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.security.AppLock
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.Routes
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.ButtonLabel
import com.dntof.slconsole.ui.components.ConfirmDialog
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.GlassRole
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.KeyValueRow
import com.dntof.slconsole.ui.components.SecretOutlinedField
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.keepAboveIme
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.ui.withBottomChrome
import com.dntof.slconsole.util.Format
import com.dntof.slconsole.util.appString
import com.microsoft.clarity.modifiers.clarityMask
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Per-entry biometric/device-credential gate for Danger Zone.
 * Always requires fresh authentication on every entry and never persists across process death.
 */
object DangerZoneAuth {
    private var pendingGrant: Boolean = false
    private var authorizedEntryId: String? = null

    fun unavailableMessage(availability: AppLock.Availability): String = when (availability) {
        AppLock.Availability.Ready -> ""
        AppLock.Availability.NoneEnrolled -> appString(R.string.danger_zone_biometric_unavailable_none_enrolled)
        AppLock.Availability.NoHardware -> appString(R.string.danger_zone_biometric_unavailable_no_hardware)
        AppLock.Availability.Unavailable -> appString(R.string.danger_zone_biometric_unavailable_generic)
    }

    fun requestEntry(
        context: Context,
        onGranted: () -> Unit,
        onBlocked: (String) -> Unit,
    ) {
        val availability = AppLock.availability(context)
        if (availability != AppLock.Availability.Ready) {
            onBlocked(unavailableMessage(availability))
            return
        }
        if (AppLock.authenticating) return
        AppLock.authenticate(
            context = context,
            title = appString(R.string.danger_zone_auth_title),
            subtitle = appString(R.string.danger_zone_auth_subtitle),
        ) { result ->
            when (result) {
                AppLock.Result.Success -> {
                    synchronized(this) { pendingGrant = true }
                    onGranted()
                }
                AppLock.Result.Cancelled -> onBlocked(appString(R.string.danger_zone_auth_cancelled))
                AppLock.Result.Unavailable -> onBlocked(unavailableMessage(AppLock.availability(context)))
                is AppLock.Result.Error -> onBlocked(appString(R.string.danger_zone_auth_failed, result.message))
            }
        }
    }

    @Synchronized
    fun claimForEntry(entryId: String): Boolean {
        if (authorizedEntryId == entryId) return true
        if (pendingGrant) {
            pendingGrant = false
            authorizedEntryId = entryId
            return true
        }
        return false
    }

    @Synchronized
    fun markAuthorized(entryId: String) {
        pendingGrant = false
        authorizedEntryId = entryId
    }

    @Synchronized
    fun isAuthorized(): Boolean = authorizedEntryId != null

    @Synchronized
    fun revoke(entryId: String) {
        if (authorizedEntryId == entryId) {
            authorizedEntryId = null
            ControlRepository.closeDangerClients()
        }
    }

    @Synchronized
    fun revokeAll() {
        if (authorizedEntryId != null) {
            authorizedEntryId = null
            ControlRepository.closeDangerClients()
        }
    }
}

private fun Context.isChangingConfigurations(): Boolean {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current.isChangingConfigurations
        current = (current as? ContextWrapper)?.baseContext
    }
    return false
}

@Composable
fun DangerZoneScreen(
    entryId: String,
    onExit: () -> Unit,
    onNavigateTool: (String) -> Unit = {},
    keepAuthOnDispose: () -> Boolean = { false },
) {
    val context = LocalContext.current
    var authorized by remember(entryId) { mutableStateOf(DangerZoneAuth.claimForEntry(entryId)) }

    DisposableEffect(entryId) {
        onDispose {
            if (!context.isChangingConfigurations() && !keepAuthOnDispose()) {
                DangerZoneAuth.revoke(entryId)
            }
        }
    }

    if (!authorized) {
        DangerZoneBiometricGate(
            onAuthenticated = {
                DangerZoneAuth.markAuthorized(entryId)
                authorized = true
            },
            onExit = onExit,
        )
        return
    }

    DangerZoneContent(onNavigateTool = onNavigateTool)
}

@Composable
private fun DangerZoneBiometricGate(
    onAuthenticated: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val availability = remember(context) { AppLock.availability(context) }

    fun prompt() {
        if (busy || AppLock.authenticating) return
        val currentAvailability = AppLock.availability(context)
        if (currentAvailability != AppLock.Availability.Ready) {
            message = DangerZoneAuth.unavailableMessage(currentAvailability)
            return
        }
        busy = true
        message = null
        AppLock.authenticate(
            context = context,
            title = appString(R.string.danger_zone_auth_title),
            subtitle = appString(R.string.danger_zone_auth_subtitle),
        ) { result ->
            busy = false
            when (result) {
                AppLock.Result.Success -> onAuthenticated()
                AppLock.Result.Cancelled -> message = appString(R.string.danger_zone_auth_cancelled)
                AppLock.Result.Unavailable -> message = DangerZoneAuth.unavailableMessage(AppLock.availability(context))
                is AppLock.Result.Error -> message = appString(R.string.danger_zone_auth_failed, result.message)
            }
        }
    }

    LaunchedEffect(Unit) {
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        prompt()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .belowTopBar()
            .bottomChromePadding()
            .padding(32.dp)
            .clarityMask(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.GppMaybe,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.danger_zone_gate_locked_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.danger_zone_gate_locked_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onExit) {
                Text(stringResource(R.string.app_root_back))
            }
            if (availability == AppLock.Availability.Ready) {
                Button(onClick = { prompt() }, enabled = !busy) {
                    Text(stringResource(R.string.danger_zone_gate_verify))
                }
            }
        }
        message?.let {
            Spacer(Modifier.height(14.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DangerZoneContent(
    onNavigateTool: (String) -> Unit,
) {
    val server = rememberActiveServer()
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()

    if (server == null) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp)) {
            DangerHeaderCard()
            EmptyState(
                Icons.Outlined.GppMaybe,
                stringResource(R.string.common_no_server_selected),
                stringResource(R.string.common_add_select_server_top_bar),
            )
        }
        return
    }

    val savedRootKeyState by remember(server.id) {
        ServiceLocator.serverStore.rootKeyFlow(server.id)
    }.collectAsState(initial = null)

    // Keep root key draft in memory only (not rememberSaveable) so secrets never enter saved state.
    var draftKey by remember(server.id) { mutableStateOf("") }
    var editingKey by remember(server.id) { mutableStateOf(false) }
    var savingKey by remember(server.id) { mutableStateOf(false) }
    var saveError by remember(server.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(server.id) { mutableStateOf(false) }

    var probing by remember(server.id) { mutableStateOf(false) }
    var probeBundle by remember(server.id) { mutableStateOf<ControlRepository.DangerProbeBundle?>(null) }
    var probeTrigger by remember(server.id) { mutableIntStateOf(0) }

    LaunchedEffect(
        server.id,
        server.host,
        server.port,
        server.controlTransport,
        server.certFingerprint,
        server.tlsSeen,
        savedRootKeyState,
        probeTrigger,
    ) {
        val key = savedRootKeyState ?: return@LaunchedEffect
        if (key.isBlank()) {
            probeBundle = null
            probing = false
            return@LaunchedEffect
        }
        probing = true
        try {
            probeBundle = ControlRepository.probeDangerZone(server, key)
        } finally {
            probing = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().clarityMask(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            DangerHeaderCard()
        }
        item {
            RootKeyCard(
                server = server,
                savedRootKey = savedRootKeyState,
                draftKey = draftKey,
                editing = editingKey,
                saving = savingKey,
                saveError = saveError,
                onDraftChange = {
                    draftKey = it
                    saveError = null
                },
                onStartReplace = {
                    draftKey = ""
                    saveError = null
                    editingKey = true
                },
                onCancelReplace = {
                    draftKey = ""
                    saveError = null
                    editingKey = false
                },
                onSave = {
                    val clean = RootKeyValidator.sanitize(draftKey)
                    if (!RootKeyValidator.isValid(clean)) {
                        saveError = appString(R.string.danger_zone_root_key_invalid_prefix)
                        return@RootKeyCard
                    }
                    savingKey = true
                    saveError = null
                    scope.launch {
                        try {
                            ServiceLocator.serverStore.setRootKey(server.id, clean)
                            ControlRepository.closeDangerClients(server.id)
                            draftKey = ""
                            editingKey = false
                            probeTrigger += 1
                            snackbar.showSnackbar(appString(R.string.danger_zone_root_key_saved))
                        } catch (e: Exception) {
                            saveError = appString(
                                R.string.danger_zone_root_key_save_failed,
                                e.message ?: e.javaClass.simpleName,
                            )
                        } finally {
                            savingKey = false
                        }
                    }
                },
                onRequestDelete = { confirmDelete = true },
            )
        }
        item {
            DangerStatusCard(
                hasRootKey = !savedRootKeyState.isNullOrBlank(),
                probing = probing,
                bundle = probeBundle,
                onRefresh = {
                    if (!savedRootKeyState.isNullOrBlank() && !probing) {
                        probeTrigger += 1
                    }
                },
            )
        }
        item {
            val statusData = (probeBundle?.dangerStatus as? ControlRepository.ProbeResult.Success<DangerStatusData>)?.data
            DangerToolsCard(
                hasRootKey = !savedRootKeyState.isNullOrBlank(),
                status = statusData,
                onNavigateTool = onNavigateTool,
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.danger_zone_root_key_delete_confirm_title),
            text = stringResource(R.string.danger_zone_root_key_delete_confirm_text, server.displayName),
            confirmLabel = stringResource(R.string.danger_zone_root_key_delete),
            danger = true,
            onConfirm = {
                scope.launch {
                    ServiceLocator.serverStore.deleteRootKey(server.id)
                    ControlRepository.closeDangerClients(server.id)
                    draftKey = ""
                    editingKey = false
                    saveError = null
                    probeBundle = null
                    snackbar.showSnackbar(appString(R.string.danger_zone_root_key_deleted))
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun DangerHeaderCard() {
    val errorColor = MaterialTheme.colorScheme.error
    val containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
    val onContainer = MaterialTheme.colorScheme.onErrorContainer

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, errorColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(errorColor.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.GppMaybe,
                        contentDescription = null,
                        tint = errorColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.common_danger_zone),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = onContainer,
                    )
                    Text(
                        stringResource(R.string.danger_zone_warning_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = onContainer.copy(alpha = 0.9f),
                    )
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.danger_zone_safety_notice),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun RootKeyCard(
    server: ServerConfig,
    savedRootKey: String?,
    draftKey: String,
    editing: Boolean,
    saving: Boolean,
    saveError: String?,
    onDraftChange: (String) -> Unit,
    onStartReplace: () -> Unit,
    onCancelReplace: () -> Unit,
    onSave: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val configured = !savedRootKey.isNullOrBlank()
    SectionCard(
        title = stringResource(R.string.danger_zone_root_key_title),
        subtitle = "${server.displayName} · ${server.addressText}",
        actions = {
            if (savedRootKey != null) {
                InfoChip(
                    text = stringResource(
                        if (configured) R.string.danger_zone_root_key_configured
                        else R.string.danger_zone_root_key_not_configured,
                    ),
                    color = if (configured) UiColors.Online else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(
            stringResource(R.string.danger_zone_root_key_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        when {
            savedRootKey == null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.common_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            configured && !editing -> {
                KeyValueRow(
                    stringResource(R.string.danger_zone_root_key_key_id),
                    RootKeyValidator.KEY_ID,
                    mono = true,
                )
                KeyValueRow(
                    stringResource(R.string.danger_zone_root_key_title),
                    stringResource(R.string.danger_zone_root_key_masked_value),
                    mono = true,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onStartReplace,
                        modifier = Modifier.weight(1f),
                    ) {
                        ButtonLabel(stringResource(R.string.danger_zone_root_key_replace))
                    }
                    OutlinedButton(
                        onClick = onRequestDelete,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.weight(1f),
                    ) {
                        ButtonLabel(stringResource(R.string.danger_zone_root_key_delete))
                    }
                }
            }
            else -> {
                val invalidPrefix = draftKey.isNotBlank() && !RootKeyValidator.isValid(draftKey)
                val canSave = RootKeyValidator.isValid(draftKey) && !saving
                SecretOutlinedField(
                    value = draftKey,
                    onValueChange = onDraftChange,
                    label = { Text(stringResource(R.string.danger_zone_root_key_label)) },
                    supportingText = {
                        Text(
                            text = stringResource(
                                if (invalidPrefix) R.string.danger_zone_root_key_invalid_prefix
                                else R.string.danger_zone_root_key_helper,
                            ),
                            color = if (invalidPrefix) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    modifier = Modifier.fillMaxWidth().keepAboveIme(),
                )
                saveError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onSave,
                        enabled = canSave,
                        modifier = Modifier.weight(1f),
                    ) {
                        ButtonLabel(stringResource(R.string.common_save))
                    }
                    if (configured) {
                        OutlinedButton(
                            onClick = onCancelReplace,
                            enabled = !saving,
                            modifier = Modifier.weight(1f),
                        ) {
                            ButtonLabel(stringResource(R.string.common_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DangerStatusCard(
    hasRootKey: Boolean,
    probing: Boolean,
    bundle: ControlRepository.DangerProbeBundle?,
    onRefresh: () -> Unit,
) {
    SectionCard(
        title = stringResource(R.string.danger_zone_status_title),
        actions = {
            TextButton(
                onClick = onRefresh,
                enabled = hasRootKey && !probing,
            ) {
                Text(stringResource(R.string.common_refresh))
            }
        },
    ) {
        if (!hasRootKey) {
            Text(
                stringResource(R.string.danger_zone_enter_root_key_to_probe),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }

        if (probing) {
            Row(
                modifier = Modifier.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.danger_zone_probing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (bundle == null) return@SectionCard

        val whoamiFailure = (bundle.whoami as? ControlRepository.ProbeResult.Failure)?.error
        val statusFailure = (bundle.dangerStatus as? ControlRepository.ProbeResult.Failure)?.error
        val tlsPinFailure = (whoamiFailure as? DangerZoneError.TlsPinFailed)
            ?: (statusFailure as? DangerZoneError.TlsPinFailed)

        if (tlsPinFailure != null) {
            DangerNoticeBox(
                title = stringResource(R.string.danger_zone_error_tls_pin_failed_title),
                message = tlsPinFailure.userMessage(),
                isError = true,
            )
        } else {
            val whoamiMsg = whoamiFailure?.userMessage()
            val statusMsg = statusFailure?.userMessage()
            if (whoamiMsg != null && whoamiMsg == statusMsg) {
                DangerNoticeBox(message = whoamiMsg, isError = true)
            } else {
                whoamiMsg?.let {
                    DangerNoticeBox(
                        title = stringResource(R.string.danger_zone_whoami_heading),
                        message = it,
                        isError = true,
                    )
                }
                statusMsg?.let {
                    if (whoamiMsg != null) Spacer(Modifier.height(8.dp))
                    DangerNoticeBox(
                        title = stringResource(R.string.danger_zone_status_heading),
                        message = it,
                        isError = true,
                    )
                }
            }
        }

        val whoamiData = (bundle.whoami as? ControlRepository.ProbeResult.Success<WhoamiData>)?.data
        val statusData = (bundle.dangerStatus as? ControlRepository.ProbeResult.Success<DangerStatusData>)?.data

        if (whoamiData != null) {
            if (whoamiFailure != null || statusFailure != null) Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.danger_zone_whoami_heading),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            KeyValueRow(
                stringResource(R.string.danger_zone_whoami_key_id),
                whoamiData.keyId.ifBlank { "-" },
                mono = true,
            )
            KeyValueRow(
                stringResource(R.string.danger_zone_whoami_role),
                whoamiData.role.ifBlank { "-" },
                mono = true,
            )
            if (whoamiData.role.isNotBlank() && whoamiData.role != RootKeyValidator.KEY_ID && statusData == null) {
                Spacer(Modifier.height(8.dp))
                DangerNoticeBox(
                    message = stringResource(R.string.danger_zone_error_root_required),
                    isError = false,
                )
            }
        }

        if (statusData != null) {
            if (whoamiData != null || whoamiFailure != null || statusFailure != null) {
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
            }
            Text(
                stringResource(R.string.danger_zone_status_heading),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            StatusBoolRow(stringResource(R.string.danger_zone_field_enabled), statusData.enabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_recordings_enabled), statusData.recordingsEnabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_plugins_enabled), statusData.pluginsEnabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_replays_enabled), statusData.replaysEnabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_replay_recording_enabled), statusData.replayRecordingEnabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_files_enabled), statusData.filesEnabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_terminal_enabled), statusData.terminalEnabled, enabledStyle = true)
            StatusBoolRow(stringResource(R.string.danger_zone_field_native_tls), statusData.nativeTls)
            StatusBoolRow(stringResource(R.string.danger_zone_field_root_key_exists), statusData.rootKeyExists)
            StatusBoolRow(stringResource(R.string.danger_zone_field_caller_is_root), statusData.callerIsRoot)

            val gateNotices = buildList {
                if (!statusData.enabled) add(stringResource(R.string.danger_zone_error_disabled))
                if (!statusData.nativeTls) add(stringResource(R.string.danger_zone_error_tls_required))
                if (!statusData.callerIsRoot) add(stringResource(R.string.danger_zone_error_root_required))
            }
            if (gateNotices.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    gateNotices.forEach { notice ->
                        DangerNoticeBox(message = notice, isError = false)
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 10.dp))
            Text(
                stringResource(R.string.danger_zone_limits_heading),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(4.dp))
            KeyValueRow(
                stringResource(R.string.danger_zone_limit_whole_file),
                formatLimitBytes(statusData.limits.wholeFileBytes),
                mono = true,
            )
            KeyValueRow(
                stringResource(R.string.danger_zone_limit_chunk),
                formatLimitBytes(statusData.limits.chunkBytes),
                mono = true,
            )
            KeyValueRow(
                stringResource(R.string.danger_zone_limit_body),
                formatLimitBytes(statusData.limits.bodyBytes),
                mono = true,
            )
            if (statusData.limits.recordingChunkBytes > 0L) {
                KeyValueRow(
                    stringResource(R.string.danger_zone_limit_recording_chunk),
                    formatLimitBytes(statusData.limits.recordingChunkBytes),
                    mono = true,
                )
            }
            if (statusData.limits.pluginMaxBytes > 0L) {
                KeyValueRow(
                    stringResource(R.string.danger_zone_limit_plugin_max),
                    formatLimitBytes(statusData.limits.pluginMaxBytes),
                    mono = true,
                )
            }
            if (statusData.limits.replayChunkBytes > 0L) {
                KeyValueRow(
                    stringResource(R.string.danger_zone_limit_replay_chunk),
                    formatLimitBytes(statusData.limits.replayChunkBytes),
                    mono = true,
                )
            }
            if (statusData.limits.replayMaxFrameBytes > 0L) {
                KeyValueRow(
                    stringResource(R.string.danger_zone_limit_replay_max_frame_bytes),
                    formatLimitBytes(statusData.limits.replayMaxFrameBytes),
                    mono = true,
                )
            }
            if (statusData.limits.replayMaxFrames > 0) {
                KeyValueRow(
                    stringResource(R.string.danger_zone_limit_replay_max_frames),
                    statusData.limits.replayMaxFrames.toString(),
                    mono = true,
                )
            }
        }
    }
}

@Composable
private fun StatusBoolRow(label: String, value: Boolean, enabledStyle: Boolean = false) {
    val valueText = if (enabledStyle) {
        stringResource(if (value) R.string.danger_zone_bool_enabled else R.string.danger_zone_bool_disabled)
    } else {
        stringResource(if (value) R.string.danger_zone_bool_yes else R.string.danger_zone_bool_no)
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            valueText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = if (value) UiColors.Online else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DangerNoticeBox(
    message: String,
    isError: Boolean,
    title: String? = null,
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
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (title != null) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                    )
                }
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor,
                )
            }
        }
    }
}

@Composable
private fun DangerToolsCard(
    hasRootKey: Boolean,
    status: DangerStatusData?,
    onNavigateTool: (String) -> Unit,
) {
    val gateOk = hasRootKey && status != null && status.enabled && status.nativeTls && status.callerIsRoot
    val recordingsReady = gateOk && status.recordingsEnabled
    val pluginsReady = gateOk && status.pluginsEnabled
    val replaysReady = gateOk && status.replaysEnabled
    fun toolHint(featureEnabled: Boolean, disabledText: String): String? = when {
        !hasRootKey -> appString(R.string.danger_zone_tool_needs_root_key)
        status == null -> appString(R.string.danger_zone_tool_waiting_status)
        !status.enabled -> appString(R.string.danger_zone_error_disabled)
        !status.nativeTls -> appString(R.string.danger_zone_error_tls_required)
        !status.callerIsRoot -> appString(R.string.danger_zone_error_root_required)
        !featureEnabled -> disabledText
        else -> null
    }
    val recordingsHint = toolHint(status?.recordingsEnabled == true, stringResource(R.string.danger_recordings_disabled_hint))
    val pluginsHint = toolHint(status?.pluginsEnabled == true, stringResource(R.string.danger_plugins_disabled_hint))
    val replaysHint = toolHint(status?.replaysEnabled == true, stringResource(R.string.danger_replays_disabled_hint))

    SectionCard(
        title = stringResource(R.string.danger_zone_tools_title),
        subtitle = stringResource(R.string.danger_zone_tools_subtitle_active),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DangerToolRow(
                icon = Icons.Outlined.GraphicEq,
                title = stringResource(R.string.danger_recordings_title),
                subtitle = stringResource(R.string.danger_recordings_tool_subtitle),
                enabled = recordingsReady,
                disabledHint = recordingsHint,
                onClick = { onNavigateTool(Routes.DANGER_RECORDINGS) },
            )
            DangerToolRow(
                icon = Icons.Outlined.Extension,
                title = stringResource(R.string.danger_plugins_title),
                subtitle = stringResource(R.string.danger_plugins_tool_subtitle),
                enabled = pluginsReady,
                disabledHint = pluginsHint,
                onClick = { onNavigateTool(Routes.DANGER_PLUGINS) },
            )
            DangerToolRow(
                icon = Icons.Outlined.Map,
                title = stringResource(R.string.danger_replays_title),
                subtitle = stringResource(R.string.danger_replays_tool_subtitle),
                enabled = replaysReady,
                disabledHint = replaysHint,
                onClick = { onNavigateTool(Routes.DANGER_REPLAYS) },
            )
            DisabledDangerToolRow(
                icon = Icons.Outlined.Folder,
                title = stringResource(R.string.danger_zone_tool_files_coming_soon),
                subtitle = stringResource(R.string.danger_zone_tool_files_subtitle),
            )
            DisabledDangerToolRow(
                icon = Icons.Outlined.Terminal,
                title = stringResource(R.string.danger_zone_tool_terminal_coming_soon),
                subtitle = stringResource(R.string.danger_zone_tool_terminal_subtitle),
            )
        }
    }
}

@Composable
private fun DangerToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    disabledHint: String?,
    onClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AppSurface(
            modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.58f),
            enabled = enabled,
            onClick = if (enabled) onClick else null,
            role = GlassRole.Row,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (enabled) {
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    InfoChip(
                        text = stringResource(R.string.danger_zone_bool_disabled),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (!enabled && !disabledHint.isNullOrBlank()) {
            Text(
                disabledHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun DisabledDangerToolRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    AppSurface(
        modifier = Modifier.fillMaxWidth().alpha(0.55f),
        enabled = false,
        role = GlassRole.Row,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            InfoChip(
                text = stringResource(R.string.danger_zone_coming_soon_badge),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatLimitBytes(bytes: Long): String =
    if (bytes > 0L) Format.bytes(bytes) else "-"
