// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.repo

import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.LogStatusData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.model.WhoamiData
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.LogWarningStore
import com.dntof.slconsole.data.remote.ServerRestartStore
import com.dntof.slconsole.data.remote.SlHttpClient
import com.dntof.slconsole.data.remote.WsControlClient
import com.dntof.slconsole.data.remote.tls.TransportFailure
import com.dntof.slconsole.data.remote.tls.TransportSession
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.dntof.slconsole.R
import com.dntof.slconsole.util.appString

/**
 * 控制操作仓库:按服务器配置把 /control/ 开头的控制调用路由到 HTTP 或 WS 通道,
 * 并管理 WS 客户端(控制调用与事件订阅共用同一条连接)。
 */
object ControlRepository {

    sealed interface ControlOutcome {
        /** data 为原始 JsonElement:举报列表等端点返回的是裸数组,不能假定总是对象。 */
        data class Success(val message: String?, val data: JsonElement?) : ControlOutcome
        data class Failure(
            val message: String,
            val transportHint: String? = null,
            val status: Int = 0,
            val code: String? = null,
            val tls: TransportFailure? = null,
            val fromHandshake: Boolean = false,
            val errorData: JsonObject? = null,
        ) : ControlOutcome
    }

    sealed interface ProbeResult<out T> {
        data class Success<T>(val data: T) : ProbeResult<T>
        data class Failure(val error: DangerZoneError) : ProbeResult<Nothing>
    }

    data class DangerProbeBundle(
        val whoami: ProbeResult<WhoamiData>,
        val dangerStatus: ProbeResult<DangerStatusData>,
    )

    private val http = SlHttpClient()
    private val wsClients = LinkedHashMap<String, WsControlClient>()
    private val dangerWsClients = LinkedHashMap<String, WsControlClient>()

    suspend fun call(
        server: ServerConfig,
        path: String,
        body: JsonObject = JsonObject(emptyMap()),
    ): ControlOutcome {
        if (!server.hasControl) {
            return ControlOutcome.Failure(appString(R.string.control_repository_no_api_key_configured_control))
        }
        return when (server.controlTransport) {
            "ws" -> callOverWs(server, path, body)
            else -> callOverHttp(server, path, body)
        }
    }

    private suspend fun callOverHttp(
        server: ServerConfig,
        path: String,
        body: JsonObject,
        credentialOverride: String? = null,
        useCache: Boolean = true,
    ): ControlOutcome {
        return when (val result = http.postControl(server, path, body, credentialOverride = credentialOverride, useCache = useCache)) {
            is SlHttpClient.HttpResult.Success -> ControlOutcome.Success(
                message = (result.body["message"] as? JsonPrimitive)?.content,
                data = result.body["data"],
            )
            is SlHttpClient.HttpResult.Failure -> ControlOutcome.Failure(
                message = if (result.transportHint == "ws") {
                    appString(R.string.control_repository_server_requires_ws_control_channel)
                } else {
                    result.message
                },
                transportHint = result.transportHint,
                status = result.status,
                code = result.code,
                tls = result.tls,
                errorData = result.errorData,
            )
        }
    }

    private suspend fun callOverWs(server: ServerConfig, path: String, body: JsonObject): ControlOutcome {
        return callOnWsClient(eventsClient(server), path, body)
    }

    private suspend fun callOnWsClient(
        ws: WsControlClient,
        path: String,
        body: JsonObject,
        timeoutMs: Long = 30_000L,
    ): ControlOutcome {
        return when (val result = ws.call(path, body, timeoutMs = timeoutMs)) {
            is WsControlClient.CallResult.Success -> {
                // WS result.data = 服务端完整响应体 {success, message, data: {...}},
                // 与 HTTP 信封不同,需解包内层 data 才能与 HTTP 路径行为一致(Web 端 hub.ts 同做法)
                val bodyObj = result.data
                if (bodyObj != null && bodyObj["success"] != null && bodyObj["data"] != null) {
                    ControlOutcome.Success(
                        message = (bodyObj["message"] as? JsonPrimitive)?.content,
                        data = bodyObj["data"],
                    )
                } else {
                    ControlOutcome.Success(result.message, result.data)
                }
            }
            is WsControlClient.CallResult.Failure -> {
                // 握手失败和某一次 call 的 403 不是一回事。call 的 403 要留给界面提示 endpoints_override。
                if (result.fromHandshake) {
                    ControlOutcome.Failure(
                        message = when {
                            result.tls != null -> result.tls.message
                            result.status == 404 -> appString(R.string.control_repository_server_hasnt_enabled_ws_control)
                            result.status == 401 || result.status == 403 -> appString(R.string.control_repository_api_key_check_failed_http, result.status)
                            else -> result.message
                        },
                        status = result.status,
                        code = result.code,
                        tls = result.tls,
                        fromHandshake = true,
                        errorData = result.errorData,
                    )
                } else {
                    ControlOutcome.Failure(
                        message = result.message,
                        status = result.status,
                        code = result.code,
                        tls = result.tls,
                        errorData = result.errorData,
                    )
                }
            }
        }
    }

    /**
     * Fetches POST /control/logs/status (via HTTP or WS per server transport) and updates [LogWarningStore].
     * Any 404 (older plugin) or error silently clears/hides the warning banner for this server.
     */
    suspend fun refreshLogStatus(server: ServerConfig): LogStatusData? {
        if (!server.hasControl) {
            LogWarningStore.clear(server.id)
            return null
        }
        return when (val outcome = call(server, "/control/logs/status", JsonObject(emptyMap()))) {
            is ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(LogStatusData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) {
                    LogWarningStore.update(server.id, parsed)
                } else {
                    LogWarningStore.clear(server.id)
                }
                parsed
            }
            is ControlOutcome.Failure -> {
                LogWarningStore.clear(server.id)
                null
            }
        }
    }

    /** Calls POST /control/whoami using either [apiKeyOverride] (e.g., root key) or the server's normal API key. */
    suspend fun whoami(server: ServerConfig, apiKeyOverride: String? = null): ProbeResult<WhoamiData> =
        probeSingle(server, "/control/whoami", WhoamiData.serializer(), apiKeyOverride)

    /** Calls POST /control/danger/status using either [apiKeyOverride] (e.g., root key) or the server's normal API key. */
    suspend fun dangerStatus(server: ServerConfig, apiKeyOverride: String? = null): ProbeResult<DangerStatusData> =
        probeSingle(server, "/control/danger/status", DangerStatusData.serializer(), apiKeyOverride)

    /**
     * Runs both /control/whoami and /control/danger/status using the supplied [rootKey].
     * Never stores or reuses [rootKey] in normal control connections.
     */
    suspend fun probeDangerZone(server: ServerConfig, rootKey: String): DangerProbeBundle {
        if (rootKey.isBlank()) {
            val missing = ProbeResult.Failure(
                DangerZoneError.Other(appString(R.string.danger_zone_root_key_missing)),
            )
            return DangerProbeBundle(missing, missing)
        }
        if (server.controlTransport == "ws") {
            val ws = WsControlClient(server.copy(apiKey = rootKey), publishLogWarnings = false)
            ws.start()
            return try {
                val whoamiResult = decodeProbe(
                    callOnWsClient(ws, "/control/whoami", JsonObject(emptyMap())),
                    WhoamiData.serializer(),
                )
                val statusResult = if (whoamiResult is ProbeResult.Failure && isTlsFailure(whoamiResult.error)) {
                    whoamiResult
                } else {
                    decodeProbe(
                        callOnWsClient(ws, "/control/danger/status", JsonObject(emptyMap())),
                        DangerStatusData.serializer(),
                    )
                }
                DangerProbeBundle(whoamiResult, statusResult)
            } finally {
                ws.stop()
            }
        }
        val whoamiResult = decodeProbe(
            callOverHttp(server, "/control/whoami", JsonObject(emptyMap()), credentialOverride = rootKey, useCache = false),
            WhoamiData.serializer(),
        )
        val statusResult = if (whoamiResult is ProbeResult.Failure && isTlsFailure(whoamiResult.error)) {
            whoamiResult
        } else {
            decodeProbe(
                callOverHttp(server, "/control/danger/status", JsonObject(emptyMap()), credentialOverride = rootKey, useCache = false),
                DangerStatusData.serializer(),
            )
        }
        return DangerProbeBundle(whoamiResult, statusResult)
    }

    private suspend fun <T> probeSingle(
        server: ServerConfig,
        path: String,
        serializer: KSerializer<T>,
        apiKeyOverride: String?,
    ): ProbeResult<T> {
        val key = apiKeyOverride ?: server.apiKey
        if (key.isBlank()) {
            return ProbeResult.Failure(
                DangerZoneError.Other(appString(R.string.control_repository_no_api_key_configured_control)),
            )
        }
        val outcome = if (server.controlTransport == "ws") {
            if (apiKeyOverride != null && apiKeyOverride != server.apiKey) {
                val ws = WsControlClient(server.copy(apiKey = apiKeyOverride), publishLogWarnings = false)
                ws.start()
                try {
                    callOnWsClient(ws, path, JsonObject(emptyMap()))
                } finally {
                    ws.stop()
                }
            } else {
                callOverWs(server, path, JsonObject(emptyMap()))
            }
        } else {
            callOverHttp(
                server,
                path,
                JsonObject(emptyMap()),
                credentialOverride = key,
                useCache = apiKeyOverride == null,
            )
        }
        return decodeProbe(outcome, serializer)
    }

    private fun <T> decodeProbe(outcome: ControlOutcome, serializer: KSerializer<T>): ProbeResult<T> = when (outcome) {
        is ControlOutcome.Success -> {
            val decoded = outcome.data?.let {
                runCatching { AppJson.json.decodeFromJsonElement(serializer, it) }.getOrNull()
            }
            if (decoded != null) {
                ProbeResult.Success(decoded)
            } else {
                ProbeResult.Failure(
                    DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)),
                )
            }
        }
        is ControlOutcome.Failure -> ProbeResult.Failure(DangerZoneError.fromControlFailure(outcome))
    }

    private fun isTlsFailure(error: DangerZoneError): Boolean =
        error is DangerZoneError.TlsPinFailed || error is DangerZoneError.TlsError

    /**
     * Calls a `/control/danger/ *` endpoint with the supplied [rootKey], routed over HTTP or WS
     * per [server.controlTransport]. Root WS connections are strictly isolated from normal [wsClients].
     */
    suspend fun dangerCall(
        server: ServerConfig,
        rootKey: String,
        path: String,
        body: JsonObject = JsonObject(emptyMap()),
        timeoutMs: Long = 30_000L,
    ): ControlOutcome {
        if (rootKey.isBlank()) {
            return ControlOutcome.Failure(appString(R.string.danger_zone_root_key_missing))
        }
        return if (server.controlTransport == "ws") {
            val ws = dangerWsClient(server, rootKey)
            callOnWsClient(ws, path, body, timeoutMs = timeoutMs)
        } else {
            callOverHttp(server, path, body, credentialOverride = rootKey, useCache = false)
        }
    }

    @Synchronized
    private fun dangerWsClient(server: ServerConfig, rootKey: String): WsControlClient {
        val rootConfig = server.copy(apiKey = rootKey)
        val existing = dangerWsClients[server.id]
        if (existing != null && existing.sameEndpoint(rootConfig)) return existing
        existing?.stop()
        val client = WsControlClient(rootConfig, publishLogWarnings = false)
        dangerWsClients[server.id] = client
        client.start()
        return client
    }

    @Synchronized
    fun closeDangerClients(serverId: String? = null) {
        if (serverId == null) {
            dangerWsClients.values.forEach { it.stop() }
            dangerWsClients.clear()
        } else {
            dangerWsClients.remove(serverId)?.stop()
        }
    }

    /** 获取(或创建并启动)某服务器的 WS 客户端。指纹或加密锁变了就换一条连接。 */
    @Synchronized
    fun eventsClient(server: ServerConfig): WsControlClient {
        val existing = wsClients[server.id]
        if (existing != null && existing.sameEndpoint(server)) return existing
        existing?.stop()
        val client = WsControlClient(server)
        wsClients[server.id] = client
        client.start()
        return client
    }

    /** 服务器配置变更或删除时,丢弃旧客户端。 */
    @Synchronized
    fun closeServer(serverId: String) {
        wsClients.remove(serverId)?.stop()
        dangerWsClients.remove(serverId)?.stop()
        TransportSession.invalidate(serverId)
        LogWarningStore.clear(serverId)
        ServerRestartStore.dismiss(serverId)
    }

    /** 只保留列表内的服务器客户端,其余停止并移除。 */
    @Synchronized
    fun retainOnly(keepIds: Set<String>) {
        val stale = wsClients.keys.filterNot { it in keepIds }
        stale.forEach { id -> wsClients.remove(id)?.stop() }
        val staleDanger = dangerWsClients.keys.filterNot { it in keepIds }
        staleDanger.forEach { id -> dangerWsClients.remove(id)?.stop() }
        LogWarningStore.retainOnly(keepIds)
        ServerRestartStore.retainOnly(keepIds)
    }

    @Synchronized
    fun closeAll() {
        wsClients.values.forEach { it.stop() }
        wsClients.clear()
        dangerWsClients.values.forEach { it.stop() }
        dangerWsClients.clear()
        LogWarningStore.reset()
        ServerRestartStore.reset()
    }
}
