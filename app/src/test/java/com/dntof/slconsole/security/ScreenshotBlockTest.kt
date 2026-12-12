// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotBlockTest {
    @Test
    fun unsetPreferenceDefaultsToEnabled() {
        assertTrue(ScreenshotBlock.DEFAULT)
        assertTrue(ScreenshotBlock.resolve(null))
        assertTrue(PreventScreenshotsPreference().enabled())
        assertEquals(null, PreventScreenshotsPreference().persisted())
    }

    @Test
    fun storedValueOverridesDefault() {
        assertFalse(ScreenshotBlock.resolve(false))
        assertTrue(ScreenshotBlock.resolve(true))
        assertFalse(PreventScreenshotsPreference(false).enabled())
        assertTrue(PreventScreenshotsPreference(true).enabled())
    }

    @Test
    fun setEnabledPersistsAcrossReload() {
        val preference = PreventScreenshotsPreference()
        preference.setEnabled(false)
        assertFalse(preference.enabled())
        assertEquals(false, preference.persisted())
        assertFalse(preference.reloaded().enabled())
        assertEquals(false, preference.reloaded().persisted())

        preference.setEnabled(true)
        assertTrue(preference.enabled())
        assertEquals(true, preference.persisted())
        assertTrue(preference.reloaded().enabled())
    }

    @Test
    fun toggleFlipsAndPersists() {
        val preference = PreventScreenshotsPreference()
        assertTrue(preference.enabled())

        preference.toggle()
        assertFalse(preference.enabled())
        assertEquals(false, preference.persisted())

        val reloaded = preference.reloaded()
        assertFalse(reloaded.enabled())
        reloaded.toggle()
        assertTrue(reloaded.enabled())
        assertEquals(true, reloaded.persisted())
        assertTrue(reloaded.reloaded().enabled())
    }

    @Test
    fun preferenceKeyStaysStable() {
        assertEquals("prevent_screenshots", ScreenshotBlock.KEY)
        assertEquals(0x00002000, ScreenshotBlock.FLAG_SECURE)
    }

    @Test
    fun applyToSetsOnlySecureFlag() {
        val other = 0x10
        val updated = ScreenshotBlock.applyTo(other, preventScreenshots = true)
        assertEquals(other or ScreenshotBlock.FLAG_SECURE, updated)
        assertTrue(ScreenshotBlock.isSecure(updated))
        assertEquals(other, updated and other)
    }

    @Test
    fun applyToClearsOnlySecureFlag() {
        val other = 0x10 or 0x80
        val secured = other or ScreenshotBlock.FLAG_SECURE
        val updated = ScreenshotBlock.applyTo(secured, preventScreenshots = false)
        assertEquals(other, updated)
        assertFalse(ScreenshotBlock.isSecure(updated))
    }

    @Test
    fun applyToLeavesFlagsAloneWhenAlreadyCorrect() {
        val other = 0x10
        assertEquals(other, ScreenshotBlock.applyTo(other, preventScreenshots = false))
        val secured = other or ScreenshotBlock.FLAG_SECURE
        assertEquals(secured, ScreenshotBlock.applyTo(secured, preventScreenshots = true))
    }

    @Test
    fun dispatchAddsSecureFlagWhenEnabled() {
        val added = mutableListOf<Int>()
        val cleared = mutableListOf<Int>()
        dispatchScreenshotBlock(
            preventScreenshots = true,
            addFlags = { added += it },
            clearFlags = { cleared += it },
        )
        assertEquals(listOf(ScreenshotBlock.FLAG_SECURE), added)
        assertTrue(cleared.isEmpty())
    }

    @Test
    fun dispatchClearsSecureFlagWhenDisabled() {
        val added = mutableListOf<Int>()
        val cleared = mutableListOf<Int>()
        dispatchScreenshotBlock(
            preventScreenshots = false,
            addFlags = { added += it },
            clearFlags = { cleared += it },
        )
        assertTrue(added.isEmpty())
        assertEquals(listOf(ScreenshotBlock.FLAG_SECURE), cleared)
    }
}
