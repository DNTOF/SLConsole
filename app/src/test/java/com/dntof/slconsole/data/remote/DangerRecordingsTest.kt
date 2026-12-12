// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.TestStrings
import com.dntof.slconsole.data.model.DangerStatusData
import com.dntof.slconsole.data.model.RecordingChunkData
import com.dntof.slconsole.data.model.RecordingListData
import com.dntof.slconsole.data.model.RecordingSummary
import com.dntof.slconsole.data.model.RecordingTimelineData
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.tls.CertFingerprint
import com.dntof.slconsole.data.remote.tls.TlsEvents
import com.dntof.slconsole.data.remote.tls.TransportSession
import com.dntof.slconsole.data.remote.tls.TransportStatus
import com.dntof.slconsole.util.appString
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.net.ssl.SSLSocketFactory

class DangerRecordingsTest {
    init {
        TestStrings.install()
    }

    @After
    fun tearDown() {
        TransportSession.reset()
        TransportStatus.reset()
        TlsEvents.reset()
    }

    @Test
    fun dangerStatus_parsesAll264FlagsAndLimits() {
        val raw = """
            {
              "enabled": true,
              "files_enabled": true,
              "terminal_enabled": true,
              "recordings_enabled": true,
              "plugins_enabled": true,
              "replays_enabled": true,
              "replay_recording_enabled": true,
              "native_tls": true,
              "root_key_exists": true,
              "caller_is_root": true,
              "limits": {
                "whole_file_bytes": 1048576,
                "chunk_bytes": 4194304,
                "body_bytes": 16777216,
                "recording_chunk_bytes": 4194304,
                "plugin_max_bytes": 16777216,
                "replay_chunk_bytes": 4194304,
                "replay_max_frame_bytes": 33554432,
                "replay_max_frames": 20000
              }
            }
        """.trimIndent()
        val parsed = AppJson.json.decodeFromString(DangerStatusData.serializer(), raw)
        assertTrue(parsed.recordingsEnabled)
        assertTrue(parsed.pluginsEnabled)
        assertTrue(parsed.replaysEnabled)
        assertTrue(parsed.replayRecordingEnabled)
        assertEquals(4194304L, parsed.limits.recordingChunkBytes)
        assertEquals(16777216L, parsed.limits.pluginMaxBytes)
        assertEquals(4194304L, parsed.limits.replayChunkBytes)
        assertEquals(33554432L, parsed.limits.replayMaxFrameBytes)
        assertEquals(20000, parsed.limits.replayMaxFrames)
    }

    @Test
    fun recordingListData_parsesPlayerTracksLegacyAndUnfinished() {
        val raw = """
            {
              "dir_configured": true,
              "recording_enabled": true,
              "count": 3,
              "recordings": [
                {
                  "id": "voice_round_3_20261205_170000",
                  "round_number": 3,
                  "started_at": "2026-12-05T09:00:00.0000000Z",
                  "finalized": true,
                  "layout": "player_tracks",
                  "duration_ms": 185420,
                  "size_bytes": 6004626,
                  "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                  "mix_available": true,
                  "speakers_available": true,
                  "participants": [
                    {
                      "player_id": 7,
                      "userid": "76561198000000007-steam",
                      "nickname": "Alice",
                      "track_id": "p7",
                      "segments": 4,
                      "speaking_ms": 12400
                    }
                  ],
                  "tracks": [
                    {
                      "track_id": "p7",
                      "player_id": 7,
                      "nickname": "Alice",
                      "samples": 595200,
                      "duration_ms": 12400,
                      "size_bytes": 1190444,
                      "sha256": "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
                    }
                  ],
                  "files": {
                    "zip": { "file": "voice_round_3_20261205_170000.zip", "size_bytes": 4812340 },
                    "speakers": { "file": "voice_round_3_20261205_170000.speakers.json", "size_bytes": 1842 }
                  }
                },
                {
                  "id": "voice_round_2_20261205_160000",
                  "round_number": 2,
                  "started_at": "2026-12-05T08:00:00.0000000Z",
                  "finalized": true,
                  "layout": "legacy_channels",
                  "duration_ms": 60000,
                  "size_bytes": 1000000,
                  "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                  "mix_available": false,
                  "speakers_available": false,
                  "participants": [],
                  "tracks": [],
                  "files": {
                    "zip": { "file": "voice_round_2_20261205_160000.zip", "size_bytes": 1000000 },
                    "speakers": null
                  }
                },
                {
                  "id": "voice_round_4_20261205_180000",
                  "round_number": 4,
                  "started_at": "2026-12-05T10:00:00.0000000Z",
                  "finalized": false,
                  "layout": null,
                  "size_bytes": 32768,
                  "sha256": null,
                  "mix_available": false,
                  "speakers_available": false,
                  "participants": [],
                  "tracks": [],
                  "files": { "zip": null, "speakers": null }
                }
              ]
            }
        """.trimIndent()

        val parsed = AppJson.json.decodeFromString(RecordingListData.serializer(), raw)
        assertTrue(parsed.dirConfigured)
        assertTrue(parsed.recordingEnabled)
        assertEquals(3, parsed.count)
        assertEquals(3, parsed.recordings.size)

        val modern = parsed.recordings[0]
        assertTrue(modern.finalized)
        assertTrue(modern.isPlayerTracks)
        assertFalse(modern.isLegacyChannels)
        assertTrue(modern.mixAvailable)
        assertEquals("p7", modern.tracks.single().trackId)
        assertEquals(12400L, modern.participants.single().speakingMs)
        assertEquals(4812340L, modern.files.zip?.sizeBytes)

        val legacy = parsed.recordings[1]
        assertTrue(legacy.finalized)
        assertTrue(legacy.isLegacyChannels)
        assertFalse(legacy.mixAvailable)
        assertEquals(RecordingSummary.LAYOUT_LEGACY_CHANNELS, legacy.layout)
        assertNull(legacy.files.speakers)

        val active = parsed.recordings[2]
        assertFalse(active.finalized)
        assertNull(active.layout)
        assertNull(active.sha256)
        assertNull(active.files.zip)
    }

    @Test
    fun recordingTimelineData_parsesSpeakersV2SegmentsSnapshotsAndParts() {
        val raw = """
            {
              "version": 2,
              "layout": "player_tracks",
              "round_number": 3,
              "started_at": "2026-12-05T09:00:00.0000000Z",
              "timebase": "round_wall_ms",
              "duration_ms": 185420,
              "audio": {
                "sample_rate": 48000,
                "channels": 1,
                "bits_per_sample": 16,
                "format": "wav_pcm_s16le",
                "data_offset": 44
              },
              "tracks": [
                {
                  "track_id": "p7",
                  "player_id": 7,
                  "userid": "76561198000000007-steam",
                  "nickname": "Alice",
                  "file": "voice_round_3_20261205_170000.player_p7.wav",
                  "samples": 595200,
                  "duration_ms": 12400,
                  "size_bytes": 1190444,
                  "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                }
              ],
              "snapshots": {
                "s1": {
                  "player_id": 7,
                  "userid": "76561198000000007-steam",
                  "nickname": "Alice",
                  "role_code": "Scientist",
                  "role": "Scientist",
                  "team_code": "FoundationForces",
                  "team": "Foundation",
                  "zone_code": "LightContainment",
                  "zone": "LCZ",
                  "room_code": "LczClassDSpawn",
                  "room": "LczClassDSpawn",
                  "health": 100.0,
                  "items": [
                    { "item_code": "KeycardScientist", "item": "KeycardScientist", "serial": 101 }
                  ]
                }
              },
              "segments": [
                {
                  "start_ms": 1000,
                  "end_ms": 3500,
                  "player_id": 7,
                  "nickname": "Alice",
                  "userid": "76561198000000007-steam",
                  "track_id": "p7",
                  "channel_code": "Proximity",
                  "snapshot_id": "s1",
                  "sample_offset": 0,
                  "sample_count": 120000,
                  "byte_offset": 44,
                  "byte_length": 240000,
                  "parts": [
                    { "start_ms": 1000, "sample_offset": 0, "sample_count": 120000 }
                  ]
                }
              ],
              "participants": [
                {
                  "player_id": 7,
                  "userid": "76561198000000007-steam",
                  "nickname": "Alice",
                  "track_id": "p7",
                  "segments": 1,
                  "speaking_ms": 2500
                }
              ],
              "unknown_ids": ["p999"]
            }
        """.trimIndent()

        val parsed = AppJson.json.decodeFromString(RecordingTimelineData.serializer(), raw)
        assertEquals(2, parsed.version)
        assertEquals(48000, parsed.audio.sampleRate)
        assertEquals(44, parsed.audio.dataOffset)
        assertEquals(1, parsed.segments.size)
        val seg = parsed.segments.single()
        assertEquals(1000L, seg.startMs)
        assertEquals(3500L, seg.endMs)
        assertEquals("Proximity", seg.channelCode)
        assertEquals(1, seg.parts.size)
        assertEquals(120000L, seg.parts.single().sampleCount)
        assertEquals("KeycardScientist", parsed.snapshots["s1"]?.items?.single()?.itemCode)
        assertEquals(listOf("p999"), parsed.unknownIds)

        val lanes = RecordingHelpers.buildSpeakerLanes(parsed)
        assertEquals(1, lanes.size)
        assertEquals("p7", lanes.single().trackId)
        assertEquals(1, lanes.single().segments.size)
    }

    @Test
    fun recordingChunkData_parsesMixAndTrackFields() {
        val raw = """
            {
              "id": "voice_round_3_20261205_170000",
              "file": "mix",
              "offset": 0,
              "length": 65536,
              "next_offset": 65536,
              "total_bytes": 17800364,
              "eof": false,
              "data_base64": "UklGRg==",
              "content_type": "audio/wav",
              "unknown_ids": ["p999"]
            }
        """.trimIndent()
        val parsed = AppJson.json.decodeFromString(RecordingChunkData.serializer(), raw)
        assertEquals("mix", parsed.file)
        assertEquals(65536L, parsed.nextOffset)
        assertEquals(17800364L, parsed.totalBytes)
        assertFalse(parsed.eof)
        assertEquals("audio/wav", parsed.contentType)
        assertEquals(listOf("p999"), parsed.unknownIds)
    }

    @Test
    fun byteAndMsMapping_matchesContractSection24And28() {
        // Spec 2.4 & 2.8 example: t_ms=15000 -> 44 + 15000*48*2 = 1440044
        assertEquals(44L, RecordingHelpers.msToByteOffset(0L))
        assertEquals(1_440_044L, RecordingHelpers.msToByteOffset(15_000L))
        assertEquals(15_000L, RecordingHelpers.byteOffsetToMs(1_440_044L))
        assertEquals(720_000L, RecordingHelpers.byteOffsetToSample(1_440_044L))

        // Header bytes map to 0 ms / 0 sample
        assertEquals(0L, RecordingHelpers.byteOffsetToMs(0L))
        assertEquals(0L, RecordingHelpers.byteOffsetToMs(44L))
        assertEquals(0L, RecordingHelpers.byteOffsetToSample(43L))

        // Fractional ms rounds to 2-byte aligned offset
        assertEquals(44L + 48L * 2L, RecordingHelpers.msToByteOffset(1.0))
        assertEquals(44L + 24L * 2L, RecordingHelpers.msToByteOffset(0.5))

        // Total mix bytes for 185420 ms: 44 + 185420 * 48 * 2 = 17800364
        assertEquals(17_800_364L, RecordingHelpers.totalMixBytes(185_420L))

        // Clamping keeps 2-byte sample alignment inside bounds
        assertEquals(44L, RecordingHelpers.clampedMsToByteOffset(-100L, 1000L))
        assertEquals(1000L, RecordingHelpers.clampedMsToByteOffset(999_999L, 1000L))
        assertEquals(998L, RecordingHelpers.clampedMsToByteOffset(999_999L, 999L))
    }

    @Test
    fun rangeHeaderAndContentRange_buildAndParseAccurately() {
        assertEquals("bytes=0-65535", RecordingHelpers.buildByteRangeHeader(0L, 65535L))
        assertEquals("bytes=1440044-", RecordingHelpers.buildByteRangeHeader(1_440_044L))
        assertEquals("bytes=-4096", RecordingHelpers.buildSuffixRangeHeader(4096L))

        val r206 = RecordingHelpers.parseContentRange("bytes 0-65535/17800364")
        assertNotNull(r206)
        assertEquals(0L, r206!!.start)
        assertEquals(65535L, r206.end)
        assertEquals(17_800_364L, r206.total)

        val rUnknown = RecordingHelpers.parseContentRange("bytes 100-199/*")
        assertNotNull(rUnknown)
        assertEquals(100L, rUnknown!!.start)
        assertEquals(199L, rUnknown.end)
        assertNull(rUnknown.total)

        val r416 = RecordingHelpers.parseContentRange("bytes */17800364")
        assertNotNull(r416)
        assertNull(r416!!.start)
        assertNull(r416.end)
        assertEquals(17_800_364L, r416.total)

        assertNull(RecordingHelpers.parseContentRange("bytes 200-100/500"))
        assertNull(RecordingHelpers.parseContentRange("items 0-5/10"))
        assertNull(RecordingHelpers.parseContentRange(null))
    }

    @Test
    fun idValidationStreamPathAndChunkSizes() {
        assertTrue(RecordingHelpers.isValidRecordingId("voice_round_3_20261205_170000"))
        assertFalse(RecordingHelpers.isValidRecordingId("../voice_round_3_20261205_170000"))
        assertFalse(RecordingHelpers.isValidRecordingId("voice_round_3_20261205_170000.zip"))
        assertTrue(RecordingHelpers.isValidTrackId("p7"))
        assertTrue(RecordingHelpers.isValidTrackId("n123456"))
        assertFalse(RecordingHelpers.isValidTrackId("x7"))

        val mixPath = RecordingHelpers.buildStreamPath(
            id = "voice_round_3_20261205_170000",
            file = "mix",
            include = listOf("p7", "12"),
            exclude = listOf("12"),
            tMs = 15000L,
        )
        assertTrue(mixPath.startsWith("/control/danger/recordings/stream?"))
        assertTrue(mixPath.contains("id=voice_round_3_20261205_170000"))
        assertTrue(mixPath.contains("file=mix"))
        assertTrue(mixPath.contains("include=p7%2C12"))
        assertTrue(mixPath.contains("exclude=12"))
        assertTrue(mixPath.contains("t_ms=15000"))
        assertFalse(mixPath.contains("sld_root"))

        val zipPath = RecordingHelpers.buildStreamPath(
            id = "voice_round_3_20261205_170000",
            file = "zip",
            tMs = 1000L, // ignored for zip per section 2.8
        )
        assertFalse(zipPath.contains("t_ms"))

        // WS chunk cap stays <= 180 KiB (section 1.3)
        assertTrue(RecordingHelpers.chooseReadChunkSize(isWebSocket = true, serverCapBytes = 4_194_304L) <= 180 * 1024)
        assertEquals(512 * 1024, RecordingHelpers.chooseReadChunkSize(isWebSocket = false, serverCapBytes = 4_194_304L))
        assertEquals(64 * 1024, RecordingHelpers.chooseReadChunkSize(isWebSocket = false, serverCapBytes = 1024L))
    }

    @Test
    fun dangerZoneError_mapsSection12And29CodesToLocalizedMessages() {
        val cases = listOf(
            Triple(404, DangerZoneError.CODE_RECORDINGS_DISABLED, R.string.danger_error_recordings_disabled),
            Triple(404, DangerZoneError.CODE_PLUGINS_DISABLED, R.string.danger_error_plugins_disabled),
            Triple(404, DangerZoneError.CODE_REPLAYS_DISABLED, R.string.danger_error_replays_disabled),
            Triple(400, DangerZoneError.CODE_BAD_REQUEST, R.string.danger_error_bad_request),
            Triple(400, DangerZoneError.CODE_INVALID_ARGUMENT, R.string.danger_error_invalid_argument),
            Triple(401, DangerZoneError.CODE_AUTH_LOCKED, R.string.danger_error_auth_locked),
            Triple(404, DangerZoneError.CODE_NOT_FOUND, R.string.danger_error_not_found),
            Triple(405, DangerZoneError.CODE_METHOD_NOT_ALLOWED, R.string.danger_error_method_not_allowed),
            Triple(413, DangerZoneError.CODE_PAYLOAD_TOO_LARGE, R.string.danger_error_payload_too_large),
            Triple(416, DangerZoneError.CODE_RANGE_NOT_SATISFIABLE, R.string.danger_error_range_not_satisfiable),
            Triple(426, DangerZoneError.CODE_HTTP_TLS_REQUIRED, R.string.danger_error_http_tls_required),
            Triple(500, DangerZoneError.CODE_INTERNAL_ERROR, R.string.danger_error_internal_error),
            Triple(400, DangerZoneError.CODE_INVALID_RECORDING_ID, R.string.danger_error_invalid_recording_id),
            Triple(404, DangerZoneError.CODE_RECORDING_NOT_FOUND, R.string.danger_error_recording_not_found),
            Triple(404, DangerZoneError.CODE_RECORDING_SPEAKERS_MISSING, R.string.danger_error_recording_speakers_missing),
            Triple(404, DangerZoneError.CODE_RECORDING_FILE_MISSING, R.string.danger_error_recording_file_missing),
            Triple(404, DangerZoneError.CODE_RECORDING_TRACK_NOT_FOUND, R.string.danger_error_recording_track_not_found),
            Triple(409, DangerZoneError.CODE_RECORDING_NOT_FINALIZED, R.string.danger_error_recording_not_finalized),
            Triple(409, DangerZoneError.CODE_RECORDING_MIX_UNAVAILABLE, R.string.danger_error_recording_mix_unavailable),
        )
        cases.forEach { (status, code, stringId) ->
            val err = DangerZoneError.from(status, code, "raw", null)
            assertEquals("Code $code", appString(stringId), err.userMessage())
        }

        val chunkErr = DangerZoneError.from(
            status = 413,
            code = DangerZoneError.CODE_CHUNK_TOO_LARGE,
            message = "too big",
            tls = null,
            errorData = buildJsonObject { put("limit_bytes", 4194304L) },
        )
        assertTrue(chunkErr.userMessage().contains("4.0 MB"))
    }

    @Test
    fun blockCacheRangeReader_cachesBlocksAndHandlesRandomAccessReads() = runBlocking {
        val payload = ByteArray(300) { (it % 251).toByte() }
        var fetchCount = 0
        val fetcher = object : ByteRangeFetcher {
            override suspend fun fetchRange(start: Long, endInclusive: Long): RangeFetchResult {
                fetchCount++
                if (start >= payload.size) return RangeFetchResult.Eof(payload.size.toLong())
                val end = minOf(endInclusive, payload.size - 1L)
                return RangeFetchResult.Data(
                    bytes = payload.copyOfRange(start.toInt(), end.toInt() + 1),
                    rangeStart = start,
                    totalBytes = payload.size.toLong(),
                    contentType = "audio/wav",
                )
            }

            override fun cancelAll() = Unit
        }
        val reader = BlockCacheRangeReader(fetcher, blockSizeBytes = 100, maxCachedBlocks = 2)
        assertEquals(300L, reader.probe().getOrThrow())
        assertEquals(1, fetchCount)

        // Reading inside block 0 hits cache (no extra fetch)
        val buf = ByteArray(50)
        assertEquals(50, reader.readAtBlocking(10L, buf, 0, 50))
        assertArrayEquals(payload.copyOfRange(10, 60), buf)
        assertEquals(1, fetchCount)

        // Prewarm block 2 and read near EOF
        reader.prewarmOffset(250L).getOrThrow()
        assertEquals(2, fetchCount)
        val tail = ByteArray(100)
        assertEquals(50, reader.readAtBlocking(250L, tail, 0, 100))
        assertArrayEquals(payload.copyOfRange(250, 300), tail.copyOfRange(0, 50))
        assertEquals(-1, reader.readAtBlocking(300L, tail, 0, 10))
        reader.close()
    }

    @Test(timeout = 20_000)
    fun recordingStreamClient_sendsAuthHeaderAndRangeOverNativeTls() = runBlocking {
        val held = HeldCertificate.Builder().commonName("sldataapi.local").rsa2048().build()
        val pin = CertFingerprint.sha256Der(held.certificate.encoded)
        val server = MockWebServer()
        server.useHttps(socketFactory(held), false)
        server.start()
        try {
            val wavChunk = ByteArray(64) { it.toByte() }
            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .addHeader("Content-Type", "audio/wav")
                    .addHeader("Content-Range", "bytes 0-63/1024")
                    .setBody(okio.Buffer().write(wavChunk)),
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(409)
                    .setBody("""{"success":false,"message":"no mix","data":{"code":"recording_mix_unavailable"}}"""),
            )

            val cfg = ServerConfig(
                id = "srv_test_rec",
                host = server.hostName,
                port = server.port,
                controlTransport = "ws", // stream must ignore control_transport
                certFingerprint = pin,
                tlsSeen = true,
            )
            val path = RecordingHelpers.buildStreamPath("voice_round_3_20261205_170000", "mix")
            val streamClient = RecordingStreamClient(cfg, "sld_root_testkey", path)

            val ok = streamClient.fetchRange(0L, 63L)
            assertTrue(ok is RangeFetchResult.Data)
            val data = ok as RangeFetchResult.Data
            assertEquals(1024L, data.totalBytes)
            assertArrayEquals(wavChunk, data.bytes)

            val req1 = server.takeRequest()
            assertEquals("Bearer sld_root_testkey", req1.getHeader("Authorization"))
            assertEquals("bytes=0-63", req1.getHeader("Range"))
            assertTrue(req1.path!!.startsWith("/control/danger/recordings/stream?"))
            assertFalse(req1.path!!.contains("sld_root"))

            val fail = streamClient.fetchRange(0L, 63L)
            assertTrue(fail is RangeFetchResult.Failure)
            val err = (fail as RangeFetchResult.Failure).error
            assertEquals(appString(R.string.danger_error_recording_mix_unavailable), err.userMessage())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun playbackPlan_mixTracks_legacyZip_andSpeakersV2() {
        val modern = RecordingSummary(
            id = "voice_round_3_20261205_170000",
            finalized = true,
            layout = RecordingSummary.LAYOUT_PLAYER_TRACKS,
            mixAvailable = true,
            speakersAvailable = true,
            tracks = listOf(com.dntof.slconsole.data.model.RecordingTrackInfo(trackId = "p7")),
            files = com.dntof.slconsole.data.model.RecordingFilesMap(
                zip = com.dntof.slconsole.data.model.RecordingFileRef("voice_round_3_20261205_170000.zip", 10),
                speakers = com.dntof.slconsole.data.model.RecordingFileRef("voice_round_3_20261205_170000.speakers.json", 20),
            ),
        )
        val mix = RecordingHelpers.playbackPlan(modern)
        assertTrue(mix.previewMix)
        assertTrue(mix.previewTracks)
        assertTrue(mix.downloadMix)
        assertTrue(mix.downloadTracks)
        assertTrue(mix.downloadSpeakers)
        assertTrue(mix.downloadZip)
        assertFalse(mix.legacyZipOnly)

        val legacy = modern.copy(
            layout = RecordingSummary.LAYOUT_LEGACY_CHANNELS,
            mixAvailable = false,
            speakersAvailable = false,
            tracks = emptyList(),
            files = modern.files.copy(speakers = null),
        )
        val zipOnly = RecordingHelpers.playbackPlan(legacy)
        assertTrue(zipOnly.legacyZipOnly)
        assertTrue(zipOnly.downloadZip)
        assertFalse(zipOnly.previewMix)
        assertFalse(zipOnly.previewTracks)
        assertFalse(zipOnly.downloadSpeakers)

        val unfinished = modern.copy(finalized = false, mixAvailable = false, layout = null, files = com.dntof.slconsole.data.model.RecordingFilesMap())
        val pending = RecordingHelpers.playbackPlan(unfinished)
        assertFalse(pending.previewMix)
        assertFalse(pending.downloadZip)
        assertFalse(pending.legacyZipOnly)

        assertTrue(RecordingHelpers.isSpeakersV2(RecordingTimelineData(version = 2, layout = RecordingSummary.LAYOUT_PLAYER_TRACKS)))
        assertFalse(RecordingHelpers.isSpeakersV2(RecordingTimelineData(version = 1, layout = "legacy_channels")))
    }

    private fun socketFactory(held: HeldCertificate): SSLSocketFactory =
        HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory()
}
