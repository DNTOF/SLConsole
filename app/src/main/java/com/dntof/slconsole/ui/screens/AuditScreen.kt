// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.GlassRole
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.microsoft.clarity.modifiers.clarityMask
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.data.model.AuditEntry
import com.dntof.slconsole.data.model.AuditListData
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.KeyValueRow
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.util.Format
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import com.dntof.slconsole.ui.withBottomChrome
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.dntof.slconsole.R

@Composable
fun AuditScreen() {
    val server = rememberActiveServer()
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<AuditEntry>?>(null) }
    var auditScope by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load() {
        val target = server ?: return
        scope.launch {
            val outcome = ControlRepository.call(
                target,
                "/control/audit/list",
                buildJsonObject { put("limit", 200) },
            )
            when (outcome) {
                is ControlRepository.ControlOutcome.Success -> {
                    val parsed = outcome.data?.let {
                        runCatching { AppJson.json.decodeFromJsonElement(AuditListData.serializer(), it) }.getOrNull()
                    }
                    entries = parsed?.entries ?: emptyList()
                    auditScope = parsed?.scope
                    error = null
                }
                is ControlRepository.ControlOutcome.Failure -> error = outcome.message
            }
        }
    }

    LaunchedEffect(server?.id) {
        entries = null
        auditScope = null
        error = null
        load()
    }

    LazyColumn(
        Modifier.fillMaxSize().clarityMask(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.common_control_audit), style = MaterialTheme.typography.titleMedium)
                    Text(
                        entries?.let { pluralStringResource(R.plurals.audit_most_recent_operations_newest_first, it.size.toInt(), it.size) } ?: stringResource(R.string.common_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val scopeHintRes = when (auditScope?.lowercase()) {
                        "self" -> R.string.audit_scope_self
                        "all" -> R.string.audit_scope_all
                        else -> null
                    }
                    scopeHintRes?.let { resId ->
                        Text(
                            stringResource(resId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = { load() }) { Text(stringResource(R.string.common_refresh)) }
            }
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        val list = entries
        if (list == null) {
            item {
                Text(stringResource(R.string.common_loading), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else if (list.isEmpty()) {
            item {
                EmptyState(
                    Icons.AutoMirrored.Outlined.FactCheck,
                    stringResource(R.string.audit_no_audit_records_yet),
                    stringResource(R.string.audit_control_operations_are_recorded_here),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                )
            }
        } else {
                items(list.size) { index ->
                    val entry = list[index]
                    var expanded by remember(index, entry.time, entry.endpoint) { mutableStateOf(false) }
                    AppSurface(
                        Modifier.fillMaxWidth(),
                        onClick = { expanded = !expanded },
                        role = GlassRole.Row,
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (entry.success) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                    null,
                                    Modifier.size(18.dp),
                                    tint = if (entry.success) androidx.compose.ui.graphics.Color(0xFF4ADE80)
                                    else MaterialTheme.colorScheme.error,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    entry.endpoint ?: "-",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    entry.time?.take(19)?.replace("T", " ") ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            KeyValueRow(stringResource(R.string.audit_actor), entry.actor ?: "-", mono = true)
                            entry.ip?.takeIf { it.isNotBlank() }?.let { ip ->
                                KeyValueRow(stringResource(R.string.audit_ip), ip, mono = true)
                            }
                            entry.message?.takeIf { it.isNotBlank() }?.let {
                                KeyValueRow(stringResource(R.string.audit_result), it, mono = true)
                            }
                            if (expanded) {
                                entry.body?.takeIf { it.isNotBlank() }?.let {
                                    KeyValueRow(stringResource(R.string.audit_request_body), it, mono = true)
                                }
                            }
                        }
                    }
                }
        }
    }
}
