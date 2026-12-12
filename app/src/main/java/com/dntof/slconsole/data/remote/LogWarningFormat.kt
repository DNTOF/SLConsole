// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.data.remote

import com.dntof.slconsole.R
import com.dntof.slconsole.data.model.LogStatusData
import com.dntof.slconsole.data.model.LogStatusItem
import com.dntof.slconsole.util.Format
import com.dntof.slconsole.util.appString

/**
 * Formats log-size / audit-write warning items for the overview banner.
 * Prefers the server's localized item message when non-blank; otherwise builds
 * localized text from codes/reasons and category using app string resources.
 */
object LogWarningFormat {

    fun formatLines(status: LogStatusData): List<String> {
        val lines = status.warnedItems.map { formatItem(it) }
        return lines.ifEmpty { listOf(appString(R.string.log_warning_generic_detail)) }
    }

    fun formatItem(item: LogStatusItem): String {
        val serverMessage = item.message.trim()
        if (serverMessage.isNotEmpty()) return serverMessage

        val category = categoryLabel(item.category)
        val reasons = buildReasonTexts(item)
        val summary = if (reasons.isNotEmpty()) {
            reasons.joinToString(appString(R.string.log_warning_reason_separator))
        } else {
            appString(R.string.log_warning_reason_generic)
        }
        return appString(R.string.log_warning_item_format, category, summary)
    }

    fun categoryLabel(category: String): String = when (category) {
        "control_audit" -> appString(R.string.log_warning_category_control_audit)
        "terminal_audit" -> appString(R.string.log_warning_category_terminal_audit)
        "danger_audit" -> appString(R.string.log_warning_category_danger_audit)
        "sldataapi" -> appString(R.string.log_warning_category_sldataapi)
        "server" -> appString(R.string.log_warning_category_server)
        else -> category.ifBlank { appString(R.string.log_warning_category_unknown) }
    }

    private fun buildReasonTexts(item: LogStatusItem): List<String> {
        val canonicalKeys = LinkedHashSet<String>()
        fun addToken(raw: String) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return
            canonicalKeys += when (trimmed) {
                "logs_too_large", "too_large" -> "too_large"
                "logs_file_too_large", "file_too_large" -> "file_too_large"
                "logs_too_many_files", "too_many_files" -> "too_many_files"
                "danger_audit_write_failed", "write_failed" -> "write_failed"
                else -> trimmed
            }
        }
        item.codes.forEach(::addToken)
        item.reasons.forEach(::addToken)
        addToken(item.code)
        if (item.writeFailure?.active == true) addToken("write_failed")

        return canonicalKeys.map { key ->
            when (key) {
                "too_large" -> {
                    if (item.limitBytes > 0) {
                        appString(
                            R.string.log_warning_reason_too_large_limit,
                            Format.bytes(item.totalBytes),
                            Format.bytes(item.limitBytes),
                        )
                    } else {
                        appString(R.string.log_warning_reason_too_large, Format.bytes(item.totalBytes))
                    }
                }
                "file_too_large" -> {
                    if (item.limitFileBytes > 0) {
                        appString(
                            R.string.log_warning_reason_file_too_large_limit,
                            Format.bytes(item.largestFileBytes),
                            Format.bytes(item.limitFileBytes),
                        )
                    } else {
                        appString(R.string.log_warning_reason_file_too_large, Format.bytes(item.largestFileBytes))
                    }
                }
                "too_many_files" -> {
                    if (item.limitCount > 0) {
                        appString(R.string.log_warning_reason_too_many_files_limit, item.fileCount, item.limitCount)
                    } else {
                        appString(R.string.log_warning_reason_too_many_files, item.fileCount)
                    }
                }
                "write_failed" -> {
                    val failures = item.writeFailure?.failureCount ?: 0
                    if (failures > 0) {
                        appString(R.string.log_warning_reason_write_failed_count, failures)
                    } else {
                        appString(R.string.log_warning_reason_write_failed)
                    }
                }
                else -> key
            }
        }
    }
}
