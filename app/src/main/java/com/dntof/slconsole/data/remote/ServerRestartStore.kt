// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.data.model.ServerRestartScheduledData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Per-server `server.restart_scheduled` event state (sections 1.5 & 3.7),
 * populated from `/ws/control` broadcasts and explicit HTTP restart responses.
 */
object ServerRestartStore {
    data class RestartNotice(
        val id: Long,
        val serverId: String,
        val data: ServerRestartScheduledData,
        val receivedAtMs: Long,
    )

    private val seq = AtomicLong(0L)
    private val _notices = MutableStateFlow<Map<String, RestartNotice>>(emptyMap())
    val notices: StateFlow<Map<String, RestartNotice>> = _notices.asStateFlow()

    fun publish(
        serverId: String,
        data: ServerRestartScheduledData,
        nowMs: Long = System.currentTimeMillis(),
    ): RestartNotice? {
        if (serverId.isBlank()) return null
        val notice = RestartNotice(
            id = seq.incrementAndGet(),
            serverId = serverId,
            data = data,
            receivedAtMs = nowMs,
        )
        _notices.update { it + (serverId to notice) }
        return notice
    }

    fun dismiss(serverId: String) {
        if (serverId.isBlank()) return
        _notices.update { it - serverId }
    }

    fun retainOnly(keepIds: Set<String>) {
        _notices.update { map -> map.filterKeys { it in keepIds } }
    }

    fun reset() {
        _notices.value = emptyMap()
    }
}
