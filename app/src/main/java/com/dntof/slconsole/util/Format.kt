// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.dntof.slconsole.R

/** 指纹第三段（异或后），见 SignatureCheck.officialFingerprint。 */
internal val formatTable = intArrayOf(0xAC, 0x26, 0x62, 0x95, 0x94, 0xBC, 0xF6, 0xFB, 0x0C, 0x6A)

object Format {
    fun duration(totalSeconds: Int): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    fun relative(thenMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = (nowMs - thenMs) / 1000
        return when {
            diff < 2 -> appString(R.string.format_just_now)
            diff < 60 -> appPlural(R.plurals.format_seconds_ago, diff.toInt(), diff)
            diff < 3600 -> appPlural(R.plurals.format_minutes_ago, (diff / 60).toInt(), diff / 60)
            else -> appPlural(R.plurals.format_hours_ago, (diff / 3600).toInt(), diff / 3600)
        }
    }

    /** 封禁时间(unix 秒);0 表示永久。 */
    fun banExpiry(unixSeconds: Long): String {
        if (unixSeconds <= 0) return appString(R.string.format_permanent)
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(unixSeconds * 1000))
    }

    fun isoTime(iso: String?): String {
        if (iso.isNullOrBlank()) return ""
        return runCatching {
            val instant = java.time.Instant.parse(iso)
            SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(instant.toEpochMilli()))
        }.getOrDefault(iso.take(19))
    }

    fun bytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        return when {
            value < 1024 -> "$value B"
            value < 1024L * 1024 -> "%.1f KB".format(value / 1024.0)
            value < 1024L * 1024 * 1024 -> "%.1f MB".format(value / 1024.0 / 1024.0)
            else -> "%.1f GB".format(value / 1024.0 / 1024.0 / 1024.0)
        }
    }
}
