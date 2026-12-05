// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.model.AuditListData
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.LogStatusData
import com.dntof.slconsole.data.model.LogStatusItem
import com.dntof.slconsole.data.model.LogWriteFailure
import com.dntof.slconsole.data.model.WhoamiData
import com.dntof.slconsole.data.remote.tls.TransportFailure
import com.dntof.slconsole.ui.screens.DangerZoneAuth
import com.dntof.slconsole.util.appString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

class LogsAndDangerZoneTest {
    init {
        TestStrings.install()
    }

    @Before
    fun resetStores() {
        LogWarningStore.reset()
    }

    @Test
    fun logStatusData_parsesAllFieldsAndIgnoresUnknownKeys() {
        val raw = """
            {
              "code": "logs_size_warning",
              "warning": true,
              "level": "warning",
              "extra_field": 123,
              "items": [
                {
                  "category": "danger_audit",
                  "file_count": 2,
                  "total_bytes": 2097152,
                  "largest_file_bytes": 1572864,
                  "reasons": ["too_large", "write_failed"],
                  "codes": ["logs_too_large", "danger_audit_write_failed"],
                  "code": "logs_too_large",
                  "limit_bytes": 1048576,
                  "limit_file_bytes": 1048576,
                  "limit_count": 5,
                  "message": "",
                  "write_failure": {
                    "active": true,
                    "failure_count": 3,
                    "total_failures": 7,
                    "last_failure_utc": "2026-12-05T10:00:00Z"
                  }
                },
                {
                  "category": "server",
                  "file_count": 1,
                  "total_bytes": 1024,
                  "reasons": [],
                  "codes": [],
                  "message": ""
                }
              ]
            }
        """.trimIndent()

        val parsed = AppJson.json.decodeFromString(LogStatusData.serializer(), raw)
        assertTrue(parsed.warning)
        assertEquals("logs_size_warning", parsed.code)
        assertEquals(2, parsed.items.size)
        assertEquals(1, parsed.warnedItems.size)
        val item = parsed.warnedItems.single()
        assertEquals("danger_audit", item.category)
        assertEquals(3, item.writeFailure?.failureCount)

        val lines = LogWarningFormat.formatLines(parsed)
        assertEquals(1, lines.size)
        assertTrue(lines[0].contains("2.0 MB"))
        assertTrue(lines[0].contains("1.0 MB"))
        assertTrue(lines[0].contains("3"))
    }

    @Test
    fun logWarningFormat_prefersServerMessageWhenNonBlank() {
        val status = LogStatusData(
            warning = true,
            items = listOf(
                LogStatusItem(
                    category = "sldataapi",
                    reasons = listOf("too_many_files"),
                    fileCount = 40,
                    limitCount = 20,
                    message = "Server localized warning message",
                ),
            ),
        )
        assertEquals(listOf("Server localized warning message"), LogWarningFormat.formatLines(status))
    }

    @Test
    fun logWarningFormat_fallbackForEmptyWarnedItemsUsesGenericDetail() {
        val status = LogStatusData(warning = true, items = emptyList())
        assertEquals(listOf(appString(R.string.log_warning_generic_detail)), LogWarningFormat.formatLines(status))
    }

    @Test
    fun logWarningFormat_handlesWriteFailureWithoutCount() {
        val status = LogStatusData(
            warning = true,
            items = listOf(
                LogStatusItem(
                    category = "danger_audit",
                    writeFailure = LogWriteFailure(active = true, failureCount = 0),
                ),
            ),
        )
        val line = LogWarningFormat.formatLines(status).single()
        assertTrue(line.contains(appString(R.string.log_warning_category_danger_audit)))
        assertTrue(line.contains(appString(R.string.log_warning_reason_write_failed)))
    }

    @Test
    fun logWarningStore_isPerServerAndClearsOnRecoveryOrSwitch() {
        val warn = LogStatusData(warning = true)
        val ok = LogStatusData(warning = false)

        LogWarningStore.update("srv_a", warn)
        LogWarningStore.update("srv_b", warn)
        assertEquals(setOf("srv_a", "srv_b"), LogWarningStore.warnings.value.keys)

        LogWarningStore.update("srv_a", ok)
        assertEquals(setOf("srv_b"), LogWarningStore.warnings.value.keys)

        LogWarningStore.clearExcept("srv_a")
        assertTrue(LogWarningStore.warnings.value.isEmpty())
    }

    @Test
    fun auditListData_parsesSelfAndAllScopeAndOptionalIp() {
        val selfJson = """
            {
              "count": 1,
              "scope": "self",
              "entries": [
                {"time": "2026-12-05T10:00:00Z", "actor": "admin1", "endpoint": "/control/broadcast", "success": true}
              ]
            }
        """.trimIndent()
        val selfParsed = AppJson.json.decodeFromString(AuditListData.serializer(), selfJson)
        assertEquals("self", selfParsed.scope)
        assertNull(selfParsed.entries.single().ip)

        val allJson = """
            {
              "count": 1,
              "scope": "all",
              "entries": [
                {"time": "2026-12-05T10:00:00Z", "actor": "root", "ip": "127.0.0.1", "endpoint": "/control/round", "success": true}
              ]
            }
        """.trimIndent()
        val allParsed = AppJson.json.decodeFromString(AuditListData.serializer(), allJson)
        assertEquals("all", allParsed.scope)
        assertEquals("127.0.0.1", allParsed.entries.single().ip)
    }

    @Test
    fun whoamiAndDangerStatus_parseLeniently() {
        val whoami = AppJson.json.decodeFromString(
            WhoamiData.serializer(),
            """{"key_id":"root","role":"root","unknown":"ignored"}""",
        )
        assertEquals("root", whoami.keyId)
        assertEquals("root", whoami.role)

        val status = AppJson.json.decodeFromString(
            DangerStatusData.serializer(),
            """
            {
              "enabled": true,
              "files_enabled": true,
              "terminal_enabled": false,
              "native_tls": true,
              "root_key_exists": true,
              "caller_is_root": true,
              "limits": {
                "whole_file_bytes": 1048576,
                "chunk_bytes": 262144,
                "body_bytes": 2097152
              }
            }
            """.trimIndent(),
        )
        assertTrue(status.enabled)
        assertTrue(status.filesEnabled)
        assertFalse(status.terminalEnabled)
        assertTrue(status.nativeTls)
        assertTrue(status.rootKeyExists)
        assertTrue(status.callerIsRoot)
        assertEquals(1048576L, status.limits.wholeFileBytes)
        assertEquals(262144L, status.limits.chunkBytes)
        assertEquals(2097152L, status.limits.bodyBytes)
    }

    @Test
    fun rootKeyValidator_checksPrefixAndSanitizes() {
        assertTrue(RootKeyValidator.isValid("sld_root_abc123"))
        assertTrue(RootKeyValidator.isValid("  sld_root_abc123\n"))
        assertFalse(RootKeyValidator.isValid("sld_root_"))
        assertFalse(RootKeyValidator.isValid("sld_live_abc123"))
        assertFalse(RootKeyValidator.isValid("sld_duty_abc123"))
        assertFalse(RootKeyValidator.isValid(""))
        assertEquals("sld_root_xyz", RootKeyValidator.sanitize("\t sld_root_xyz\r\n"))
    }

    @Test
    fun dangerZoneError_mapsAllContractCodesAndTlsPinFailures() {
        val disabled = DangerZoneError.from(404, "danger_zone_disabled", "disabled", null)
        assertEquals(DangerZoneError.Disabled, disabled)
        assertEquals(appString(R.string.danger_zone_error_disabled), disabled.userMessage())

        val tlsReq = DangerZoneError.from(403, "danger_zone_tls_required", "tls", null)
        assertEquals(DangerZoneError.TlsRequired, tlsReq)
        assertEquals(appString(R.string.danger_zone_error_tls_required), tlsReq.userMessage())

        val rootReq = DangerZoneError.from(403, "danger_zone_root_required", "root", null)
        assertEquals(DangerZoneError.RootRequired, rootReq)
        assertEquals(appString(R.string.danger_zone_error_root_required), rootReq.userMessage())

        val oldPlugin = DangerZoneError.from(404, null, "not found", null, fromHandshake = false)
        assertEquals(DangerZoneError.UnsupportedPlugin, oldPlugin)
        assertEquals(appString(R.string.danger_zone_error_unsupported_plugin), oldPlugin.userMessage())

        val wsHandshake404 = DangerZoneError.from(404, null, "ws off", null, fromHandshake = true)
        assertTrue(wsHandshake404 is DangerZoneError.Other)

        val unauth = DangerZoneError.from(401, "unauthorized", "bad key", null)
        assertTrue(unauth is DangerZoneError.Unauthorized)
        assertTrue(unauth.userMessage().contains("bad key"))

        val pinMismatch = DangerZoneError.from(0, null, "mismatch", TransportFailure.Mismatch("AA", "BB"))
        assertTrue(pinMismatch is DangerZoneError.TlsPinFailed)
        assertEquals(appString(R.string.danger_zone_error_tls_pin_failed), pinMismatch.userMessage())
    }

    @Test
    fun dangerZoneAuth_requiresFreshGrantPerEntryAndRevokesOnExit() {
        assertFalse(DangerZoneAuth.claimForEntry("entry-1"))
        DangerZoneAuth.markAuthorized("entry-1")
        assertTrue(DangerZoneAuth.claimForEntry("entry-1"))
        assertFalse(DangerZoneAuth.claimForEntry("entry-2"))
        DangerZoneAuth.revoke("entry-1")
        assertFalse(DangerZoneAuth.claimForEntry("entry-1"))
    }

    @Test
    fun enAndZhStrings_haveMatchingKeysForNewFeatures() {
        fun readKeys(path: String): Set<String> {
            val file = listOf(path, "app/$path").map(::File).first { it.isFile }
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            return buildSet {
                for (i in 0 until nodes.length) {
                    val e = nodes.item(i) as Element
                    if (e.getAttribute("translatable") != "false") {
                        add(e.getAttribute("name"))
                    }
                }
            }
        }
        val en = readKeys("src/main/res/values/strings.xml")
        val zh = readKeys("src/main/res/values-zh/strings.xml")
        assertEquals("Missing in values-zh/strings.xml", emptySet<String>(), en - zh)
        assertEquals("Extra in values-zh/strings.xml", emptySet<String>(), zh - en)
    }
}
