// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * 控制 WS `hello.features` 里列出的正式扩展能力（SLDataAPI 2.6.4 Profundis）。
 *
 * 线上数组取值以 `WsControlService.EnabledFeatures()` 为准：
 * `adapted_actions`、`file_chunks`、`round_replay`。
 * 同时接受配置键别名 `adapted_plugin_actions`、`file_root_ws`，避免握手文案和 config.yml 键名不一致时界面关不上。
 * `features` 缺失时才回退读取旧预览版的 `hello.beta`；`features` 存在但为空则不再看 `beta`。
 * 2.6.0 两个字段都没有，按未开启处理。
 */
data class ControlBeta(
    val features: Set<String> = emptySet(),
) {
    val adaptedActions: Boolean get() = features.any { it in ADAPTED_NAMES }
    val fileChunks: Boolean get() = features.any { it in FILE_NAMES }
    val roundReplay: Boolean get() = features.any { it in REPLAY_NAMES }

    companion object {
        /** Wire name emitted when `adapted_plugin_actions` is on. */
        const val ADAPTED_ACTIONS = "adapted_actions"

        /** Config-key alias accepted in `hello.features`. */
        const val ADAPTED_PLUGIN_ACTIONS = "adapted_plugin_actions"

        /** Wire name emitted when `file_root_ws` is on. */
        const val FILE_CHUNKS = "file_chunks"

        /** Config-key alias accepted in `hello.features`. */
        const val FILE_ROOT_WS = "file_root_ws"

        const val ROUND_REPLAY = "round_replay"

        private val ADAPTED_NAMES = setOf(ADAPTED_ACTIONS, ADAPTED_PLUGIN_ACTIONS)
        private val FILE_NAMES = setOf(FILE_CHUNKS, FILE_ROOT_WS)
        private val REPLAY_NAMES = setOf(ROUND_REPLAY)

        val None = ControlBeta()

        fun fromHello(message: JsonObject): ControlBeta {
            val fromFeatures = readNames(message["features"])
            val names = fromFeatures ?: readNames(message["beta"]) ?: emptyList()
            return if (names.isEmpty()) None else ControlBeta(names.toSet())
        }

        /**
         * `null` means the field is absent, so the caller may fall back.
         * An empty array is present and means every listed feature is off.
         */
        private fun readNames(node: JsonElement?): List<String>? = when (node) {
            null, is JsonNull -> null
            is JsonArray -> node.mapNotNull { element ->
                val primitive = element as? JsonPrimitive ?: return@mapNotNull null
                primitive.content.takeIf { primitive.isString && it.isNotBlank() }
            }
            is JsonObject -> node.filterValues { (it as? JsonPrimitive)?.booleanOrNull == true }.keys.toList()
            else -> emptyList()
        }
    }
}
