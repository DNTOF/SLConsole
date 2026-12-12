// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dntof.slconsole.R
import com.dntof.slconsole.ui.LocalSnackbarHost
import com.dntof.slconsole.ui.components.EmptyState
import com.dntof.slconsole.ui.components.FeatureTile
import com.dntof.slconsole.ui.overview.OverviewActions
import com.dntof.slconsole.ui.rememberActiveServer
import com.dntof.slconsole.ui.withBottomChrome
import kotlinx.coroutines.launch

/**
 * Server controls that are not the raw console: round, warhead, broadcast,
 * facility, plugins, and danger-zone tools. Console stays a separate tab.
 */
@Composable
fun AllControlsScreen(
    onNavigate: (String) -> Unit,
    onOpenConsole: () -> Unit,
) {
    val server = rememberActiveServer()
    val context = LocalContext.current
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    var dangerNotice by remember { mutableStateOf<String?>(null) }
    val links = OverviewActions.controlHubLinks()

    if (server == null) {
        EmptyState(
            Icons.Outlined.SettingsRemote,
            stringResource(R.string.common_no_server_selected),
            stringResource(R.string.common_add_select_server_top_bar),
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp).withBottomChrome(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.all_controls_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(R.string.all_controls_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!server.hasControl) {
                Text(
                    stringResource(R.string.overview_needs_api_key),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            dangerNotice?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        item {
            Text(
                stringResource(R.string.all_controls_group_open),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        links.forEach { link ->
            item {
            FeatureTile(
                icon = Icons.Outlined.SettingsRemote,
                title = stringResource(link.title),
                subtitle = stringResource(link.subtitle),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    when {
                        link.opensConsoleTab -> onOpenConsole()
                        link.needsDangerAuth -> DangerZoneAuth.requestEntry(
                            context = context,
                            onGranted = { onNavigate(link.route) },
                            onBlocked = { message ->
                                dangerNotice = message
                                scope.launch { snackbar.showSnackbar(message) }
                            },
                        )
                        else -> onNavigate(link.route)
                    }
                },
            )
            }
        }
        item {
            Text(
                stringResource(R.string.all_controls_group_operate),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        item { RemoteControlColumn() }
    }
}
