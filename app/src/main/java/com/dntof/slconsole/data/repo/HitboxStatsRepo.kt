// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.repo

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.HitboxStatsSnapshot
import com.dntof.slconsole.data.model.HitboxStatsPaths
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.AppJson
import com.dntof.slconsole.data.remote.SlHttpClient
import com.dntof.slconsole.util.appString

/**
 * Read-only `GET /get_hitbox_stats` (same verify-token auth as `/get_sl_data`).
 * HTTP 404 means an older server that does not have the endpoint.
 */
object HitboxStatsRepo {
    private val http = SlHttpClient()

    sealed interface Result {
        data class Ready(val snapshot: HitboxStatsSnapshot) : Result
        data object Unsupported : Result
        data class Failed(val message: String, val status: Int) : Result
    }

    suspend fun load(
        server: ServerConfig,
        playerId: Int? = null,
        userId: String? = null,
        recent: Boolean = false,
    ): Result {
        val path = HitboxStatsPaths.path(playerId, userId, recent)
        return when (val result = http.getData(server, path, useCache = false)) {
            is SlHttpClient.HttpResult.Success -> {
                val snapshot = runCatching {
                    AppJson.json.decodeFromJsonElement(HitboxStatsSnapshot.serializer(), result.body)
                }.getOrNull()
                if (snapshot == null) {
                    Result.Failed(appString(R.string.hitbox_parse_failed), 200)
                } else {
                    Result.Ready(snapshot)
                }
            }
            is SlHttpClient.HttpResult.Failure ->
                if (result.status == 404) Result.Unsupported
                else Result.Failed(result.message, result.status)
        }
    }
}
