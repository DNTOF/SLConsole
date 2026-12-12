// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.TerminalErrorFrame
import com.dntof.slconsole.data.model.TerminalExitFrame
import com.dntof.slconsole.data.model.TerminalHelloFrame
import com.dntof.slconsole.data.model.TerminalOutputFrame
import com.dntof.slconsole.util.appString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Pure wire-protocol parser and frame builders for `WSS GET /control/danger/terminal/ws`
 * per `terminal-websocket.md`.
 */
object TerminalProtocol {
    const val DEFAULT_SHELL = TerminalHelloFrame.DEFAULT_SHELL

    // Application close codes per terminal-websocket.md
    const val CLOSE_NORMAL = 1000
    const val CLOSE_SERVER_SHUTDOWN = 1001
    const val CLOSE_IDLE_TIMEOUT = 4001
    const val CLOSE_MAX_SESSION_TIMEOUT = 4002
    const val CLOSE_OUTPUT_LIMIT = 4003

    sealed interface ServerFrame {
        data class Hello(val frame: TerminalHelloFrame, val raw: JsonObject) : ServerFrame
        data class Output(val frame: TerminalOutputFrame) : ServerFrame
        data class Exit(val frame: TerminalExitFrame) : ServerFrame
        data class Error(val frame: TerminalErrorFrame) : ServerFrame
        data object Pong : ServerFrame
        data class Unknown(val type: String) : ServerFrame
    }

    fun parseServerFrame(text: String): ServerFrame? {
        val obj = runCatching { AppJson.json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
        val type = (obj["type"] as? JsonPrimitive)?.content ?: return null
        return when (type) {
            "hello" -> runCatching {
                val parsed = AppJson.json.decodeFromJsonElement(TerminalHelloFrame.serializer(), obj)
                val normalized = if (parsed.shell.isBlank()) parsed.copy(shell = DEFAULT_SHELL) else parsed
                ServerFrame.Hello(normalized, obj)
            }.getOrNull()
            "output" -> runCatching {
                ServerFrame.Output(AppJson.json.decodeFromJsonElement(TerminalOutputFrame.serializer(), obj))
            }.getOrNull()
            "exit" -> runCatching {
                ServerFrame.Exit(AppJson.json.decodeFromJsonElement(TerminalExitFrame.serializer(), obj))
            }.getOrNull()
            "error" -> runCatching {
                ServerFrame.Error(AppJson.json.decodeFromJsonElement(TerminalErrorFrame.serializer(), obj))
            }.getOrNull()
            "pong" -> ServerFrame.Pong
            else -> ServerFrame.Unknown(type)
        }
    }

    /** Sends one command line; server appends `\n` automatically. */
    fun buildInputLineFrame(line: String): String =
        buildJsonObject {
            put("type", "input")
            put("line", line)
        }.toString()

    /** Sends raw stdin text without adding a trailing newline. */
    fun buildInputRawFrame(data: String): String =
        buildJsonObject {
            put("type", "input")
            put("data", data)
        }.toString()

    fun buildEofFrame(): String = """{"type":"eof"}"""

    fun buildCloseFrame(): String = """{"type":"close"}"""

    fun buildPingFrame(): String = """{"type":"ping"}"""

    /** Maps WebSocket close code and/or `exit.reason` to a localized human-readable summary. */
    fun describeClose(closeCode: Int?, exitReason: String?): String = when {
        exitReason == "process_exited" -> appString(R.string.danger_terminal_reason_process_exited)
        exitReason == "client_closed" -> appString(R.string.danger_terminal_reason_client_closed)
        exitReason == "server_shutdown" || closeCode == CLOSE_SERVER_SHUTDOWN ->
            appString(R.string.danger_terminal_reason_server_shutdown)
        exitReason == "idle_timeout" || closeCode == CLOSE_IDLE_TIMEOUT ->
            appString(R.string.danger_terminal_reason_idle_timeout)
        exitReason == "max_session_timeout" || closeCode == CLOSE_MAX_SESSION_TIMEOUT ->
            appString(R.string.danger_terminal_reason_max_session_timeout)
        exitReason == "output_limit" || closeCode == CLOSE_OUTPUT_LIMIT ->
            appString(R.string.danger_terminal_reason_output_limit)
        closeCode in setOf(1002, 1003, 1008, 1009) ->
            appString(R.string.danger_terminal_reason_protocol_error, closeCode ?: 0)
        closeCode == CLOSE_NORMAL -> appString(R.string.danger_terminal_reason_process_exited)
        !exitReason.isNullOrBlank() -> exitReason
        closeCode != null -> appString(R.string.common_connection_closed, closeCode.toString())
        else -> appString(R.string.danger_terminal_state_disconnected)
    }
}

/** Pure path helpers for unjailed absolute paths (Windows & POSIX) in danger-zone files endpoints. */
object DangerFilePaths {
    private val WINDOWS_DRIVE_ABS = Regex("^[A-Za-z]:[\\\\/].*")
    private val WINDOWS_DRIVE_ROOT = Regex("^[A-Za-z]:[\\\\/]?$")

    fun isAbsolute(path: String): Boolean {
        val p = path.trim()
        return p.startsWith("/") || p.startsWith("\\\\") || WINDOWS_DRIVE_ABS.matches(p) || WINDOWS_DRIVE_ROOT.matches(p)
    }

    fun normalizeRoot(path: String): String {
        val p = path.trim()
        return if (p.length == 2 && p[0].isLetter() && p[1] == ':') "$p\\" else p
    }

    fun parentOf(path: String): String {
        val clean = normalizeRoot(path)
        if (clean.isEmpty() || clean == "/") return "/"
        if (WINDOWS_DRIVE_ROOT.matches(clean)) {
            return clean.take(2) + "\\"
        }
        val sep = if (clean.contains('\\')) '\\' else '/'
        val trimmed = clean.trimEnd('\\', '/')
        val idx = maxOf(trimmed.lastIndexOf('\\'), trimmed.lastIndexOf('/'))
        if (idx < 0) return clean
        if (idx == 0 && sep == '/') return "/"
        val parent = trimmed.substring(0, idx)
        return if (parent.length == 2 && parent[1] == ':') "$parent\\" else parent.ifEmpty { "/" }
    }

    fun join(base: String, name: String): String {
        val cleanBase = normalizeRoot(base)
        val cleanName = name.trim().trimStart('\\', '/')
        if (cleanBase.isEmpty()) return cleanName
        val sep = if (cleanBase.contains('\\') || WINDOWS_DRIVE_ABS.matches(cleanBase) || WINDOWS_DRIVE_ROOT.matches(cleanBase)) '\\' else '/'
        val trimmed = cleanBase.trimEnd('\\', '/')
        return if (trimmed.isEmpty() && sep == '/') "/$cleanName" else "$trimmed$sep$cleanName"
    }
}
