// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Optional online check: SHA-256 of the installed APK versus the GitHub Release
 * for this version. Network problems and unpublished builds never throw.
 */
object ReleaseApkCheck {
    sealed interface Status {
        data object Checking : Status
        data class Match(val sha256: String) : Status
        data class Mismatch(val local: String, val remote: String) : Status
        data object NotFound : Status
        data object Skipped : Status
    }

    fun interface Fetch {
        fun get(url: String): Response
    }

    sealed interface Response {
        data class Body(val code: Int, val text: String) : Response
        data object Unreachable : Response
    }

    private val lock = Any()
    private var cachedPath: String? = null
    private var cachedSha: String? = null

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    suspend fun verify(apkPath: String, versionName: String, fetch: Fetch = HttpFetch): Status =
        try {
            withContext(Dispatchers.IO) {
                val local = sha256OfFile(apkPath)
                evaluate(local, versionName, fetch)
            }
        } catch (_: Throwable) {
            Status.Skipped
        }

    fun evaluate(localSha: String?, versionName: String, fetch: Fetch): Status {
        if (localSha.isNullOrBlank()) return Status.Skipped
        var sawNotFound = false
        val urls = ReleaseDigest.tagUrls(versionName)
        if (urls.isEmpty()) return Status.NotFound
        for (url in urls) {
            val response = try {
                fetch.get(url)
            } catch (_: Throwable) {
                return Status.Skipped
            }
            when (response) {
                Response.Unreachable -> return Status.Skipped
                is Response.Body -> when (response.code) {
                    404, 410 -> sawNotFound = true
                    403, 429 -> return Status.Skipped
                    in 200..299 -> return compare(localSha, response.text, fetch)
                    else -> return Status.Skipped
                }
            }
        }
        return if (sawNotFound) Status.NotFound else Status.Skipped
    }

    /** SHA-256 of the APK file, cached for this process. Null if the file cannot be read. */
    fun sha256OfFile(path: String): String? {
        synchronized(lock) {
            if (cachedPath == path && cachedSha != null) return cachedSha
        }
        val hex = runCatching { hashFile(File(path)) }.getOrNull() ?: return null
        synchronized(lock) {
            cachedPath = path
            cachedSha = hex
        }
        return hex
    }

    internal fun clearCacheForTests() {
        synchronized(lock) {
            cachedPath = null
            cachedSha = null
        }
    }

    private fun compare(localSha: String, releaseJson: String, fetch: Fetch): Status {
        val remote = when (val lookup = ReleaseDigest.lookup(releaseJson)) {
            is ReleaseDigest.Lookup.Hash -> lookup.sha256
            ReleaseDigest.Lookup.Absent -> return Status.NotFound
            is ReleaseDigest.Lookup.ChecksumAsset -> when (val loaded = readChecksum(lookup, fetch)) {
                ChecksumLoad.Skipped -> return Status.Skipped
                ChecksumLoad.Missing -> return Status.NotFound
                is ChecksumLoad.Hash -> loaded.sha256
            }
        }
        val normalized = ReleaseDigest.normalizeSha256(remote) ?: return Status.NotFound
        return if (ReleaseDigest.same(localSha, normalized)) {
            Status.Match(ReleaseDigest.normalizeSha256(localSha) ?: localSha)
        } else {
            Status.Mismatch(ReleaseDigest.normalizeSha256(localSha) ?: localSha, normalized)
        }
    }

    private sealed interface ChecksumLoad {
        data class Hash(val sha256: String) : ChecksumLoad
        data object Missing : ChecksumLoad
        data object Skipped : ChecksumLoad
    }

    private fun readChecksum(asset: ReleaseDigest.Lookup.ChecksumAsset, fetch: Fetch): ChecksumLoad {
        val response = try {
            fetch.get(asset.url)
        } catch (_: Throwable) {
            return ChecksumLoad.Skipped
        }
        return when (response) {
            Response.Unreachable -> ChecksumLoad.Skipped
            is Response.Body -> when (response.code) {
                403, 429 -> ChecksumLoad.Skipped
                in 200..299 -> {
                    val hash = ReleaseDigest.hashFromText(response.text, asset.apkName.takeIf { it.isNotEmpty() })
                    if (hash == null) ChecksumLoad.Missing else ChecksumLoad.Hash(hash)
                }
                else -> ChecksumLoad.Missing
            }
        }
    }

    private fun readLimited(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        while (total < maxBytes) {
            val count = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (count < 0) break
            out.write(buffer, 0, count)
            total += count
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun hashFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private object HttpFetch : Fetch {
        override fun get(url: String): Response {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "SLConsole-ReleaseCheck")
                .build()
            return try {
                http.newCall(request).execute().use { response ->
                    val text = response.body?.byteStream()?.use { stream -> readLimited(stream, 64 * 1024) }.orEmpty()
                    Response.Body(response.code, text)
                }
            } catch (_: IOException) {
                Response.Unreachable
            } catch (_: IllegalArgumentException) {
                Response.Unreachable
            }
        }
    }
}
