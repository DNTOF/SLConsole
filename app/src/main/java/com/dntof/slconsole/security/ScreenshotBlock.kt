// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.security

/**
 * 截图和录屏拦截。没写过偏好时默认开启，和以前一启动就加 FLAG_SECURE 一样。
 * 这里不碰 Android 窗口，单测可以直接跑；真正加旗标见 [applyScreenshotBlock]。
 */
object ScreenshotBlock {
    const val KEY = "prevent_screenshots"

    /** 与 [android.view.WindowManager.LayoutParams.FLAG_SECURE] 相同。 */
    const val FLAG_SECURE = 0x00002000

    const val DEFAULT = true

    fun resolve(stored: Boolean?): Boolean = stored ?: DEFAULT

    /** 只动 FLAG_SECURE 这一位，其它窗口标志保持原样。 */
    fun applyTo(flags: Int, preventScreenshots: Boolean, secureFlag: Int = FLAG_SECURE): Int =
        if (preventScreenshots) flags or secureFlag else flags and secureFlag.inv()

    fun isSecure(flags: Int, secureFlag: Int = FLAG_SECURE): Boolean = flags and secureFlag != 0
}

/**
 * 决定调用 addFlags 还是 clearFlags。窗口实现由调用方提供，方便单测记录调用。
 */
fun dispatchScreenshotBlock(
    preventScreenshots: Boolean,
    secureFlag: Int = ScreenshotBlock.FLAG_SECURE,
    addFlags: (Int) -> Unit,
    clearFlags: (Int) -> Unit,
) {
    if (preventScreenshots) addFlags(secureFlag) else clearFlags(secureFlag)
}

/**
 * 截图拦截开关的读写。SettingsStore 用同一套默认值和键把结果写进 DataStore。
 * 没写过时 [persisted] 是 null，读出来仍是开启。
 */
class PreventScreenshotsPreference(stored: Boolean? = null) {
    private var stored: Boolean? = stored

    fun enabled(): Boolean = ScreenshotBlock.resolve(stored)

    fun setEnabled(enabled: Boolean) {
        stored = enabled
    }

    fun toggle() {
        setEnabled(!enabled())
    }

    fun persisted(): Boolean? = stored

    fun reloaded(): PreventScreenshotsPreference = PreventScreenshotsPreference(stored)
}
