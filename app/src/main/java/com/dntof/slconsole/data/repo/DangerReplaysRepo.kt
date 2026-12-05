// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.repo

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.ReplayFrame
import com.dntof.slconsole.data.model.ReplayFramesData
import com.dntof.slconsole.data.model.ReplayListData
import com.dntof.slconsole.data.model.ReplayMapData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.remote.DangerZoneError
import com.dntof.slconsole.data.remote.ReplayEngine
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.coroutines.coroutineContext

/**
 * Danger-zone Round Movement Replays [beta] repository (SLDataAPI 2.6.4 sections 4.5–4.7).
 */
object DangerReplaysRepo {

    sealed interface Result<out T> {
        data class Ok<T>(val data: T) : Result<T>
        data class Failed(val error: DangerZoneError) : Result<Nothing>
    }

    data class PagedFramesSummary(
        val frames: List<ReplayFrame>,
        val tickMs: Int,
        val pagesLoaded: Int,
        val truncatedByClientCap: Boolean,
        val nextFromMs: Long?,
    )

    suspend fun list(
        server: ServerConfig,
        rootKey: String,
        limit: Int = 50,
    ): Result<ReplayListData> {
        val body = buildJsonObject { put("limit", limit.coerceIn(1, 200)) }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/replays/list", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(ReplayListData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    suspend fun map(
        server: ServerConfig,
        rootKey: String,
        id: String,
    ): Result<ReplayMapData> {
        val body = buildJsonObject { put("id", id) }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/replays/map", body)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(ReplayMapData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    suspend fun frames(
        server: ServerConfig,
        rootKey: String,
        id: String,
        fromMs: Long = 0L,
        toMs: Long? = null,
        maxFrames: Int = ReplayEngine.DEFAULT_MAX_FRAMES,
        serverMaxFrames: Int = 0,
    ): Result<ReplayFramesData> {
        val body = buildJsonObject {
            put("id", id)
            put("from_ms", fromMs.coerceAtLeast(0L))
            if (toMs != null) put("to_ms", toMs.coerceAtLeast(fromMs.coerceAtLeast(0L)))
            put("max_frames", ReplayEngine.clampMaxFrames(maxFrames, serverMaxFrames))
        }
        return when (val outcome = ControlRepository.dangerCall(server, rootKey, "/control/danger/replays/frames", body, timeoutMs = 45_000L)) {
            is ControlRepository.ControlOutcome.Success -> {
                val parsed = outcome.data?.let {
                    runCatching { AppJson.json.decodeFromJsonElement(ReplayFramesData.serializer(), it) }.getOrNull()
                }
                if (parsed != null) Result.Ok(parsed)
                else Result.Failed(DangerZoneError.Other(appString(R.string.monitor_engine_failed_parse_status_data_plugin)))
            }
            is ControlRepository.ControlOutcome.Failure -> Result.Failed(DangerZoneError.fromControlFailure(outcome))
        }
    }

    /**
     * Pages through `POST /control/danger/replays/frames` using `next_from_ms` while `truncated_window`
     * is true (section 4.6), invoking [onPage] after each page so UI can start playback immediately.
     */
    suspend fun loadFramesPaged(
        server: ServerConfig,
        rootKey: String,
        id: String,
        fromMs: Long = 0L,
        toMs: Long? = null,
        pageSize: Int = ReplayEngine.DEFAULT_MAX_FRAMES,
        serverMaxFrames: Int = 0,
        maxPages: Int = 30,
        onPage: (accumulated: List<ReplayFrame>, pagesLoaded: Int, hasMore: Boolean) -> Unit = { _, _, _ -> },
    ): Result<PagedFramesSummary> {
        // Over WS control channel (256 KiB frame cap), request smaller pages (~600 frames/page) so each JSON response fits.
        val isWs = server.controlTransport == "ws"
        val effectivePageSize = if (isWs) minOf(pageSize, 600) else pageSize
        val all = ArrayList<ReplayFrame>()
        var cursor = fromMs.coerceAtLeast(0L)
        var pages = 0
        var tickMs = 200
        var lastNext: Long? = null

        while (pages < maxPages) {
            coroutineContext.ensureActive()
            when (val res = frames(server, rootKey, id, cursor, toMs, effectivePageSize, serverMaxFrames)) {
                is Result.Failed -> return res
                is Result.Ok -> {
                    pages++
                    if (res.data.header.tickMs > 0) tickMs = res.data.header.tickMs
                    all.addAll(res.data.frames)
                    val next = res.data.nextFromMs
                    lastNext = next
                    val hasMore = res.data.truncatedWindow && next != null && next > cursor
                    onPage(all.toList(), pages, hasMore)
                    if (!hasMore || next == null) {
                        return Result.Ok(
                            PagedFramesSummary(
                                frames = all,
                                tickMs = tickMs,
                                pagesLoaded = pages,
                                truncatedByClientCap = false,
                                nextFromMs = null,
                            ),
                        )
                    }
                    cursor = next
                }
            }
        }
        return Result.Ok(
            PagedFramesSummary(
                frames = all,
                tickMs = tickMs,
                pagesLoaded = pages,
                truncatedByClientCap = true,
                nextFromMs = lastNext,
            ),
        )
    }
}
