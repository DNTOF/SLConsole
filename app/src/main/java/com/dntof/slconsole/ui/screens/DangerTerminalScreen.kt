// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dntof.slconsole.R
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.TerminalExecData
import com.dntof.slconsole.data.remote.DangerStreamException
import com.dntof.slconsole.data.remote.DangerTerminalWsClient
import com.dntof.slconsole.data.remote.TerminalProtocol
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.ui.belowTopBar
import com.dntof.slconsole.ui.bottomChromePadding
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.InfoChip
import com.dntof.slconsole.ui.components.SectionCard
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.keepAboveIme
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.util.Format
import com.microsoft.clarity.modifiers.clarityMask
import kotlinx.coroutines.launch

private enum class TerminalMode { INTERACTIVE_WS, SINGLE_EXEC }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DangerTerminalScreen(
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
                Icons.Outlined.Terminal,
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
    var statusTick by remember(server.id) { mutableIntStateOf(0) }

    LaunchedEffect(server.id, rootKey, statusTick) {
        statusLoading = true
        when (val res = ControlRepository.dangerStatus(server, rootKey)) {
            is ControlRepository.ProbeResult.Success -> dangerStatus = res.data
            is ControlRepository.ProbeResult.Failure -> dangerStatus = null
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
    if (status != null && (!status.enabled || !status.terminalEnabled)) {
        Column(Modifier.fillMaxSize().belowTopBar().bottomChromePadding().padding(16.dp).clarityMask()) {
            SectionCard(
                title = stringResource(R.string.danger_terminal_title),
                subtitle = "${server.displayName} · ${server.addressText}",
            ) {
                TerminalBanner(
                    message = stringResource(R.string.danger_terminal_disabled_hint),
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

    val scope = rememberCoroutineScope()
    var mode by remember(server.id) { mutableStateOf(TerminalMode.INTERACTIVE_WS) }

    val wsClient = remember(server.id, rootKey) { DangerTerminalWsClient(server, rootKey) }
    val wsState by wsClient.state.collectAsState()
    val wsHello by wsClient.hello.collectAsState()
    val wsStatus by wsClient.statusText.collectAsState()
    val wsChunks by wsClient.chunks.collectAsState()
    val wsError by wsClient.error.collectAsState()

    DisposableEffect(wsClient) {
        onDispose { wsClient.release() }
    }

    var lineInput by remember(server.id) { mutableStateOf("") }
    var execCommand by remember(server.id) { mutableStateOf("") }
    var execBusy by remember(server.id) { mutableStateOf(false) }
    var execError by remember(server.id) { mutableStateOf<String?>(null) }
    var execResult by remember(server.id) { mutableStateOf<TerminalExecData?>(null) }

    val listState = rememberLazyListState()
    LaunchedEffect(wsChunks.size) {
        if (wsChunks.isNotEmpty()) {
            listState.animateScrollToItem(wsChunks.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clarityMask()
            .belowTopBar()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .bottomChromePadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Mode & connection controls
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = mode == TerminalMode.INTERACTIVE_WS,
                    onClick = { mode = TerminalMode.INTERACTIVE_WS },
                    label = { Text(stringResource(R.string.danger_terminal_mode_ws)) },
                )
                FilterChip(
                    selected = mode == TerminalMode.SINGLE_EXEC,
                    onClick = { mode = TerminalMode.SINGLE_EXEC },
                    label = { Text(stringResource(R.string.danger_terminal_mode_exec)) },
                )
                Spacer(Modifier.weight(1f))
                val shellName = wsHello?.shell?.takeIf { it.isNotBlank() } ?: TerminalProtocol.DEFAULT_SHELL
                InfoChip(text = shellName, color = MaterialTheme.colorScheme.primary)
            }

            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.danger_terminal_no_pty_hint, TerminalProtocol.DEFAULT_SHELL),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (mode == TerminalMode.INTERACTIVE_WS) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val stateColor = when (wsState) {
                        DangerTerminalWsClient.State.CONNECTED -> UiColors.Online
                        DangerTerminalWsClient.State.CONNECTING -> UiColors.Pending
                        DangerTerminalWsClient.State.ERROR -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    InfoChip(text = wsStatus, color = stateColor)
                    wsHello?.let { h ->
                        InfoChip(
                            text = stringResource(
                                R.string.danger_terminal_limits_badge,
                                h.idleTimeoutSeconds,
                                Format.bytes(h.maxOutputBytes),
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        onClick = { wsClient.connect() },
                        enabled = wsState != DangerTerminalWsClient.State.CONNECTING,
                    ) {
                        Icon(Icons.Outlined.Refresh, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(
                                if (wsState == DangerTerminalWsClient.State.CONNECTED) R.string.danger_terminal_reconnect
                                else R.string.danger_terminal_connect,
                            ),
                        )
                    }
                    OutlinedButton(
                        onClick = { wsClient.sendEof() },
                        enabled = wsState == DangerTerminalWsClient.State.CONNECTED,
                    ) {
                        Text(stringResource(R.string.danger_terminal_send_eof))
                    }
                    OutlinedButton(
                        onClick = { wsClient.closeSession() },
                        enabled = wsState == DangerTerminalWsClient.State.CONNECTED || wsState == DangerTerminalWsClient.State.CONNECTING,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    ) {
                        Icon(Icons.Outlined.PowerSettingsNew, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.danger_terminal_close_session))
                    }
                    IconButton(onClick = { wsClient.clearOutput() }) {
                        Icon(Icons.Outlined.ClearAll, stringResource(R.string.danger_terminal_clear))
                    }
                }
                wsError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    TerminalBanner(message = err, isError = true)
                }
            }
        }

        if (mode == TerminalMode.INTERACTIVE_WS) {
            // Terminal output viewport
            val consoleBg = Color(0xFF0E1117)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(consoleBg)
                    .padding(10.dp),
            ) {
                if (wsChunks.isEmpty()) {
                    Text(
                        stringResource(R.string.danger_terminal_empty_output_hint),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF9CA3AF),
                    )
                } else {
                    SelectionContainer {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(wsChunks, key = { it.id }) { chunk ->
                                val textColor = when (chunk.kind) {
                                    DangerTerminalWsClient.LineKind.STDIN -> Color(0xFF60A5FA)
                                    DangerTerminalWsClient.LineKind.STDOUT -> Color(0xFFE5E7EB)
                                    DangerTerminalWsClient.LineKind.STDERR -> Color(0xFFF87171)
                                    DangerTerminalWsClient.LineKind.SYSTEM -> Color(0xFFFBBF24)
                                }
                                Text(
                                    text = chunk.text.trimEnd('\n'),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
            }

            // Command input bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = lineInput,
                    onValueChange = { lineInput = it },
                    singleLine = true,
                    enabled = wsState == DangerTerminalWsClient.State.CONNECTED,
                    label = { Text(stringResource(R.string.danger_terminal_input_label)) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (wsState == DangerTerminalWsClient.State.CONNECTED) {
                                wsClient.sendLine(lineInput)
                                lineInput = ""
                            }
                        },
                    ),
                    modifier = Modifier.weight(1f).keepAboveIme(),
                )
                Button(
                    onClick = {
                        wsClient.sendLine(lineInput)
                        lineInput = ""
                    },
                    enabled = wsState == DangerTerminalWsClient.State.CONNECTED,
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.danger_terminal_send))
                }
            }
        } else {
            // Single exec mode (POST /control/danger/terminal/exec)
            SectionCard(
                title = stringResource(R.string.danger_terminal_mode_exec),
                subtitle = stringResource(R.string.danger_terminal_exec_subtitle),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = execCommand,
                        onValueChange = { execCommand = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.danger_terminal_input_label)) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.weight(1f).keepAboveIme(),
                    )
                    Button(
                        onClick = {
                            if (execCommand.isBlank()) return@Button
                            execBusy = true
                            execError = null
                            scope.launch {
                                val res = DangerTerminalWsClient.execOnce(server, rootKey, execCommand.trim())
                                execBusy = false
                                res.onSuccess { execResult = it }
                                    .onFailure { err ->
                                        execError = (err as? DangerStreamException)?.error?.userMessage()
                                            ?: err.message
                                    }
                            }
                        },
                        enabled = !execBusy && execCommand.isNotBlank(),
                    ) {
                        if (execBusy) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Text(stringResource(R.string.danger_terminal_run))
                        }
                    }
                }
                execError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    TerminalBanner(message = err, isError = true)
                }
            }

            execResult?.let { res ->
                val consoleBg = Color(0xFF0E1117)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(consoleBg)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.danger_terminal_exec_meta,
                            res.exitCode?.toString() ?: "-",
                            res.durationMs,
                        ),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFBBF24),
                    )
                    SelectionContainer {
                        LazyColumn(Modifier.fillMaxSize()) {
                            if (res.stdout.isNotEmpty()) {
                                item {
                                    Text(
                                        res.stdout,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color(0xFFE5E7EB),
                                    )
                                }
                            }
                            if (res.stderr.isNotEmpty()) {
                                item {
                                    Text(
                                        res.stderr,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = Color(0xFFF87171),
                                    )
                                }
                            }
                        }
                    }
                }
            } ?: Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun TerminalBanner(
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
