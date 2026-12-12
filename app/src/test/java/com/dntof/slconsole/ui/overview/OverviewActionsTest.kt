// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui.overview

import com.dntof.slconsole.ui.Routes
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewActionsTest {
    @Test
    fun catalog_exposesEveryControl_notOnlyBroadcastAndRestart() {
        val actions = OverviewActions.catalog(hasApiKey = true)
        assertTrue(actions.size > 2)
        assertEquals(
            setOf(
                OverviewActionId.BROADCAST,
                OverviewActionId.STAFF_CHAT,
                OverviewActionId.CASSIE,
                OverviewActionId.ROUND_START,
                OverviewActionId.ROUND_END,
                OverviewActionId.ROUND_RESTART,
                OverviewActionId.WARHEAD_START,
                OverviewActionId.WARHEAD_STOP,
                OverviewActionId.WARHEAD_DETONATE,
                OverviewActionId.FACILITY,
                OverviewActionId.PLUGINS,
                OverviewActionId.DANGER_ZONE,
            ),
            actions.map { it.id }.toSet(),
        )
        assertTrue(actions.all { it.canInvoke })
        assertTrue(actions.none { it.target.toString().contains("beta_") })
    }

    @Test
    fun missingApiKey_disablesCommands_andKeepsThemVisible() {
        val actions = OverviewActions.catalog(hasApiKey = false)
        assertEquals(12, actions.size)
        assertTrue(actions.all { it.availability == OverviewAvailability.NeedsApiKey })
        assertTrue(actions.none { it.canInvoke })
        val restart = actions.single { it.id == OverviewActionId.ROUND_RESTART }
        val control = restart.target as OverviewTarget.Control
        assertEquals("/control/round", control.path)
        assertEquals("restart", control.verb)
    }

    @Test
    fun payloads_match264ControlVerbs() {
        val ready = OverviewActions.catalog(hasApiKey = true).associateBy { it.id }
        val restart = OverviewActions.commandPayload(ready.getValue(OverviewActionId.ROUND_RESTART))
        assertEquals("restart", restart!!["action"]!!.jsonPrimitive.content)
        val detonate = OverviewActions.commandPayload(ready.getValue(OverviewActionId.WARHEAD_DETONATE))
        assertEquals("detonate", detonate!!["action"]!!.jsonPrimitive.content)
        assertEquals(
            "/control/round/warhead",
            (ready.getValue(OverviewActionId.WARHEAD_DETONATE).target as OverviewTarget.Control).path,
        )
        val broadcast = OverviewActions.commandPayload(
            ready.getValue(OverviewActionId.BROADCAST),
            message = "hello",
            durationSeconds = 8f,
            clearPrevious = true,
        )
        assertEquals("hello", broadcast!!["message"]!!.jsonPrimitive.content)
        assertEquals("true", broadcast["clear_previous"]!!.jsonPrimitive.content)
        assertNull(OverviewActions.commandPayload(ready.getValue(OverviewActionId.FACILITY)))
    }

    @Test
    fun allControls_isNotTheConsoleTab() {
        assertEquals("allControls", Routes.ALL_CONTROLS)
        assertNotEquals(Routes.CONSOLE, Routes.ALL_CONTROLS)
        val links = OverviewActions.controlHubLinks()
        val console = links.single { it.opensConsoleTab }
        assertEquals(Routes.CONSOLE, console.route)
        assertTrue(links.single { it.needsDangerAuth }.route == Routes.DANGER_ZONE)
        assertEquals(Routes.MAPS, links.single { it.id == "facility" }.route)
        assertEquals(Routes.PLUGINS, links.single { it.id == "plugins" }.route)
        assertFalse(links.any { it.route.contains("beta_") })
    }
}
