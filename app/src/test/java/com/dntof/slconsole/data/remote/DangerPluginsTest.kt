// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.model.PluginInspectData
import com.dntof.slconsole.data.model.PluginInstallData
import com.dntof.slconsole.data.model.PluginRestartData
import com.dntof.slconsole.data.model.PluginUploadAbortData
import com.dntof.slconsole.data.model.PluginUploadChunkData
import com.dntof.slconsole.data.model.PluginUploadStatusData
import com.dntof.slconsole.data.model.ServerRestartScheduledData
import com.dntof.slconsole.util.appString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DangerPluginsTest {
    init {
        TestStrings.install()
    }

    @Before
    fun resetRestartStore() {
        ServerRestartStore.reset()
    }

    @Test
    fun uploadChunkStatusAndAbort_parseBothNonFinalAndFinalResponses() {
        val partJson = """
            {
              "path": "C:\\cfg\\danger-plugin-staging\\plugin_upload_001.dll",
              "upload_id": "plugin_upload_001",
              "offset": 0,
              "written": 65536,
              "next_offset": 65536,
              "received_bytes": 65536,
              "completed": false
            }
        """.trimIndent()
        val part = AppJson.json.decodeFromString(PluginUploadChunkData.serializer(), partJson)
        assertEquals("plugin_upload_001", part.uploadId)
        assertEquals(65536L, part.nextOffset)
        assertFalse(part.completed)
        assertNull(part.sha256)

        val finalJson = """
            {
              "path": "C:\\cfg\\danger-plugin-staging\\plugin_upload_001.dll",
              "upload_id": "plugin_upload_001",
              "size": 98304,
              "total_bytes": 98304,
              "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "completed": true
            }
        """.trimIndent()
        val fin = AppJson.json.decodeFromString(PluginUploadChunkData.serializer(), finalJson)
        assertTrue(fin.completed)
        assertEquals(98304L, fin.totalBytes)
        assertEquals(64, fin.sha256?.length)

        val statusJson = """
            {
              "path": "C:\\cfg\\danger-plugin-staging\\plugin_upload_001.dll",
              "upload_id": "plugin_upload_001",
              "exists": true,
              "received_bytes": 65536,
              "staged": false
            }
        """.trimIndent()
        val status = AppJson.json.decodeFromString(PluginUploadStatusData.serializer(), statusJson)
        assertTrue(status.exists)
        assertEquals(65536L, status.receivedBytes)
        assertFalse(status.staged)

        val abortJson = """{"path":"x","upload_id":"plugin_upload_001","deleted":true}"""
        val aborted = AppJson.json.decodeFromString(PluginUploadAbortData.serializer(), abortJson)
        assertTrue(aborted.deleted)
    }

    @Test
    fun pluginInspectAndInstallAndRestart_parseAllFields() {
        val inspectJson = """
            {
              "upload_id": "plugin_upload_001",
              "file_name": "ExamplePlugin.dll",
              "size_bytes": 49152,
              "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "assembly_name": "ExamplePlugin",
              "version": "1.2.0.0",
              "public_key_token": null,
              "strong_name": "unsigned",
              "framework": "labapi",
              "target": "labapi",
              "target_dir": "C:\\LabAPI\\plugins\\7777",
              "target_path": "C:\\LabAPI\\plugins\\7777\\ExamplePlugin.dll",
              "exists": true,
              "overwrite_required": true,
              "existing_sha256": "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
              "exiled_installed": false,
              "self_overwrite": false,
              "installable": true,
              "blockers": [],
              "restart_needed": true
            }
        """.trimIndent()
        val inspect = AppJson.json.decodeFromString(PluginInspectData.serializer(), inspectJson)
        assertEquals("ExamplePlugin", inspect.assemblyName)
        assertEquals("1.2.0.0", inspect.version)
        assertEquals("labapi", inspect.framework)
        assertTrue(inspect.overwriteRequired)
        assertTrue(inspect.installable)
        assertTrue(inspect.restartNeeded)
        assertFalse(inspect.selfOverwrite)

        val installJson = """
            {
              "installed": true,
              "name": "ExamplePlugin",
              "version": "1.2.0.0",
              "framework": "labapi",
              "target": "labapi",
              "target_path": "C:\\LabAPI\\plugins\\7777\\ExamplePlugin.dll",
              "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "size_bytes": 49152,
              "replaced": true,
              "replaced_sha256": "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210",
              "restart_needed": true,
              "restart_scheduled": true,
              "restart_in_seconds": 5,
              "note": "Restart scheduled"
            }
        """.trimIndent()
        val installed = AppJson.json.decodeFromString(PluginInstallData.serializer(), installJson)
        assertTrue(installed.installed)
        assertTrue(installed.replaced)
        assertTrue(installed.restartScheduled)
        assertEquals(5, installed.restartInSeconds)

        val restart = AppJson.json.decodeFromString(
            PluginRestartData.serializer(),
            """{"restart_scheduled":true,"restart_in_seconds":5}""",
        )
        assertTrue(restart.restartScheduled)
        assertEquals(5, restart.restartInSeconds)
    }

    @Test
    fun restartScheduledEvent_parsesAndUpdatesServerRestartStore() {
        val raw = """{"reason":"plugin_install","in_seconds":5,"by_key_id":"root"}"""
        val data = AppJson.json.decodeFromString(ServerRestartScheduledData.serializer(), raw)
        assertEquals("plugin_install", data.reason)
        assertEquals(5, data.inSeconds)
        assertEquals("root", data.byKeyId)

        val notice = ServerRestartStore.publish("srv_1", data, nowMs = 1000L)
        assertEquals("srv_1", notice?.serverId)
        assertEquals(1, ServerRestartStore.notices.value.size)

        ServerRestartStore.dismiss("srv_1")
        assertTrue(ServerRestartStore.notices.value.isEmpty())
    }

    @Test
    fun pluginHelpers_validateIdsNamesRestartConfirmAndChunkSizes() {
        val id = PluginHelpers.deterministicUploadId("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef")
        assertTrue(PluginHelpers.isValidUploadId(id))
        assertFalse(PluginHelpers.isValidUploadId("short"))
        assertFalse(PluginHelpers.isValidUploadId("bad/id/1234"))

        assertTrue(PluginHelpers.isDllFileName("MyPlugin.DLL"))
        assertFalse(PluginHelpers.isDllFileName("readme.txt"))
        assertTrue(PluginHelpers.isSelfOverwriteFileName("SLDataAPI.dll"))
        assertTrue(PluginHelpers.isSelfOverwriteFileName("sldataapi.DLL"))
        assertFalse(PluginHelpers.isSelfOverwriteFileName("OtherPlugin.dll"))

        assertTrue(PluginHelpers.isValidRestartConfirmation("RESTART"))
        assertFalse(PluginHelpers.isValidRestartConfirmation("restart"))
        assertFalse(PluginHelpers.isValidRestartConfirmation(" RESTART "))

        assertTrue(PluginHelpers.chooseUploadChunkSize(isWebSocket = true) <= 180 * 1024)
        assertTrue(PluginHelpers.chooseUploadChunkSize(isWebSocket = false, serverBodyCapBytes = 128 * 1024) < 100 * 1024)
    }

    @Test
    fun dangerZoneError_mapsAllSection39PluginCodes() {
        val cases = listOf(
            Triple(400, DangerZoneError.CODE_RESTART_CONFIRMATION_REQUIRED, R.string.danger_error_restart_confirmation_required),
            Triple(403, DangerZoneError.CODE_PLUGIN_SELF_OVERWRITE_FORBIDDEN, R.string.danger_error_plugin_self_overwrite_forbidden),
            Triple(404, DangerZoneError.CODE_PLUGIN_NOT_STAGED, R.string.danger_error_plugin_not_staged),
            Triple(409, DangerZoneError.CODE_EXILED_NOT_INSTALLED, R.string.danger_error_exiled_not_installed),
            Triple(409, DangerZoneError.CODE_PLUGIN_SHA256_MISMATCH, R.string.danger_error_plugin_sha256_mismatch),
            Triple(409, DangerZoneError.CODE_CONFLICT, R.string.danger_error_plugin_conflict),
            Triple(422, DangerZoneError.CODE_UPLOAD_CHECKSUM_MISMATCH, R.string.danger_error_upload_checksum_mismatch),
            Triple(422, DangerZoneError.CODE_PLUGIN_INVALID_ASSEMBLY, R.string.danger_error_plugin_invalid_assembly),
            Triple(422, DangerZoneError.CODE_PLUGIN_FRAMEWORK_UNKNOWN, R.string.danger_error_plugin_framework_unknown),
            Triple(422, DangerZoneError.CODE_PLUGIN_INVALID_NAME, R.string.danger_error_plugin_invalid_name),
            Triple(503, DangerZoneError.CODE_PLUGIN_TARGET_UNAVAILABLE, R.string.danger_error_plugin_target_unavailable),
        )
        cases.forEach { (status, code, stringId) ->
            val err = DangerZoneError.from(status, code, "raw", null)
            assertEquals("Code $code", appString(stringId), err.userMessage())
            assertEquals("Blocker $code", appString(stringId), DangerZoneError.blockerMessage(code))
        }

        val tooLarge = DangerZoneError.from(
            413,
            DangerZoneError.CODE_PLUGIN_TOO_LARGE,
            "too large",
            null,
            errorData = buildJsonObject { put("limit_bytes", 16777216L) },
        )
        assertTrue(tooLarge.userMessage().contains("16.0 MB"))

        val offsetErr = DangerZoneError.from(
            409,
            DangerZoneError.CODE_UPLOAD_OFFSET_MISMATCH,
            "offset mismatch",
            null,
            errorData = buildJsonObject { put("expected_offset", 65536L) },
        )
        assertTrue(offsetErr.userMessage().contains("64.0 KB"))
    }
}
