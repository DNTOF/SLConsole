// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.local

import com.dntof.slconsole.data.update.UpdateLinks
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

/**
 * Pure parsing for a GitHub Release of DNTOF/SLConsole.
 * Prefers the APK asset `digest` (`sha256:…`), then a SHA-256 line in the release body,
 * then a `.sha256` / `SHA256SUMS` asset on the same repository.
 */
object ReleaseDigest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val hex64 = Regex("""(?<![0-9a-fA-F])([0-9a-fA-F]{64})(?![0-9a-fA-F])""")
    private val labeled = Regex("""(?i)sha-?256\s*[:=]\s*([0-9a-fA-F]{64})""")

    const val API_ROOT = "https://api.github.com/repos/DNTOF/SLConsole/releases/tags/"

    sealed interface Lookup {
        data class Hash(val sha256: String) : Lookup
        data class ChecksumAsset(val url: String, val apkName: String) : Lookup
        data object Absent : Lookup
    }

    /** `v<version>` first, then the bare version. Duplicates are dropped. */
    fun tagUrls(versionName: String): List<String> {
        val bare = versionName.trim().removePrefix("v").removePrefix("V")
        if (bare.isEmpty()) return emptyList()
        val tags = listOf("v$bare", bare).distinct()
        return tags.map { API_ROOT + URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20") }
    }

    fun lookup(releaseJson: String): Lookup {
        val root = runCatching { json.parseToJsonElement(releaseJson) as? JsonObject }.getOrNull()
            ?: return Lookup.Absent
        val assets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val apk = assets.firstOrNull { it.str("name")?.contains("slconsole", ignoreCase = true) == true && it.str("name")?.endsWith(".apk", true) == true }
            ?: assets.firstOrNull { it.str("name")?.endsWith(".apk", ignoreCase = true) == true }
        val apkName = apk?.str("name").orEmpty()
        normalizeSha256(apk?.str("digest"))?.let { return Lookup.Hash(it) }
        hashFromText(root.str("body").orEmpty(), apkName.takeIf { it.isNotEmpty() })?.let { return Lookup.Hash(it) }
        val sums = assets.firstOrNull { isChecksumName(it.str("name").orEmpty()) }
        val url = sums?.str("browser_download_url")?.trim().orEmpty()
        if (url.isNotEmpty() && UpdateLinks.isOfficialReleaseUrl(url)) {
            return Lookup.ChecksumAsset(url, apkName)
        }
        return Lookup.Absent
    }

    fun hashFromText(text: String, apkName: String?): String? {
        val wanted = apkName?.trim()?.takeIf { it.isNotEmpty() }
        if (wanted != null) {
            text.lineSequence().forEach { line ->
                if (line.contains(wanted, ignoreCase = true)) {
                    firstHex(line)?.let { return it }
                }
            }
        }
        labeled.find(text)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
        if (wanted == null) {
            val all = hex64.findAll(text).map { it.groupValues[1].lowercase() }.distinct().toList()
            if (all.size == 1) return all[0]
        }
        return null
    }

    fun normalizeSha256(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val stripped = raw.trim().replace(Regex("(?i)^sha-?256\\s*[:=]\\s*"), "")
        val hex = stripped.replace(":", "").replace(Regex("\\s+"), "").lowercase()
        return hex.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    }

    fun same(local: String, remote: String): Boolean {
        val a = normalizeSha256(local) ?: return false
        val b = normalizeSha256(remote) ?: return false
        return a == b
    }

    private fun isChecksumName(name: String): Boolean {
        val n = name.trim()
        return n.equals("SHA256SUMS", true) ||
            n.equals("SHA256SUMS.txt", true) ||
            n.endsWith(".sha256", true) ||
            n.endsWith(".sha256.txt", true)
    }

    private fun firstHex(line: String): String? =
        hex64.find(line)?.groupValues?.getOrNull(1)?.lowercase()

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
}
