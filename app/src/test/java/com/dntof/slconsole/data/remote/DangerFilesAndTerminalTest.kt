// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.model.DangerFileDeleteData
import com.dntof.slconsole.data.model.DangerFileListData
import com.dntof.slconsole.data.model.DangerFileMkdirData
import com.dntof.slconsole.data.model.DangerFileMoveData
import com.dntof.slconsole.data.model.DangerFileReadChunkData
import com.dntof.slconsole.data.model.DangerFileReadData
import com.dntof.slconsole.data.model.DangerFileStatData
import com.dntof.slconsole.data.model.DangerFileWriteData
import com.dntof.slconsole.data.model.TerminalExecData
import com.dntof.slconsole.util.appString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DangerFilesAndTerminalTest {
    init {
        TestStrings.install()
    }

    @Test
    fun dangerFileModels_parseAllContractResponses() {
        val list = AppJson.json.decodeFromString(
            DangerFileListData.serializer(),
            """{"path":"C:\\srv","entries":[{"name":"logs","path":"C:\\srv\\logs","is_dir":true,"size":0,"modified_utc":"2026-12-05T10:00:00Z"},{"name":"cfg.yml","path":"C:\\srv\\cfg.yml","is_dir":false,"size":512}]}""",
        )
        assertEquals("C:\\srv", list.path)
        assertEquals(2, list.entries.size)
        assertTrue(list.entries[0].isDir)
        assertEquals(512L, list.entries[1].size)

        val stat = AppJson.json.decodeFromString(
            DangerFileStatData.serializer(),
            """{"exists":true,"is_dir":false,"size":1024,"modified_utc":"2026-12-05T10:00:00Z","created_utc":"2026-12-05T09:00:00Z"}""",
        )
        assertTrue(stat.exists)
        assertEquals(1024L, stat.size)

        val read = AppJson.json.decodeFromString(DangerFileReadData.serializer(), """{"data_base64":"aGk=","size":2}""")
        assertEquals("aGk=", read.dataBase64)

        val chunk = AppJson.json.decodeFromString(
            DangerFileReadChunkData.serializer(),
            """{"data_base64":"aGk=","offset":0,"length":2,"next_offset":2,"total_bytes":2,"size":2,"eof":true}""",
        )
        assertTrue(chunk.eof)
        assertEquals(2L, chunk.nextOffset)

        val written = AppJson.json.decodeFromString(DangerFileWriteData.serializer(), """{"path":"C:\\a.txt","size":10}""")
        assertEquals(10L, written.size)

        val deleted = AppJson.json.decodeFromString(DangerFileDeleteData.serializer(), """{"path":"C:\\a.txt","deleted":true,"is_dir":false}""")
        assertTrue(deleted.deleted)

        val created = AppJson.json.decodeFromString(DangerFileMkdirData.serializer(), """{"path":"C:\\dir","created":true}""")
        assertTrue(created.created)

        val moved = AppJson.json.decodeFromString(DangerFileMoveData.serializer(), """{"from":"C:\\a","to":"C:\\b","moved":true}""")
        assertTrue(moved.moved)
    }

    @Test
    fun dangerFilePaths_handlesWindowsAndPosixAbsolutePaths() {
        assertTrue(DangerFilePaths.isAbsolute("C:\\"))
        assertTrue(DangerFilePaths.isAbsolute("C:\\Users\\Admin"))
        assertTrue(DangerFilePaths.isAbsolute("/etc/hosts"))
        assertTrue(DangerFilePaths.isAbsolute("\\\\server\\share"))
        assertFalse(DangerFilePaths.isAbsolute("relative/path"))

        assertEquals("C:\\", DangerFilePaths.normalizeRoot("C:"))
        assertEquals("C:\\Users", DangerFilePaths.parentOf("C:\\Users\\Admin"))
        assertEquals("C:\\", DangerFilePaths.parentOf("C:\\Users"))
        assertEquals("C:\\", DangerFilePaths.parentOf("C:\\"))
        assertEquals("/etc", DangerFilePaths.parentOf("/etc/nginx"))
        assertEquals("/", DangerFilePaths.parentOf("/etc"))

        assertEquals("C:\\Users\\test.txt", DangerFilePaths.join("C:\\Users", "test.txt"))
        assertEquals("C:\\test.txt", DangerFilePaths.join("C:\\", "test.txt"))
        assertEquals("/etc/test.txt", DangerFilePaths.join("/etc", "test.txt"))
        assertEquals("/test.txt", DangerFilePaths.join("/", "test.txt"))
    }

    @Test
    fun terminalProtocol_parsesServerFramesBuildsClientFramesAndMapsCloseCodes() {
        val hello = TerminalProtocol.parseServerFrame(
            """{"type":"hello","server":"SLDataAPI","version":"2.6.4","session_id":"3f2a","shell":"","pty":false,"idle_timeout_seconds":300,"max_session_seconds":1800,"max_output_bytes":1048576,"tls":true,"cert_fingerprint":"AA","lang":"en"}""",
        ) as TerminalProtocol.ServerFrame.Hello
        assertEquals("cmd.exe", hello.frame.shell)
        assertFalse(hello.frame.pty)
        assertEquals(300, hello.frame.idleTimeoutSeconds)

        val out = TerminalProtocol.parseServerFrame(
            """{"type":"output","stream":"stderr","data":"oops\n","truncated":true,"lang":"en"}""",
        ) as TerminalProtocol.ServerFrame.Output
        assertTrue(out.frame.isStderr)
        assertTrue(out.frame.truncated)
        assertEquals("oops\n", out.frame.data)

        val exit = TerminalProtocol.parseServerFrame(
            """{"type":"exit","session_id":"3f2a","exit_code":null,"reason":"idle_timeout","timed_out":true,"truncated":false,"duration_ms":300100,"message":"timeout","lang":"en"}""",
        ) as TerminalProtocol.ServerFrame.Exit
        assertNull(exit.frame.exitCode)
        assertTrue(exit.frame.timedOut)
        assertEquals("idle_timeout", exit.frame.reason)

        val err = TerminalProtocol.parseServerFrame(
            """{"type":"error","message":"bad frame","code":"invalid_argument","lang":"en"}""",
        ) as TerminalProtocol.ServerFrame.Error
        assertEquals("invalid_argument", err.frame.code)

        assertEquals(TerminalProtocol.ServerFrame.Pong, TerminalProtocol.parseServerFrame("""{"type":"pong","lang":"en"}"""))

        val inputObj = AppJson.json.parseToJsonElement(TerminalProtocol.buildInputLineFrame("dir /b")) as JsonObject
        assertEquals("input", (inputObj["type"] as JsonPrimitive).content)
        assertEquals("dir /b", (inputObj["line"] as JsonPrimitive).content)
        assertEquals("""{"type":"eof"}""", TerminalProtocol.buildEofFrame())
        assertEquals("""{"type":"close"}""", TerminalProtocol.buildCloseFrame())
        assertEquals("""{"type":"ping"}""", TerminalProtocol.buildPingFrame())

        assertEquals(appString(R.string.danger_terminal_reason_idle_timeout), TerminalProtocol.describeClose(4001, null))
        assertEquals(appString(R.string.danger_terminal_reason_max_session_timeout), TerminalProtocol.describeClose(4002, null))
        assertEquals(appString(R.string.danger_terminal_reason_output_limit), TerminalProtocol.describeClose(4003, null))
        assertEquals(appString(R.string.danger_terminal_reason_server_shutdown), TerminalProtocol.describeClose(1001, null))
        assertEquals(appString(R.string.danger_terminal_reason_client_closed), TerminalProtocol.describeClose(1000, "client_closed"))

        val execData = AppJson.json.decodeFromString(
            TerminalExecData.serializer(),
            """{"stdout":"hello\n","stderr":"","exit_code":0,"timed_out":false,"truncated":false,"duration_ms":42}""",
        )
        assertEquals("hello\n", execData.stdout)
        assertEquals(0, execData.exitCode)
        assertEquals(42L, execData.durationMs)

        val fileTooLarge = DangerZoneError.from(
            413,
            DangerZoneError.CODE_FILE_TOO_LARGE,
            "too large",
            null,
            errorData = buildJsonObject { put("limit_bytes", 8388608L) },
        )
        assertTrue(fileTooLarge.userMessage().contains("8.0 MB"))

        val tooMany = DangerZoneError.from(429, DangerZoneError.CODE_TOO_MANY_REQUESTS, "busy", null)
        assertEquals(appString(R.string.danger_error_too_many_requests), tooMany.userMessage())
    }
}
