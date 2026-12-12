// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.data.model.LogStatusData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Per-server log-size / audit-write warning state, updated from both
 * POST /control/logs/status and WS logs.size_warning pushes.
 */
object LogWarningStore {
    private val _warnings = MutableStateFlow<Map<String, LogStatusData>>(emptyMap())
    val warnings: StateFlow<Map<String, LogStatusData>> = _warnings.asStateFlow()

    fun update(serverId: String, status: LogStatusData) {
        if (serverId.isBlank()) return
        _warnings.update { map ->
            if (status.warning) map + (serverId to status) else map - serverId
        }
    }

    fun clear(serverId: String) {
        if (serverId.isBlank()) return
        _warnings.update { it - serverId }
    }

    fun clearExcept(serverId: String?) {
        _warnings.update { map ->
            if (serverId.isNullOrBlank()) {
                emptyMap()
            } else {
                map[serverId]?.let { mapOf(serverId to it) } ?: emptyMap()
            }
        }
    }

    fun retainOnly(keepIds: Set<String>) {
        _warnings.update { map -> map.filterKeys { it in keepIds } }
    }

    fun reset() {
        _warnings.value = emptyMap()
    }
}
