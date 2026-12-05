// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `hello` frame from `WSS GET /control/danger/terminal/ws` (terminal-websocket.md). */
@Serializable
data class TerminalHelloFrame(
    val server: String = "SLDataAPI",
    val version: String = "",
    @SerialName("session_id") val sessionId: String = "",
    val shell: String = DEFAULT_SHELL,
    val pty: Boolean = false,
    @SerialName("idle_timeout_seconds") val idleTimeoutSeconds: Int = 300,
    @SerialName("max_session_seconds") val maxSessionSeconds: Int = 1800,
    @SerialName("max_output_bytes") val maxOutputBytes: Long = 1_048_576L,
    val tls: Boolean = true,
    @SerialName("cert_fingerprint") val certFingerprint: String? = null,
    val lang: String? = null,
) {
    companion object {
        const val DEFAULT_SHELL = "cmd.exe"
    }
}

/** `output` frame from `WSS GET /control/danger/terminal/ws`. */
@Serializable
data class TerminalOutputFrame(
    val stream: String = "stdout",
    val data: String = "",
    val truncated: Boolean = false,
    val lang: String? = null,
) {
    val isStderr: Boolean get() = stream.equals("stderr", ignoreCase = true)
}

/** `exit` frame from `WSS GET /control/danger/terminal/ws`. */
@Serializable
data class TerminalExitFrame(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("exit_code") val exitCode: Int? = null,
    val reason: String = "",
    @SerialName("timed_out") val timedOut: Boolean = false,
    val truncated: Boolean = false,
    @SerialName("duration_ms") val durationMs: Long = 0,
    val message: String? = null,
    val lang: String? = null,
)

/** Non-fatal `error` frame from `WSS GET /control/danger/terminal/ws`. */
@Serializable
data class TerminalErrorFrame(
    val message: String = "",
    val code: String? = null,
    val lang: String? = null,
)

/** Response `data` of `POST /control/danger/terminal/exec`. */
@Serializable
data class TerminalExecData(
    val stdout: String = "",
    val stderr: String = "",
    @SerialName("exit_code") val exitCode: Int? = null,
    @SerialName("timed_out") val timedOut: Boolean = false,
    val truncated: Boolean = false,
    @SerialName("duration_ms") val durationMs: Long = 0,
)
