// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.security

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewParent
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.dntof.slconsole.ServiceLocator

fun Window.applyScreenshotBlock(preventScreenshots: Boolean) {
    dispatchScreenshotBlock(
        preventScreenshots = preventScreenshots,
        secureFlag = WindowManager.LayoutParams.FLAG_SECURE,
        addFlags = { addFlags(it) },
        clearFlags = { clearFlags(it) },
    )
}

/** 设置页在 DataStore 写完之前就能改当前 Activity 的旗标。 */
fun Context.applyScreenshotBlock(preventScreenshots: Boolean) {
    findActivity()?.window?.applyScreenshotBlock(preventScreenshots)
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

/** 对话框和底部弹层各自有窗口，不继承 Activity 上的 FLAG_SECURE。 */
internal fun View.findDialogWindow(): Window? {
    var parent: ViewParent? = this.parent
    while (parent != null) {
        if (parent is DialogWindowProvider) return parent.window
        parent = parent.parent
    }
    return null
}

/**
 * 放进对话框或底部弹层的内容里。开关变化时马上给这个窗口加或去掉 FLAG_SECURE。
 * 不是对话框窗口时什么都不做，Activity 窗口由 MainActivity 负责。
 */
@Composable
fun SecureScreenshotEffect() {
    val preventScreenshots by ServiceLocator.settingsStore.preventScreenshotsFlow
        .collectAsState(initial = ScreenshotBlock.DEFAULT)
    val view = LocalView.current
    SideEffect {
        view.findDialogWindow()?.applyScreenshotBlock(preventScreenshots)
    }
}
