// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Single directory entry from `POST /control/danger/files/list`. */
@Serializable
data class DangerFileEntry(
    val name: String = "",
    val path: String = "",
    @SerialName("is_dir") val isDir: Boolean = false,
    val size: Long = 0,
    @SerialName("modified_utc") val modifiedUtc: String? = null,
)

/** Response `data` of `POST /control/danger/files/list`. */
@Serializable
data class DangerFileListData(
    val path: String = "",
    val entries: List<DangerFileEntry> = emptyList(),
)

/** Response `data` of `POST /control/danger/files/stat`. */
@Serializable
data class DangerFileStatData(
    val exists: Boolean = false,
    @SerialName("is_dir") val isDir: Boolean = false,
    val size: Long = 0,
    @SerialName("modified_utc") val modifiedUtc: String? = null,
    @SerialName("created_utc") val createdUtc: String? = null,
)

/** Response `data` of `POST /control/danger/files/read`. */
@Serializable
data class DangerFileReadData(
    @SerialName("data_base64") val dataBase64: String = "",
    val size: Long = 0,
)

/** Response `data` of `POST /control/danger/files/read_chunk`. */
@Serializable
data class DangerFileReadChunkData(
    @SerialName("data_base64") val dataBase64: String = "",
    val offset: Long = 0,
    val length: Int = 0,
    @SerialName("next_offset") val nextOffset: Long = 0,
    @SerialName("total_bytes") val totalBytes: Long = 0,
    val size: Long = 0,
    val eof: Boolean = false,
)

/** Response `data` of `POST /control/danger/files/write`. */
@Serializable
data class DangerFileWriteData(
    val path: String = "",
    val size: Long = 0,
)

/** Response `data` of `POST /control/danger/files/delete`. */
@Serializable
data class DangerFileDeleteData(
    val path: String = "",
    val deleted: Boolean = false,
    @SerialName("is_dir") val isDir: Boolean = false,
)

/** Response `data` of `POST /control/danger/files/mkdir`. */
@Serializable
data class DangerFileMkdirData(
    val path: String = "",
    val created: Boolean = false,
)

/** Response `data` of `POST /control/danger/files/move`. */
@Serializable
data class DangerFileMoveData(
    val from: String = "",
    val to: String = "",
    val moved: Boolean = false,
)
