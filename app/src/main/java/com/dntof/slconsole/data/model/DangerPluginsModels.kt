// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Response `data` of `POST /control/danger/plugins/upload_chunk` (section 3.3). */
@Serializable
data class PluginUploadChunkData(
    val path: String = "",
    @SerialName("upload_id") val uploadId: String = "",
    val offset: Long = 0,
    val written: Long = 0,
    @SerialName("next_offset") val nextOffset: Long = 0,
    @SerialName("received_bytes") val receivedBytes: Long = 0,
    val size: Long = 0,
    @SerialName("total_bytes") val totalBytes: Long = 0,
    val sha256: String? = null,
    val completed: Boolean = false,
)

/** Response `data` of `POST /control/danger/plugins/upload_status` (section 3.4). */
@Serializable
data class PluginUploadStatusData(
    val path: String = "",
    @SerialName("upload_id") val uploadId: String = "",
    val exists: Boolean = false,
    @SerialName("received_bytes") val receivedBytes: Long = 0,
    val staged: Boolean = false,
)

/** Response `data` of `POST /control/danger/plugins/upload_abort` (section 3.4). */
@Serializable
data class PluginUploadAbortData(
    val path: String = "",
    @SerialName("upload_id") val uploadId: String = "",
    val deleted: Boolean = false,
)

/** Response `data` of `POST /control/danger/plugins/inspect` (section 3.5). */
@Serializable
data class PluginInspectData(
    @SerialName("upload_id") val uploadId: String = "",
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val sha256: String = "",
    @SerialName("assembly_name") val assemblyName: String = "",
    val version: String = "",
    @SerialName("public_key_token") val publicKeyToken: String? = null,
    @SerialName("strong_name") val strongName: String = "unsigned",
    val framework: String = "unknown",
    val target: String? = null,
    @SerialName("target_dir") val targetDir: String? = null,
    @SerialName("target_path") val targetPath: String? = null,
    val exists: Boolean = false,
    @SerialName("overwrite_required") val overwriteRequired: Boolean = false,
    @SerialName("existing_sha256") val existingSha256: String? = null,
    @SerialName("exiled_installed") val exiledInstalled: Boolean = false,
    @SerialName("self_overwrite") val selfOverwrite: Boolean = false,
    val installable: Boolean = false,
    val blockers: List<String> = emptyList(),
    @SerialName("restart_needed") val restartNeeded: Boolean = true,
)

/** Response `data` of `POST /control/danger/plugins/install` (section 3.6). */
@Serializable
data class PluginInstallData(
    val installed: Boolean = false,
    val name: String = "",
    val version: String = "",
    val framework: String = "",
    val target: String = "",
    @SerialName("target_path") val targetPath: String = "",
    val sha256: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val replaced: Boolean = false,
    @SerialName("replaced_sha256") val replacedSha256: String? = null,
    @SerialName("restart_needed") val restartNeeded: Boolean = true,
    @SerialName("restart_scheduled") val restartScheduled: Boolean = false,
    @SerialName("restart_in_seconds") val restartInSeconds: Int? = null,
    val note: String? = null,
)

/** Response `data` of `POST /control/danger/plugins/restart` (section 3.7). */
@Serializable
data class PluginRestartData(
    @SerialName("restart_scheduled") val restartScheduled: Boolean = false,
    @SerialName("restart_in_seconds") val restartInSeconds: Int = 5,
)

/** WS event `server.restart_scheduled` payload (sections 1.5 & 3.7). */
@Serializable
data class ServerRestartScheduledData(
    val reason: String = "",
    @SerialName("in_seconds") val inSeconds: Int = 5,
    @SerialName("by_key_id") val byKeyId: String = "",
)
