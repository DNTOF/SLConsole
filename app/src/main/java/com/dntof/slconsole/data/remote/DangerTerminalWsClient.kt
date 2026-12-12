// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.HostAddress
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.model.TerminalExecData
import com.dntof.slconsole.data.model.TerminalExitFrame
import com.dntof.slconsole.data.model.TerminalHelloFrame
import com.dntof.slconsole.data.remote.tls.HelloTlsCheck
import com.dntof.slconsole.data.remote.tls.TlsClients
import com.dntof.slconsole.data.remote.tls.TlsEvents
import com.dntof.slconsole.data.remote.tls.TlsHandshakePolicy
import com.dntof.slconsole.data.remote.tls.TlsMessages
import com.dntof.slconsole.data.remote.tls.TransportFailure
import com.dntof.slconsole.data.remote.tls.TransportStatus
import com.dntof.slconsole.data.remote.tls.shortMessage
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicInteger

/**
 * Interactive WebSocket terminal client for `WSS GET /control/danger/terminal/ws`
 * per `terminal-websocket.md`. Strictly uses SLDataAPI native TLS (never plaintext `ws://`)
 * and root API key in the `Authorization` header.
 */
class DangerTerminalWsClient(
    private val server: ServerConfig,
    private val rootKey: String,
) {
    enum class State { IDLE, CONNECTING, CONNECTED, EXITED, ERROR }

    enum class LineKind { STDIN, STDOUT, STDERR, SYSTEM }

    data class TerminalChunk(
        val id: Long,
        val kind: LineKind,
        val text: String,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private val gen = AtomicInteger(0)
    private var chunkSeq: Long = 0L

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _hello = MutableStateFlow<TerminalHelloFrame?>(null)
    val hello: StateFlow<TerminalHelloFrame?> = _hello.asStateFlow()

    private val _lastExit = MutableStateFlow<TerminalExitFrame?>(null)
    val lastExit: StateFlow<TerminalExitFrame?> = _lastExit.asStateFlow()

    private val _statusText = MutableStateFlow(appString(R.string.danger_terminal_state_disconnected))
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _chunks = MutableStateFlow<List<TerminalChunk>>(emptyList())
    val chunks: StateFlow<List<TerminalChunk>> = _chunks.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun connect() {
        if (rootKey.isBlank()) {
            _state.value = State.ERROR
            _error.value = appString(R.string.danger_zone_root_key_missing)
            return
        }
        HostAddress.problem(server.host)?.let { problem ->
            _state.value = State.ERROR
            _error.value = problem
            return
        }

        val myGen = gen.incrementAndGet()
        heartbeatJob?.cancel()
        val prev = webSocket
        webSocket = null
        runCatching { prev?.cancel() }

        _hello.value = null
        _lastExit.value = null
        _error.value = null
        _state.value = State.CONNECTING
        _statusText.value = appString(R.string.common_connecting)

        val safeCredential = RootKeyValidator.sanitize(rootKey)
        val url = "wss://${server.host}:${server.port}/control/danger/terminal/ws"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $safeCredential")
            .build()

        webSocket = TlsClients.ws(server.certFingerprint, secure = true)
            .newWebSocket(request, listener(myGen))
    }

    fun sendLine(line: String): Boolean {
        val ws = webSocket ?: return false
        if (_state.value != State.CONNECTED) return false
        // Server does not echo stdin per terminal-websocket.md; add a local echo line.
        appendChunk(LineKind.STDIN, "> $line\n")
        return ws.send(TerminalProtocol.buildInputLineFrame(line))
    }

    fun sendEof(): Boolean {
        val ws = webSocket ?: return false
        if (_state.value != State.CONNECTED) return false
        appendChunk(LineKind.SYSTEM, appString(R.string.danger_terminal_sent_eof) + "\n")
        return ws.send(TerminalProtocol.buildEofFrame())
    }

    fun closeSession() {
        val ws = webSocket
        if (ws != null && _state.value == State.CONNECTED) {
            runCatching { ws.send(TerminalProtocol.buildCloseFrame()) }
        } else {
            disconnect()
        }
    }

    fun clearOutput() {
        _chunks.value = emptyList()
    }

    fun disconnect() {
        gen.incrementAndGet()
        heartbeatJob?.cancel()
        heartbeatJob = null
        val ws = webSocket
        webSocket = null
        runCatching { ws?.close(TerminalProtocol.CLOSE_NORMAL, "client_closed") }
        if (_state.value == State.CONNECTING || _state.value == State.CONNECTED) {
            _state.value = State.IDLE
            _statusText.value = appString(R.string.danger_terminal_state_disconnected)
        }
    }

    fun release() {
        disconnect()
        scope.cancel()
    }

    private fun listener(myGen: Int) = object : WebSocketListener() {
        private fun active(): Boolean = myGen == gen.get()

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!active()) return
            TlsEvents.mark(server.id)
            TransportStatus.onEncrypted(server.id)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!active()) return
            when (val frame = TerminalProtocol.parseServerFrame(text)) {
                is TerminalProtocol.ServerFrame.Hello -> {
                    val verdict = HelloTlsCheck.check(true, frame.raw, server.certFingerprint)
                    if (!verdict.ok) {
                        val msg = verdict.message ?: TlsMessages.helloTlsMismatch()
                        _error.value = msg
                        _state.value = State.ERROR
                        _statusText.value = msg
                        runCatching { webSocket.cancel() }
                        return
                    }
                    _hello.value = frame.frame
                    _state.value = State.CONNECTED
                    _statusText.value = appString(
                        R.string.danger_terminal_state_connected_shell,
                        frame.frame.shell.ifBlank { TerminalProtocol.DEFAULT_SHELL },
                    )
                    appendChunk(
                        LineKind.SYSTEM,
                        appString(
                            R.string.danger_terminal_connected_banner,
                            frame.frame.shell.ifBlank { TerminalProtocol.DEFAULT_SHELL },
                            frame.frame.sessionId.take(12),
                        ) + "\n",
                    )
                    startHeartbeat(myGen, webSocket)
                }
                is TerminalProtocol.ServerFrame.Output -> {
                    val kind = if (frame.frame.isStderr) LineKind.STDERR else LineKind.STDOUT
                    if (frame.frame.data.isNotEmpty()) {
                        appendChunk(kind, frame.frame.data)
                    }
                    if (frame.frame.truncated) {
                        appendChunk(LineKind.SYSTEM, "\n" + appString(R.string.danger_terminal_output_truncated_notice) + "\n")
                    }
                }
                is TerminalProtocol.ServerFrame.Exit -> {
                    heartbeatJob?.cancel()
                    _lastExit.value = frame.frame
                    _state.value = State.EXITED
                    val reasonText = TerminalProtocol.describeClose(null, frame.frame.reason)
                    val summary = if (frame.frame.exitCode != null) {
                        appString(R.string.danger_terminal_exited_with_code, frame.frame.exitCode, reasonText)
                    } else {
                        appString(R.string.danger_terminal_exited_reason, reasonText)
                    }
                    _statusText.value = summary
                    appendChunk(LineKind.SYSTEM, "\n[$summary]\n")
                }
                is TerminalProtocol.ServerFrame.Error -> {
                    val detail = frame.frame.message.ifBlank { frame.frame.code.orEmpty() }
                    appendChunk(LineKind.STDERR, "\n[error] $detail\n")
                }
                TerminalProtocol.ServerFrame.Pong,
                is TerminalProtocol.ServerFrame.Unknown,
                null,
                -> Unit
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!active()) return
            heartbeatJob?.cancel()
            if (_state.value != State.EXITED) {
                val desc = TerminalProtocol.describeClose(code, reason.takeIf { it.isNotBlank() })
                _state.value = State.EXITED
                _statusText.value = desc
                appendChunk(LineKind.SYSTEM, "\n[$desc ($code)]\n")
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!active()) return
            heartbeatJob?.cancel()
            val status = response?.code ?: 0
            if (status > 0) {
                val bodyText = runCatching { response?.body?.string().orEmpty() }.getOrDefault("")
                val obj = runCatching { AppJson.json.parseToJsonElement(bodyText) }.getOrNull() as? JsonObject
                val dataObj = obj?.get("data") as? JsonObject
                val code = (dataObj?.get("code") as? JsonPrimitive)?.content
                    ?: (obj?.get("code") as? JsonPrimitive)?.content
                val msg = (obj?.get("message") as? JsonPrimitive)?.content ?: "HTTP $status"
                val dzErr = DangerZoneError.from(status, code, msg, null, errorData = dataObj)
                _error.value = dzErr.userMessage()
                _state.value = State.ERROR
                _statusText.value = dzErr.userMessage()
                return
            }

            // Native TLS required: never downgrade to plaintext.
            val decision = TlsHandshakePolicy.onTlsFailure(t, tlsSeen = true, allowPlaintextFallback = false)
            val errMsg = when (decision) {
                is TlsHandshakePolicy.Decision.Stop -> {
                    when (val f = decision.failure) {
                        is TransportFailure.Tofu -> TransportStatus.onTofu(server.id, f.fingerprint)
                        is TransportFailure.Mismatch -> TransportStatus.onMismatch(server.id, f.pinned, f.presented)
                        else -> Unit
                    }
                    DangerZoneError.from(0, null, decision.failure.message, decision.failure).userMessage()
                }
                else -> TlsMessages.other(t.shortMessage())
            }
            _error.value = errMsg
            _state.value = State.ERROR
            _statusText.value = errMsg
        }
    }

    private fun startHeartbeat(myGen: Int, ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && myGen == gen.get() && _state.value == State.CONNECTED) {
                delay(HEARTBEAT_MS)
                if (myGen == gen.get() && _state.value == State.CONNECTED) {
                    ws.send(TerminalProtocol.buildPingFrame())
                }
            }
        }
    }

    private fun appendChunk(kind: LineKind, text: String) {
        val nextId = ++chunkSeq
        val current = _chunks.value
        val updated = (current + TerminalChunk(nextId, kind, text)).takeLast(MAX_CHUNKS)
        _chunks.value = updated
    }

    companion object {
        private const val HEARTBEAT_MS = 25_000L
        private const val MAX_CHUNKS = 500

        /** One-shot `POST /control/danger/terminal/exec` helper. */
        suspend fun execOnce(
            server: ServerConfig,
            rootKey: String,
            command: String,
            timeoutSeconds: Int = 15,
        ): Result<TerminalExecData> {
            val body = buildJsonObject {
                put("command", command)
                put("timeout_seconds", timeoutSeconds.coerceIn(1, 300))
            }
            return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/terminal/exec", body, timeoutMs = 60_000L)) {
                is ControlRepository.ControlOutcome.Success -> {
                    val parsed = outcome.data?.let {
                        runCatching { AppJson.json.decodeFromJsonElement(TerminalExecData.serializer(), it) }.getOrNull()
                    }
                    if (parsed != null) Result.success(parsed)
                    else Result.failure(IllegalStateException(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
                }
                is ControlRepository.ControlOutcome.Failure -> {
                    Result.failure(DangerStreamException(DangerZoneError.fromControlFailure(outcome)))
                }
            }
        }
    }
}
