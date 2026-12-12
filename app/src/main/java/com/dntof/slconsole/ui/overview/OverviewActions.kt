// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.overview

import androidx.annotation.StringRes
import com.dntof.slconsole.R
import com.dntof.slconsole.ui.Routes
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Overview quick actions and the All Controls hub.
 *
 * The overview card used to expose only broadcast and round-restart, and its
 * "All controls" button opened the Console tab. Every other server control
 * already implemented elsewhere (round start/end, warhead, CASSIE, admin chat,
 * facility, plugins, danger zone) is listed here with the 2.6.4 endpoint it calls.
 * A missing API key disables command actions; a key that lacks a permission still
 * gets the server's own 403 back from the call.
 */
enum class OverviewActionId {
    BROADCAST,
    STAFF_CHAT,
    CASSIE,
    ROUND_START,
    ROUND_END,
    ROUND_RESTART,
    WARHEAD_START,
    WARHEAD_STOP,
    WARHEAD_DETONATE,
    FACILITY,
    PLUGINS,
    DANGER_ZONE,
}

enum class OverviewAvailability {
    /** The button may be pressed. The server still enforces the key's ACL. */
    Ready,

    /** No API key is saved, so a control call cannot be authenticated. */
    NeedsApiKey,
}

sealed interface OverviewTarget {
    data class Control(val path: String, val verb: String? = null) : OverviewTarget
    data class Navigate(val route: String) : OverviewTarget
    data object DangerZone : OverviewTarget
}

data class OverviewAction(
    val id: OverviewActionId,
    @StringRes val label: Int,
    val availability: OverviewAvailability,
    val target: OverviewTarget,
    val confirms: Boolean,
    val danger: Boolean,
) {
    val canInvoke: Boolean get() = availability == OverviewAvailability.Ready
}

data class ControlHubLink(
    val id: String,
    @StringRes val title: Int,
    @StringRes val subtitle: Int,
    val route: String,
    val opensConsoleTab: Boolean = false,
    val needsDangerAuth: Boolean = false,
)

object OverviewActions {
    fun catalog(hasApiKey: Boolean): List<OverviewAction> {
        val gate = if (hasApiKey) OverviewAvailability.Ready else OverviewAvailability.NeedsApiKey
        return listOf(
            action(OverviewActionId.BROADCAST, R.string.common_broadcast, gate, OverviewTarget.Control("/control/broadcast")),
            action(OverviewActionId.STAFF_CHAT, R.string.remote_admin_chat, gate, OverviewTarget.Control("/control/staffchat")),
            action(OverviewActionId.CASSIE, R.string.remote_cassie_announcement, gate, OverviewTarget.Control("/control/cassie")),
            action(OverviewActionId.ROUND_START, R.string.remote_start_round, gate, OverviewTarget.Control("/control/round", "start"), confirms = true),
            action(OverviewActionId.ROUND_END, R.string.remote_end_round, gate, OverviewTarget.Control("/control/round", "end"), confirms = true, danger = true),
            action(OverviewActionId.ROUND_RESTART, R.string.common_restart_round, gate, OverviewTarget.Control("/control/round", "restart"), confirms = true, danger = true),
            action(OverviewActionId.WARHEAD_START, R.string.remote_start_warhead, gate, OverviewTarget.Control("/control/round/warhead", "start"), confirms = true),
            action(OverviewActionId.WARHEAD_STOP, R.string.overview_stop_warhead, gate, OverviewTarget.Control("/control/round/warhead", "stop"), confirms = true),
            action(OverviewActionId.WARHEAD_DETONATE, R.string.remote_detonate, gate, OverviewTarget.Control("/control/round/warhead", "detonate"), confirms = true, danger = true),
            action(OverviewActionId.FACILITY, R.string.map_facility_control, gate, OverviewTarget.Navigate(Routes.MAPS)),
            action(OverviewActionId.PLUGINS, R.string.common_plugins, gate, OverviewTarget.Navigate(Routes.PLUGINS)),
            action(OverviewActionId.DANGER_ZONE, R.string.common_danger_zone, gate, OverviewTarget.DangerZone, danger = true),
        )
    }

    /**
     * Destinations on the All Controls page. Console is one explicit link, not the page itself.
     */
    fun controlHubLinks(): List<ControlHubLink> = listOf(
        ControlHubLink("facility", R.string.map_facility_control, R.string.all_controls_facility_subtitle, Routes.MAPS),
        ControlHubLink("plugins", R.string.common_plugins, R.string.more_exiled_labapi_enable_disable_reload, Routes.PLUGINS),
        ControlHubLink("adapted", R.string.common_adapted_plugins, R.string.more_slplayer_control_omegawarhead_status, Routes.ADAPTED),
        ControlHubLink("files", R.string.common_files, R.string.more_browse_edit_fileroot, Routes.FILES),
        ControlHubLink("bans", R.string.common_bans, R.string.more_ban_list_offline_bans_unbans, Routes.BANS),
        ControlHubLink("reports", R.string.common_reports, R.string.more_pending_reports_handling, Routes.REPORTS),
        ControlHubLink("logs", R.string.common_server_logs, R.string.more_tail_reading_keyword_filtering, Routes.LOGS),
        ControlHubLink("audit", R.string.common_control_audit, R.string.more_view_operation_log, Routes.AUDIT),
        ControlHubLink("danger", R.string.common_danger_zone, R.string.all_controls_danger_subtitle, Routes.DANGER_ZONE, needsDangerAuth = true),
        ControlHubLink("console", R.string.common_console, R.string.all_controls_console_subtitle, Routes.CONSOLE, opensConsoleTab = true),
    )

    fun commandPayload(
        action: OverviewAction,
        message: String = "",
        durationSeconds: Float = 5f,
        silent: Boolean = false,
        clearPrevious: Boolean = false,
        cassieHeld: Boolean = false,
        cassieNoisy: Boolean = true,
        cassieSubtitles: Boolean = true,
        translation: String = "",
    ): JsonObject? {
        val control = action.target as? OverviewTarget.Control ?: return null
        return when (action.id) {
            OverviewActionId.BROADCAST -> buildJsonObject {
                put("message", message)
                put("duration_seconds", durationSeconds)
                put("clear_previous", clearPrevious)
            }
            OverviewActionId.STAFF_CHAT -> buildJsonObject {
                put("message", message)
                put("is_silent", silent)
            }
            OverviewActionId.CASSIE -> buildJsonObject {
                put("message", message)
                put("isHeld", cassieHeld)
                put("isNoisy", cassieNoisy)
                put("isSubtitles", cassieSubtitles)
                if (translation.isNotBlank()) put("translation", translation)
            }
            else -> buildJsonObject { put("action", control.verb ?: "") }
        }
    }

    private fun action(
        id: OverviewActionId,
        @StringRes label: Int,
        availability: OverviewAvailability,
        target: OverviewTarget,
        confirms: Boolean = false,
        danger: Boolean = false,
    ) = OverviewAction(id, label, availability, target, confirms, danger)
}
