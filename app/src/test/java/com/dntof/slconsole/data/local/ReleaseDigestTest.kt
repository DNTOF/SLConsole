// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReleaseDigestTest {
    private val local = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
    private val other = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"

    @Test
    fun digestField_matchesAndMismatches() {
        val json = release(digest = "sha256:$local", body = "sha256: $other")
        val lookup = ReleaseDigest.lookup(json) as ReleaseDigest.Lookup.Hash
        assertEquals(local, lookup.sha256)
        assertTrue(ReleaseDigest.same(local.uppercase(), "SHA256:$local"))
        assertEquals(
            ReleaseApkCheck.Status.Match(local),
            ReleaseApkCheck.evaluate(local, "1.2.3", ok(json)),
        )
        val mismatch = ReleaseApkCheck.evaluate(local, "1.2.3", ok(release(digest = "sha256:$other")))
        assertEquals(ReleaseApkCheck.Status.Mismatch(local, other), mismatch)
    }

    @Test
    fun fallsBackToBodyThenChecksumAsset() {
        val bodyOnly = """
            {"tag_name":"v1.2.3","body":"SHA-256: $local","assets":[{"name":"SLConsole.apk"}]}
        """.trimIndent()
        assertEquals(local, (ReleaseDigest.lookup(bodyOnly) as ReleaseDigest.Lookup.Hash).sha256)

        val sumsUrl = "https://github.com/DNTOF/SLConsole/releases/download/v1.2.3/SHA256SUMS"
        val assetOnly = """
            {
              "tag_name":"v1.2.3",
              "body":"no hash here",
              "assets":[
                {"name":"SLConsole.apk","browser_download_url":"https://github.com/DNTOF/SLConsole/releases/download/v1.2.3/SLConsole.apk"},
                {"name":"SHA256SUMS","browser_download_url":"$sumsUrl"}
              ]
            }
        """.trimIndent()
        val lookup = ReleaseDigest.lookup(assetOnly) as ReleaseDigest.Lookup.ChecksumAsset
        assertEquals(sumsUrl, lookup.url)
        val fetch = scripted(
            "https://api.github.com/repos/DNTOF/SLConsole/releases/tags/v1.2.3" to ReleaseApkCheck.Response.Body(200, assetOnly),
            sumsUrl to ReleaseApkCheck.Response.Body(200, "$local  SLConsole.apk\n"),
        )
        assertEquals(ReleaseApkCheck.Status.Match(local), ReleaseApkCheck.evaluate(local, "1.2.3", fetch))
    }

    @Test
    fun colonSeparatedDigest_normalizes() {
        val pairs = local.chunked(2).joinToString(":")
        assertEquals(local, ReleaseDigest.normalizeSha256(pairs))
        assertNull(ReleaseDigest.normalizeSha256("sha256:abcd"))
        assertNull(ReleaseDigest.lookup("""{"assets":[]}""") as? ReleaseDigest.Lookup.Hash)
        assertTrue(ReleaseDigest.lookup("""{"assets":[{"name":"SHA256SUMS","browser_download_url":"https://example.com/SHA256SUMS"}]}""") is ReleaseDigest.Lookup.Absent)
    }

    @Test
    fun tagUrls_tryPrefixedThenBare() {
        assertEquals(
            listOf(
                "https://api.github.com/repos/DNTOF/SLConsole/releases/tags/v1.2.3",
                "https://api.github.com/repos/DNTOF/SLConsole/releases/tags/1.2.3",
            ),
            ReleaseDigest.tagUrls("v1.2.3"),
        )
        assertTrue(ReleaseDigest.tagUrls("  ").isEmpty())
    }

    @Test
    fun networkAnd404_neverThrow() {
        var calls = 0
        val down = ReleaseApkCheck.Fetch {
            calls++
            throw java.io.IOException("timeout")
        }
        assertEquals(ReleaseApkCheck.Status.Skipped, ReleaseApkCheck.evaluate(local, "1.2.3", down))
        assertEquals(1, calls)

        assertEquals(
            ReleaseApkCheck.Status.Skipped,
            ReleaseApkCheck.evaluate(local, "1.2.3") { ReleaseApkCheck.Response.Unreachable },
        )
        assertEquals(
            ReleaseApkCheck.Status.Skipped,
            ReleaseApkCheck.evaluate(local, "1.2.3") { ReleaseApkCheck.Response.Body(429, "") },
        )
        assertEquals(
            ReleaseApkCheck.Status.NotFound,
            ReleaseApkCheck.evaluate(local, "1.2.3") { ReleaseApkCheck.Response.Body(404, "") },
        )
        assertEquals(ReleaseApkCheck.Status.NotFound, ReleaseApkCheck.evaluate(local, "   ") { error("should not fetch") })
        assertEquals(
            ReleaseApkCheck.Status.NotFound,
            ReleaseApkCheck.evaluate(local, "9.9.9", ok("""{"tag_name":"v9.9.9","assets":[{"name":"SLConsole.apk"}]}""")),
        )
    }

    @Test
    fun secondTagIsUsedWhenPrefixedTagIsMissing() {
        val json = release(digest = "sha256:$local")
        val fetch = scripted(
            "https://api.github.com/repos/DNTOF/SLConsole/releases/tags/v1.2.3" to ReleaseApkCheck.Response.Body(404, ""),
            "https://api.github.com/repos/DNTOF/SLConsole/releases/tags/1.2.3" to ReleaseApkCheck.Response.Body(200, json),
        )
        assertEquals(ReleaseApkCheck.Status.Match(local), ReleaseApkCheck.evaluate(local, "1.2.3", fetch))
    }

    @Test
    fun fileHash_isCached() {
        ReleaseApkCheck.clearCacheForTests()
        val file = File.createTempFile("slconsole-apk", ".bin")
        file.writeBytes("apk-bytes".toByteArray())
        val first = ReleaseApkCheck.sha256OfFile(file.absolutePath)
        file.writeBytes("changed".toByteArray())
        val second = ReleaseApkCheck.sha256OfFile(file.absolutePath)
        assertEquals(first, second)
        assertEquals(64, first!!.length)
        file.delete()
        ReleaseApkCheck.clearCacheForTests()
    }

    private fun release(digest: String, body: String = ""): String =
        """{"tag_name":"v1.2.3","body":${jsonString(body)},"assets":[{"name":"SLConsole.apk","digest":${jsonString(digest)}}]}"""

    private fun jsonString(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun ok(json: String): ReleaseApkCheck.Fetch = ReleaseApkCheck.Fetch {
        ReleaseApkCheck.Response.Body(200, json)
    }

    private fun scripted(vararg pairs: Pair<String, ReleaseApkCheck.Response>): ReleaseApkCheck.Fetch {
        val map = pairs.toMap()
        return ReleaseApkCheck.Fetch { url -> map[url] ?: ReleaseApkCheck.Response.Body(404, "") }
    }
}
