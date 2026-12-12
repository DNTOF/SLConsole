// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.remote.AppJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HelloAndActionsTest {
    init {
        TestStrings.install()
    }

    @Test
    fun helloBeta_readsBothFlags() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","version":"2.6.1","beta":["adapted_actions","file_chunks"]}""",
        ) as kotlinx.serialization.json.JsonObject
        val beta = ControlBeta.fromHello(hello)
        assertTrue(beta.adaptedActions)
        assertTrue(beta.fileChunks)
    }

    @Test
    fun helloBeta_missingOrEmpty_isOff() {
        val old = AppJson.json.parseToJsonElement(
            """{"type":"hello","version":"2.6.0"}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(ControlBeta.None, ControlBeta.fromHello(old))

        val empty = AppJson.json.parseToJsonElement(
            """{"type":"hello","version":"2.6.1","beta":[]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertFalse(ControlBeta.fromHello(empty).adaptedActions)
        assertFalse(ControlBeta.fromHello(empty).fileChunks)
    }

    @Test
    fun helloBeta_acceptsObjectForm() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","beta":{"adapted_actions":true,"file_chunks":false}}""",
        ) as kotlinx.serialization.json.JsonObject
        val beta = ControlBeta.fromHello(hello)
        assertTrue(beta.adaptedActions)
        assertFalse(beta.fileChunks)
    }

    @Test
    fun helloFeatures_readsGaWireNames() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","version":"2.6.4","features":["adapted_actions","file_chunks","round_replay"]}""",
        ) as kotlinx.serialization.json.JsonObject
        val features = ControlBeta.fromHello(hello)
        assertTrue(features.adaptedActions)
        assertTrue(features.fileChunks)
        assertTrue(features.roundReplay)
        assertEquals(
            setOf("adapted_actions", "file_chunks", "round_replay"),
            features.features,
        )
    }

    @Test
    fun helloFeatures_acceptsConfigKeyAliases() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","features":["adapted_plugin_actions","file_root_ws","round_replay"]}""",
        ) as kotlinx.serialization.json.JsonObject
        val features = ControlBeta.fromHello(hello)
        assertTrue(features.adaptedActions)
        assertTrue(features.fileChunks)
        assertTrue(features.roundReplay)
    }

    @Test
    fun helloFeatures_presentEmpty_doesNotFallBackToBeta() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","features":[],"beta":["adapted_actions","file_chunks","round_replay"]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(ControlBeta.None, ControlBeta.fromHello(hello))
    }

    @Test
    fun helloFeatures_preferredOverBeta() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","features":["round_replay"],"beta":["adapted_actions","file_chunks"]}""",
        ) as kotlinx.serialization.json.JsonObject
        val features = ControlBeta.fromHello(hello)
        assertFalse(features.adaptedActions)
        assertFalse(features.fileChunks)
        assertTrue(features.roundReplay)
    }

    @Test
    fun helloBeta_stillReadWhenFeaturesMissing() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","version":"2.6.1","beta":["round_replay"]}""",
        ) as kotlinx.serialization.json.JsonObject
        val features = ControlBeta.fromHello(hello)
        assertTrue(features.roundReplay)
        assertFalse(features.adaptedActions)
    }

    @Test
    fun helloFeatures_objectForm() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","features":{"adapted_plugin_actions":true,"file_root_ws":false,"round_replay":true}}""",
        ) as kotlinx.serialization.json.JsonObject
        val features = ControlBeta.fromHello(hello)
        assertTrue(features.adaptedActions)
        assertFalse(features.fileChunks)
        assertTrue(features.roundReplay)
    }

    @Test
    fun helloBeta_ignoresUnknownNames() {
        val hello = AppJson.json.parseToJsonElement(
            """{"type":"hello","beta":["file_chunks","something_else"]}""",
        ) as kotlinx.serialization.json.JsonObject
        val beta = ControlBeta.fromHello(hello)
        assertFalse(beta.adaptedActions)
        assertTrue(beta.fileChunks)
    }

    @Test
    fun adaptedPlugin_parsesActionNames() {
        val plugin = AppJson.json.decodeFromString(
            AdaptedPlugin.serializer(),
            """{"id":"dntof.sample_adapted","name":"Sample","actions":["echo","bump"]}""",
        )
        assertEquals(listOf("echo", "bump"), plugin.actions)
    }

    @Test
    fun adaptedPlugin_withoutActions_staysEmpty() {
        val plugin = AppJson.json.decodeFromString(
            AdaptedPlugin.serializer(),
            """{"id":"dntof.sl_player","name":"SLPlayer","routes":["status"]}""",
        )
        assertTrue(plugin.actions.isEmpty())
        assertEquals(listOf("status"), plugin.routes)
    }
}
