// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 DNT_OF

package com.dntof.slconsole.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SpaceDashboard
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dntof.slconsole.ServiceLocator
import com.dntof.slconsole.analytics.UsageAnalytics
import com.microsoft.clarity.modifiers.clarityMask
import com.dntof.slconsole.data.local.GlassGuard
import com.dntof.slconsole.data.local.SignatureCheck
import com.dntof.slconsole.data.model.ServerConfig
import com.dntof.slconsole.data.remote.ServerRestartStore
import com.dntof.slconsole.data.repo.ControlRepository
import com.dntof.slconsole.data.repo.MonitorEngine
import com.dntof.slconsole.data.update.UpdateLinks
import com.dntof.slconsole.ui.components.AppBackdrop
import com.dntof.slconsole.ui.components.AppLayout
import com.dntof.slconsole.ui.components.AppSurface
import com.dntof.slconsole.ui.components.GlassRole
import com.dntof.slconsole.ui.components.LocalAppLayout
import com.dntof.slconsole.ui.components.LocalChromeBackdrop
import com.dntof.slconsole.ui.components.LocalLiquidGlass
import com.dntof.slconsole.ui.components.LocalOrbBackdrop
import com.dntof.slconsole.ui.components.RestartScheduledBanner
import com.dntof.slconsole.ui.components.StatusDot
import com.dntof.slconsole.ui.components.TlsPromptHost
import com.dntof.slconsole.ui.components.TlsStatusBanner
import com.dntof.slconsole.ui.components.UiColors
import com.dntof.slconsole.ui.components.liquidGlass
import com.dntof.slconsole.ui.components.rememberGlassBackdrops
import com.kyant.backdrop.backdrops.layerBackdrop
import com.dntof.slconsole.ui.screens.AdaptedPluginDetailScreen
import com.dntof.slconsole.ui.screens.AdaptedPluginsScreen
import com.dntof.slconsole.ui.screens.AboutScreen
import com.dntof.slconsole.ui.screens.AuditScreen
import com.dntof.slconsole.ui.screens.BansScreen
import com.dntof.slconsole.ui.screens.ConsoleScreen
import com.dntof.slconsole.ui.screens.DangerFilesScreen
import com.dntof.slconsole.ui.screens.DangerPluginsScreen
import com.dntof.slconsole.ui.screens.DangerRecordingsScreen
import com.dntof.slconsole.ui.screens.DangerReplaysScreen
import com.dntof.slconsole.ui.screens.DangerTerminalScreen
import com.dntof.slconsole.ui.screens.DangerZoneAuth
import com.dntof.slconsole.ui.screens.DangerZoneScreen
import com.dntof.slconsole.ui.screens.DashboardScreen
import com.dntof.slconsole.ui.screens.EventsScreen
import com.dntof.slconsole.ui.screens.FilesScreen
import com.dntof.slconsole.ui.screens.LogsScreen
import com.dntof.slconsole.ui.screens.MapScreen
import com.dntof.slconsole.ui.screens.MoreScreen
import com.dntof.slconsole.ui.screens.OnboardingScreen
import com.dntof.slconsole.ui.screens.AppLockGate
import com.dntof.slconsole.security.AppLock
import com.dntof.slconsole.security.SecureScreenshotEffect
import com.dntof.slconsole.ui.screens.AllControlsScreen
import com.dntof.slconsole.ui.screens.HitboxStatsScreen
import com.dntof.slconsole.ui.screens.PlayersScreen
import com.dntof.slconsole.ui.screens.PluginsScreen
import com.dntof.slconsole.ui.screens.RemoteScreen
import com.dntof.slconsole.ui.screens.ReportsScreen
import com.dntof.slconsole.ui.screens.ServerEditScreen
import com.dntof.slconsole.ui.screens.ServersScreen
import com.dntof.slconsole.ui.screens.SettingsScreen
import com.dntof.slconsole.ui.screens.VoiceScreen
import kotlinx.coroutines.launch
import com.dntof.slconsole.data.update.UpdateChecker
import com.dntof.slconsole.ui.components.UpdateDialog
import androidx.compose.ui.res.stringResource
import com.dntof.slconsole.R
import androidx.annotation.StringRes

val LocalSnackbarHost = staticCompositionLocalOf<SnackbarHostState> {
    error("SnackbarHostState not provided")
}

/** 设置页和关于页用来重新打开新手引导。 */
val LocalReplayOnboarding = staticCompositionLocalOf<() -> Unit> { {} }

/** 底栏/系统导航区高度。列表用它加 contentPadding,视口本身仍延伸到栏下。 */
val LocalBottomChrome = staticCompositionLocalOf { 0.dp }

/** 顶栏高度。滚动内容用它做 contentPadding,静止时第一项仍在顶栏下面。 */
val LocalTopChrome = staticCompositionLocalOf { 0.dp }

/**
 * 当前窗口里软键盘挡住的高度。
 * 优先用 [WindowInsets.ime];MIUI/HyperOS 经常把 inset 报成 0,这时改用可见区域被挡住的高度。
 */
data class ImeLift(val overlap: Dp, val rootHeightPx: Int)

val LocalImeLift = staticCompositionLocalOf { ImeLift(0.dp, 0) }

/** 内容最后一项和悬浮胶囊之间再留一截,避免贴在胶囊上。 */
private val BottomChromeGap = 12.dp

/** 比导航栏更高才当成键盘,避免手势条被算进 IME。 */
private const val ImeOverlapSlopDp = 80f

internal fun visibleKeyboardOverlapPx(view: View): Int {
    if (!view.isAttachedToWindow || view.height <= 0) return 0
    val rect = android.graphics.Rect()
    view.getWindowVisibleDisplayFrame(rect)
    if (rect.bottom <= 0) return 0
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    val overlap = location[1] + view.height - rect.bottom
    val slop = (view.resources.displayMetrics.density * ImeOverlapSlopDp).toInt()
    return if (overlap > slop) overlap else 0
}

/** 窗口已经被键盘顶上去时,Compose 再垫一次就会空出两截。 */
private fun viewStillFillsScreen(view: View): Boolean {
    if (!view.isAttachedToWindow || view.height <= 0) return true
    val location = IntArray(2)
    view.getLocationOnScreen(location)
    val slop = (view.resources.displayMetrics.density * ImeOverlapSlopDp).toInt()
    return location[1] + view.height >= view.rootView.height - slop
}

@Composable
fun rememberImeLift(): ImeLift {
    val view = LocalView.current
    val density = LocalDensity.current
    val insetBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    var framePx by remember { mutableIntStateOf(0) }
    var rootHeight by remember { mutableIntStateOf(0) }
    var fillsScreen by remember { mutableStateOf(true) }
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            val nextOverlap = visibleKeyboardOverlapPx(view)
            val nextHeight = view.height
            val nextFills = viewStillFillsScreen(view)
            if (nextOverlap != framePx) framePx = nextOverlap
            if (nextHeight != rootHeight) rootHeight = nextHeight
            if (nextFills != fillsScreen) fillsScreen = nextFills
        }
        val observer = view.viewTreeObserver
        observer.addOnGlobalLayoutListener(listener)
        framePx = visibleKeyboardOverlapPx(view)
        rootHeight = view.height
        fillsScreen = viewStillFillsScreen(view)
        onDispose {
            if (observer.isAlive) observer.removeOnGlobalLayoutListener(listener)
        }
    }
    val frameBottom = with(density) { framePx.toDp() }
    // 窗口已经缩到键盘上方时,再垫 inset 会空出两截;这时靠 rootHeight 变化重新 bringIntoView。
    val overlap = if (fillsScreen) maxOf(insetBottom, frameBottom) else 0.dp
    return ImeLift(overlap, rootHeight)
}

@Composable
fun PaddingValues.withBottomChrome(): PaddingValues {
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val ime = LocalImeLift.current.overlap
    val chrome = LocalBottomChrome.current + BottomChromeGap
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding() + LocalTopChrome.current,
        end = calculateEndPadding(direction),
        // 键盘比胶囊高时用键盘高度,列表才能把最后一项滚到键盘上面。两者取较大值,不叠两截空白。
        bottom = calculateBottomPadding() + maxOf(chrome, ime),
    )
}

/** 不滚动的一块内容从顶栏下沿开始排,避免标题被玻璃盖住。 */
@Composable
fun Modifier.belowTopBar(): Modifier = padding(top = LocalTopChrome.current)

/**
 * 放在 verticalScroll 里面:视口铺到顶栏和底栏之下,首尾内容仍停在栏外。
 */
@Composable
fun Modifier.scrollUnderChrome(): Modifier {
    val top = LocalTopChrome.current
    val chrome = LocalBottomChrome.current + BottomChromeGap
    val ime = LocalImeLift.current.overlap
    return padding(top = top, bottom = maxOf(chrome, ime))
}

/**
 * 把固定在底部的控件抬到胶囊之上。键盘弹出时改用 IME 高度,
 * 输入框跟着键盘走,不会和胶囊高度叠成两截空白。
 */
@Composable
fun Modifier.bottomChromePadding(): Modifier {
    val chrome = LocalBottomChrome.current + BottomChromeGap
    val ime = LocalImeLift.current.overlap
    return padding(bottom = maxOf(chrome, ime))
}

/**
 * 聚焦时把输入框滚到软键盘上方。
 * 视口仍然铺满全屏(边到边),默认的 bring-into-view 会把被键盘挡住的区域也当成可见。
 * 这里请求一块比输入框再高出键盘高度的区域,滚动容器就会把输入框停在键盘上沿。
 */
@Composable
fun Modifier.keepAboveIme(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val lift = LocalImeLift.current
    val density = LocalDensity.current
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(focused, lift.overlap, lift.rootHeightPx, size) {
        if (!focused || size.height == 0) return@LaunchedEffect
        withFrameNanos { }
        val extra = with(density) { (lift.overlap + 12.dp).toPx() }
        requester.bringIntoView(
            Rect(
                left = 0f,
                top = 0f,
                right = size.width.toFloat().coerceAtLeast(1f),
                bottom = size.height + extra,
            ),
        )
    }
    return this
        .clarityMask()
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .onFocusEvent { focused = it.hasFocus || it.isFocused }
}

object Routes {
    const val DASHBOARD = "dashboard"
    const val PLAYERS = "players"
    const val HITBOX = "hitbox?playerId={playerId}&userId={userId}"

    fun hitbox(playerId: Int? = null, userId: String? = null): String {
        val pid = playerId?.toString().orEmpty()
        val uid = android.net.Uri.encode(userId.orEmpty())
        return "hitbox?playerId=$pid&userId=$uid"
    }
    const val CONSOLE = "console"
    const val REMOTE = "remote"
    const val EVENTS = "events"
    const val MORE = "more"
    const val BANS = "bans"
    const val LOGS = "logs"
    const val AUDIT = "audit"
    const val PLUGINS = "plugins"
    const val ADAPTED = "adapted"
    const val ADAPTED_DETAIL = "adaptedDetail/{pluginId}"

    fun adaptedDetail(id: String): String = "adaptedDetail/${android.net.Uri.encode(id)}"
    const val MAPS = "maps"
    const val VOICE = "voice"
    const val FILES = "files"
    const val REPORTS = "reports"
    const val SERVERS = "servers"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val ALL_CONTROLS = "allControls"
    const val DANGER_ZONE = "dangerZone"
    const val DANGER_RECORDINGS = "dangerRecordings"
    const val DANGER_PLUGINS = "dangerPlugins"
    const val DANGER_REPLAYS = "dangerReplays"
    const val DANGER_FILES = "dangerFiles"
    const val DANGER_TERMINAL = "dangerTerminal"
    const val SERVER_EDIT = "serverEdit?serverId={serverId}"

    fun serverEdit(id: String?): String = "serverEdit?serverId=${id ?: ""}"

    val DANGER_SUB_ROUTES = setOf(DANGER_RECORDINGS, DANGER_PLUGINS, DANGER_REPLAYS, DANGER_FILES, DANGER_TERMINAL)
    val DANGER_ROUTES = setOf(DANGER_ZONE) + DANGER_SUB_ROUTES

    val SUB_ROUTES = setOf(
        BANS, LOGS, AUDIT, PLUGINS, ADAPTED, ADAPTED_DETAIL, REMOTE, EVENTS, VOICE, FILES, REPORTS, SERVERS, SETTINGS, ABOUT, HITBOX, ALL_CONTROLS, DANGER_ZONE, DANGER_RECORDINGS, DANGER_PLUGINS, DANGER_REPLAYS, DANGER_FILES, DANGER_TERMINAL, SERVER_EDIT,
    )

    val SUB_TITLES = mapOf(
        BANS to R.string.common_bans,
        LOGS to R.string.common_server_logs,
        AUDIT to R.string.common_control_audit,
        PLUGINS to R.string.common_plugins,
        ADAPTED to R.string.common_adapted_plugins,
        ADAPTED_DETAIL to R.string.app_root_plugin_details,
        REMOTE to R.string.common_remote_control,
        EVENTS to R.string.common_live_events,
        VOICE to R.string.common_voice_monitor,
        FILES to R.string.common_files,
        REPORTS to R.string.common_reports,
        SERVERS to R.string.common_servers,
        SETTINGS to R.string.common_settings,
        ABOUT to R.string.common_about,
        HITBOX to R.string.hitbox_title,
        ALL_CONTROLS to R.string.all_controls_title,
        DANGER_ZONE to R.string.common_danger_zone,
        DANGER_RECORDINGS to R.string.danger_recordings_title,
        DANGER_PLUGINS to R.string.danger_plugins_title,
        DANGER_REPLAYS to R.string.danger_replays_title,
        DANGER_FILES to R.string.danger_files_title,
        DANGER_TERMINAL to R.string.danger_terminal_title,
        SERVER_EDIT to R.string.app_root_edit_server,
    )
}

private data class TabItem(val route: String, @StringRes val label: Int, val icon: ImageVector, val iconSelected: ImageVector)

private val TABS = listOf(
    TabItem(Routes.DASHBOARD, R.string.common_overview, Icons.Outlined.SpaceDashboard, Icons.Filled.SpaceDashboard),
    TabItem(Routes.PLAYERS, R.string.common_players, Icons.Outlined.Groups, Icons.Filled.Groups),
    TabItem(Routes.CONSOLE, R.string.common_console, Icons.Outlined.Terminal, Icons.Filled.Terminal),
    TabItem(Routes.MAPS, R.string.common_map, Icons.Outlined.Map, Icons.Filled.Map),
    TabItem(Routes.MORE, R.string.common_hub, Icons.Outlined.Apps, Icons.Filled.Apps),
)

/** 读取当前活动服务器配置(无激活时回退到第一个)。 */
@Composable
fun rememberActiveServer(): ServerConfig? {
    val servers by ServiceLocator.serverStore.serversFlow.collectAsState(initial = emptyList())
    val activeId by ServiceLocator.serverStore.activeIdFlow.collectAsState(initial = null)
    return remember(servers, activeId) { servers.find { it.id == activeId } ?: servers.firstOrNull() }
}

@Composable
fun AppRoot(startupNotice: String? = null) {
    val navController = rememberNavController()
    val store = ServiceLocator.serverStore
    val scope = rememberCoroutineScope()

    val serversLoaded by store.serversFlow.collectAsState(initial = null)
    val activeId by store.activeIdFlow.collectAsState(initial = null)
    var onboardingCompleted by remember { mutableStateOf<Boolean?>(null) }
    var replayOnboarding by rememberSaveable { mutableStateOf(false) }
    // 生物识别解锁开关。读出来之前和转圈一起等，免得主界面先闪一下。
    val lockPref by ServiceLocator.settingsStore.biometricLockFlow.collectAsState(initial = null)
    val appUnlocked by AppLock.unlocked.collectAsState()
    LaunchedEffect(Unit) {
        ServiceLocator.settingsStore.onboardingCompletedFlow.collect { onboardingCompleted = it }
    }
    // 玻璃开关先按关闭绘制,DataStore 回来后再切,避免整屏转圈等这一项。
    val glassPref by ServiceLocator.settingsStore.liquidGlassFlow.collectAsState(initial = false)
    val signContext = LocalContext.current
    // 签名不一致时每次冷启动提示一次,关掉后本次进程内不再弹出
    var showUnofficial by remember {
        val report = SignatureCheck.report(signContext)
        // 差异位数和徽标配色两项独立判断，任意一项不对都提示。
        mutableStateOf(
            !SignatureCheck.noticeDismissed &&
                (report.mismatch != 0 || com.dntof.slconsole.ui.components.decodeBadgePalette(report.key) == null),
        )
    }
    if (showUnofficial) {
        UnofficialBuildDialog(onDismiss = {
            SignatureCheck.noticeDismissed = true
            showUnofficial = false
        })
    }
    // 第一次打开先不初始化 Clarity。引导完成或跳过之后标记才会变成 true，这里才开始听开关。
    // 选「不开启」，或在走到使用统计那一步之前跳过，偏好会写成 false，Clarity 不会被创建。
    LaunchedEffect(onboardingCompleted) {
        if (onboardingCompleted != true) return@LaunchedEffect
        ServiceLocator.settingsStore.usageAnalyticsFlow.collect { enabled ->
            UsageAnalytics.setEnabled(signContext, enabled)
        }
    }
    // 冷启动自动检查更新（开关关闭或 6 小时内查过就跳过）。失败不提示。
    LaunchedEffect(onboardingCompleted) {
        if (onboardingCompleted != true) return@LaunchedEffect
        runCatching { UpdateChecker.autoCheck(ServiceLocator.settingsStore) }
    }
    val servers = serversLoaded
    if (servers == null || onboardingCompleted == null || lockPref == null) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    // 上锁时只画锁屏，主界面不组合，内容不会露出来。同时停掉监控轮询，解锁后再按当前服务器恢复。
    if (lockPref == true && !appUnlocked) {
        SideEffect { MonitorEngine.setActive(null) }
        AppLockGate()
        return
    }
    val glassEnabled = glassPref
    val activeServer = remember(servers, activeId) { servers.find { it.id == activeId } ?: servers.firstOrNull() }
    val monitorState by MonitorEngine.state.collectAsState()
    val layout = when {
        LocalConfiguration.current.screenWidthDp >= 1000 -> AppLayout.Expanded
        LocalConfiguration.current.screenWidthDp >= 600 -> AppLayout.Medium
        else -> AppLayout.Compact
    }
    val (orbBackdrop, chromeBackdrop) = rememberGlassBackdrops()
    val context = LocalContext.current
    var glassFrames by remember { mutableIntStateOf(0) }
    // 必须在第一帧绘制前把「绘制未完成」写进磁盘。进程如果死在这一帧,下次启动会关掉玻璃。
    SideEffect {
        if (glassEnabled && glassFrames < 2) {
            GlassGuard.markRenderStart(context)
        }
    }

    LaunchedEffect(activeServer) {
        MonitorEngine.setActive(activeServer)
    }
    LaunchedEffect(servers) {
        ControlRepository.retainOnly(servers.map { it.id }.toSet())
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val restartNotices by ServerRestartStore.notices.collectAsState()
    val activeRestartNotice = activeServer?.id?.let { restartNotices[it] }
    LaunchedEffect(activeRestartNotice?.id) {
        val notice = activeRestartNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            com.dntof.slconsole.util.appString(R.string.danger_plugins_restart_banner_title, notice.data.inSeconds),
            withDismissAction = true,
        )
    }
    LaunchedEffect(startupNotice) {
        if (!startupNotice.isNullOrBlank()) snackbarHostState.showSnackbar(startupNotice)
    }
    LaunchedEffect(glassEnabled) {
        if (!glassEnabled) {
            glassFrames = 0
            GlassGuard.markRenderOk(context)
            return@LaunchedEffect
        }
        repeat(2) { withFrameNanos { } }
        glassFrames = 2
        GlassGuard.markRenderOk(context)
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    LaunchedEffect(currentRoute) {
        if (currentRoute != null && currentRoute !in Routes.DANGER_ROUTES) {
            DangerZoneAuth.revokeAll()
        }
    }
    val isSubRoute = currentRoute in Routes.SUB_ROUTES
    val selectedTab = when {
        TABS.any { it.route == currentRoute } -> currentRoute
        currentRoute == Routes.ALL_CONTROLS -> Routes.DASHBOARD
        isSubRoute -> Routes.MORE
        else -> currentRoute
    }

    val imeLift = rememberImeLift()
    // 转圈结束后主界面淡入，而不是一帧切换。透明度在 graphicsLayer 里读取，不触发重组。
    val appear = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, androidx.compose.animation.core.tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate))
    }
    CompositionLocalProvider(
        LocalSnackbarHost provides snackbarHostState,
        LocalLiquidGlass provides glassEnabled,
        LocalOrbBackdrop provides orbBackdrop,
        LocalChromeBackdrop provides chromeBackdrop,
        LocalAppLayout provides layout,
        LocalImeLift provides imeLift,
        LocalReplayOnboarding provides { replayOnboarding = true },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = appear.value }.clarityMask()) {
            if (layout == AppLayout.Compact) {
                CompactShell(
                    navController = navController,
                    currentRoute = currentRoute,
                    isSubRoute = isSubRoute,
                    selectedTab = selectedTab,
                    activeServer = activeServer,
                    servers = servers,
                    monitorState = monitorState,
                    snackbarHostState = snackbarHostState,
                    onSelectServer = { id -> scope.launch { store.setActive(id) } },
                )
            } else {
                WideShell(
                    navController = navController,
                    currentRoute = currentRoute,
                    isSubRoute = isSubRoute,
                    selectedTab = selectedTab,
                    expanded = layout == AppLayout.Expanded,
                    activeServer = activeServer,
                    servers = servers,
                    monitorState = monitorState,
                    snackbarHostState = snackbarHostState,
                    onSelectServer = { id -> scope.launch { store.setActive(id) } },
                )
            }
            if (onboardingCompleted == false || replayOnboarding) {
                OnboardingScreen(
                    replay = onboardingCompleted == true,
                    onFinished = { replayOnboarding = false },
                )
            } else {
                val pendingUpdate by UpdateChecker.pending.collectAsState()
                pendingUpdate?.let { info ->
                    UpdateDialog(
                        info = info,
                        onUpdate = {
                            UpdateChecker.dismiss()
                            val url = UpdateLinks.pageToOpen(info.apkUrl, info.pageUrl)
                            val parsed = android.net.Uri.parse(url)
                            if (parsed.scheme.equals("https", ignoreCase = true)) {
                                runCatching {
                                    context.startActivity(
                                        android.content.Intent(android.content.Intent.ACTION_VIEW, parsed)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        },
                        onLater = { UpdateChecker.dismiss() },
                        onIgnore = { scope.launch { UpdateChecker.ignore(ServiceLocator.settingsStore, info) } },
                    )
                }
            }
            TlsPromptHost(activeServer?.id)
        }
    }
}

@Composable
private fun UnofficialBuildDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            SecureScreenshotEffect()
            Text(stringResource(R.string.common_unofficial_build))
        },
        text = {
            Text(
                stringResource(R.string.app_root_packages_signature_doesnt_match_official, SignatureCheck.RELEASES_URL),
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_root_got)) }
        },
    )
}

/**
 * 色块层在内容下面,只给卡片采样。内容层包含色块和页面,顶栏与底栏在这层外面采样。
 */
@Composable
private fun BackdropScene(content: @Composable () -> Unit) {
    val glass = LocalLiquidGlass.current
    val orb = LocalOrbBackdrop.current
    val chrome = LocalChromeBackdrop.current
    if (glass && orb != null && chrome != null) {
        Box(Modifier.fillMaxSize().layerBackdrop(orb)) {
            AppBackdrop(true)
        }
        Box(Modifier.fillMaxSize().layerBackdrop(chrome)) {
            AppBackdrop(true)
            content()
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            AppBackdrop(false)
            content()
        }
    }
}

@Composable
private fun CompactShell(
    navController: NavHostController,
    currentRoute: String?,
    isSubRoute: Boolean,
    selectedTab: String?,
    activeServer: ServerConfig?,
    servers: List<ServerConfig>,
    monitorState: MonitorEngine.MonitorState,
    snackbarHostState: SnackbarHostState,
    onSelectServer: (String) -> Unit,
) {
    val density = LocalDensity.current
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var topBarHeight by remember { mutableStateOf(64.dp) }
    var bottomOverlay by remember { mutableStateOf(0.dp) }
    val showTabs = !isSubRoute
    val bottomChrome = if (showTabs) bottomOverlay else navInset
    Box(Modifier.fillMaxSize()) {
        BackdropScene {
            CompositionLocalProvider(
                LocalBottomChrome provides bottomChrome,
                LocalTopChrome provides topBarHeight,
            ) {
                AppNavHost(
                    navController = navController,
                    activeServer = activeServer,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(Modifier.align(Alignment.TopCenter).onSizeChanged {
            topBarHeight = with(density) { it.height.toDp() }
        }) {
            BarSurface {
                // 顶栏外壳（玻璃）保持不动，只淡入淡出里面的标题栏，避免玻璃层重建。
                androidx.compose.animation.Crossfade(
                    targetState = isSubRoute,
                    animationSpec = androidx.compose.animation.core.tween(220, easing = Motion.Standard),
                    label = "topBar",
                ) { sub ->
                    if (sub) {
                        SubRouteTopBar(currentRoute, activeServer) { navController.popBackStack() }
                    } else {
                        ServerTopBar(
                            active = activeServer,
                            servers = servers,
                            monitorState = monitorState,
                            onSelect = onSelectServer,
                            onManage = { navController.navigate(Routes.SERVERS) },
                            onAdd = { navController.navigate(Routes.serverEdit(null)) },
                            onRefresh = { MonitorEngine.refreshNow() },
                        )
                    }
                }
            }
        }
        // 进入二级页面时底栏向下滑出，返回时滑回。滑动只改位移，不改测量高度，列表留白不会跟着抖。
        androidx.compose.animation.AnimatedVisibility(
            visible = showTabs,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            enter = androidx.compose.animation.slideInVertically(
                androidx.compose.animation.core.tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate),
            ) { it } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(Motion.MEDIUM)),
            exit = androidx.compose.animation.slideOutVertically(
                androidx.compose.animation.core.tween(200, easing = Motion.EmphasizedAccelerate),
            ) { it } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { bottomOverlay = with(density) { it.height.toDp() } },
            ) {
                SlBottomNav(selectedTab) { navController.navigateTab(it) }
            }
        }
        SnackbarHost(
            snackbarHostState,
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomChrome + 8.dp).clarityMask(),
        )
    }
}

@Composable
private fun WideShell(
    navController: NavHostController,
    currentRoute: String?,
    isSubRoute: Boolean,
    selectedTab: String?,
    expanded: Boolean,
    activeServer: ServerConfig?,
    servers: List<ServerConfig>,
    monitorState: MonitorEngine.MonitorState,
    snackbarHostState: SnackbarHostState,
    onSelectServer: (String) -> Unit,
) {
    val density = LocalDensity.current
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val railWidth = if (expanded) 232.dp else 104.dp
    var topBarHeight by remember { mutableStateOf(64.dp) }
    Box(Modifier.fillMaxSize()) {
        BackdropScene {
            Column(
                Modifier
                    .padding(start = railWidth)
                    .fillMaxSize(),
            ) {
                if (isSubRoute) {
                    Box(Modifier.padding(top = topBarHeight)) {
                        SubRouteHeader(currentRoute) { navController.popBackStack() }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    CompositionLocalProvider(
                        LocalBottomChrome provides navInset,
                        LocalTopChrome provides if (isSubRoute) 0.dp else topBarHeight,
                    ) {
                        AppNavHost(
                            navController = navController,
                            activeServer = activeServer,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(start = railWidth)
                .fillMaxWidth()
                .onSizeChanged { topBarHeight = with(density) { it.height.toDp() } },
        ) {
            BarSurface {
                ServerTopBar(
                    active = activeServer,
                    servers = servers,
                    monitorState = monitorState,
                    onSelect = onSelectServer,
                    onManage = { navController.navigate(Routes.SERVERS) },
                    onAdd = { navController.navigate(Routes.serverEdit(null)) },
                    onRefresh = { MonitorEngine.refreshNow() },
                )
            }
        }
        Box(Modifier.align(Alignment.CenterStart).width(railWidth).fillMaxHeight()) {
            SlNavigationRail(
                selectedTab = selectedTab,
                expanded = expanded,
                onSelect = { navController.navigateTab(it) },
            )
        }
        SnackbarHost(
            snackbarHostState,
            Modifier.align(Alignment.BottomCenter).padding(start = railWidth, bottom = navInset + 8.dp).clarityMask(),
        )
    }
}

@Composable
private fun BarSurface(content: @Composable () -> Unit) {
    val glass = LocalLiquidGlass.current
    val bar = if (glass) {
        Modifier.liquidGlass(
            shape = RectangleShape,
            role = GlassRole.Chrome,
            dark = isSystemInDarkTheme(),
            framed = false,
        )
    } else {
        Modifier.background(MaterialTheme.colorScheme.surface)
    }
    Column(bar) {
        content()
        HorizontalDivider(
            color = if (glass) Color.White.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outlineVariant,
        )
        TlsStatusBanner()
        RestartScheduledBanner()
    }
}

@Composable
private fun AppNavHost(
    navController: NavHostController,
    activeServer: ServerConfig?,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.widthIn(max = 1100.dp).fillMaxHeight(),
            enterTransition = Motion.enter,
            exitTransition = Motion.exit,
            popEnterTransition = Motion.popEnter,
            popExitTransition = Motion.popExit,
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    onOpenPlayers = { navController.navigateTab(Routes.PLAYERS) },
                    onOpenControl = { navController.navigate(Routes.ALL_CONTROLS) },
                    onAddServer = { navController.navigate(Routes.serverEdit(null)) },
                    onNavigate = { route ->
                        val tab = route == Routes.DASHBOARD || route == Routes.PLAYERS ||
                            route == Routes.CONSOLE || route == Routes.MAPS || route == Routes.MORE
                        if (tab) navController.navigateTab(route) else navController.navigate(route)
                    },
                )
            }
            composable(Routes.PLAYERS) {
                PlayersScreen(onOpenHitbox = { playerId, userId ->
                    navController.navigate(Routes.hitbox(playerId, userId))
                })
            }
            composable(
                Routes.HITBOX,
                arguments = listOf(
                    navArgument("playerId") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("userId") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val playerId = entry.arguments?.getString("playerId").orEmpty().toIntOrNull()
                val userId = android.net.Uri.decode(entry.arguments?.getString("userId").orEmpty()).ifBlank { null }
                HitboxStatsScreen(initialPlayerId = playerId, initialUserId = userId)
            }
            composable(Routes.CONSOLE) { ConsoleScreen() }
            composable(Routes.REMOTE) { RemoteScreen() }
            composable(Routes.EVENTS) {
                EventsScreen(onOpenServerEdit = { navController.navigate(Routes.serverEdit(activeServer?.id)) })
            }
            composable(Routes.MORE) {
                MoreScreen(onNavigate = { navController.navigate(it) })
            }
            composable(Routes.BANS) { BansScreen() }
            composable(Routes.LOGS) { LogsScreen() }
            composable(Routes.AUDIT) { AuditScreen() }
            composable(Routes.PLUGINS) {
                PluginsScreen(onOpenAdapted = { navController.navigate(Routes.ADAPTED) })
            }
            composable(Routes.ADAPTED) {
                AdaptedPluginsScreen(onOpen = { navController.navigate(Routes.adaptedDetail(it)) })
            }
            composable(
                Routes.ADAPTED_DETAIL,
                arguments = listOf(navArgument("pluginId") { type = NavType.StringType }),
            ) { entry ->
                AdaptedPluginDetailScreen(
                    pluginId = android.net.Uri.decode(entry.arguments?.getString("pluginId").orEmpty()),
                )
            }
            composable(Routes.MAPS) { MapScreen() }
            composable(Routes.VOICE) { VoiceScreen() }
            composable(Routes.FILES) { FilesScreen() }
            composable(Routes.REPORTS) { ReportsScreen() }
            composable(Routes.SERVERS) {
                ServersScreen(
                    onEdit = { navController.navigate(Routes.serverEdit(it)) },
                    onAdd = { navController.navigate(Routes.serverEdit(null)) },
                )
            }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(
                Routes.SERVER_EDIT,
                arguments = listOf(navArgument("serverId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }),
            ) { entry ->
                ServerEditScreen(
                    serverId = entry.arguments?.getString("serverId")?.takeIf { it.isNotBlank() },
                    onDone = { navController.popBackStack() },
                )
            }
            composable(Routes.ABOUT) { AboutScreen() }
            composable(Routes.ALL_CONTROLS) {
                AllControlsScreen(
                    onNavigate = { route ->
                        val tab = route == Routes.DASHBOARD || route == Routes.PLAYERS ||
                            route == Routes.CONSOLE || route == Routes.MAPS || route == Routes.MORE
                        if (tab) navController.navigateTab(route) else navController.navigate(route)
                    },
                    onOpenConsole = { navController.navigateTab(Routes.CONSOLE) },
                )
            }
            composable(Routes.DANGER_ZONE) { entry ->
                DangerZoneScreen(
                    entryId = entry.id,
                    onExit = { navController.popBackStack() },
                    onNavigateTool = { route -> navController.navigate(route) },
                    keepAuthOnDispose = {
                        navController.currentDestination?.route in Routes.DANGER_SUB_ROUTES
                    },
                )
            }
            composable(Routes.DANGER_RECORDINGS) {
                DangerRecordingsScreen(
                    onExit = { navController.popBackStack() },
                )
            }
            composable(Routes.DANGER_PLUGINS) {
                DangerPluginsScreen(
                    onExit = { navController.popBackStack() },
                )
            }
            composable(Routes.DANGER_REPLAYS) {
                DangerReplaysScreen(
                    onExit = { navController.popBackStack() },
                )
            }
            composable(Routes.DANGER_FILES) {
                DangerFilesScreen(
                    onExit = { navController.popBackStack() },
                )
            }
            composable(Routes.DANGER_TERMINAL) {
                DangerTerminalScreen(
                    onExit = { navController.popBackStack() },
                )
            }
        }
    }
}

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubRouteTopBar(currentRoute: String?, active: ServerConfig?, onBack: () -> Unit) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        title = {
            Column {
                Text(Routes.SUB_TITLES[currentRoute]?.let { stringResource(it) } ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    active?.displayName ?: stringResource(R.string.app_root_no_server_added),
                    modifier = Modifier.clarityMask(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_root_back))
            }
        },
    )
}

@Composable
private fun SubRouteHeader(currentRoute: String?, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_root_back))
        }
        Text(
            Routes.SUB_TITLES[currentRoute]?.let { stringResource(it) } ?: "",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerTopBar(
    active: ServerConfig?,
    servers: List<ServerConfig>,
    monitorState: MonitorEngine.MonitorState,
    onSelect: (String) -> Unit,
    onManage: () -> Unit,
    onAdd: () -> Unit,
    onRefresh: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        title = {
            Row(
                Modifier.clickable { menuOpen = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(
                    color = when (monitorState) {
                        is MonitorEngine.MonitorState.Ready ->
                            if (monitorState.data.online) UiColors.Online else UiColors.Offline
                        is MonitorEngine.MonitorState.Loading -> UiColors.Pending
                        is MonitorEngine.MonitorState.Error -> UiColors.Offline
                        MonitorEngine.MonitorState.Idle -> UiColors.Unknown
                    },
                    size = 12.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f, fill = false).clarityMask()) {
                    Text(
                        active?.displayName ?: stringResource(R.string.app_root_no_server_added),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        active?.addressText ?: stringResource(R.string.app_root_add_server_from_menu),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Filled.ArrowDropDown, stringResource(R.string.app_root_switch_server))
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier.clarityMask(),
            ) {
                servers.forEach { server ->
                    DropdownMenuItem(
                        text = { Text(server.displayName, modifier = Modifier.clarityMask()) },
                        leadingIcon = {
                            if (server.id == active?.id) {
                                Icon(Icons.Filled.Check, null, Modifier.width(20.dp))
                            }
                        },
                        trailingIcon = {
                            Text(
                                server.addressText,
                                modifier = Modifier.clarityMask(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = {
                            onSelect(server.id)
                            menuOpen = false
                        },
                    )
                }
                if (servers.isNotEmpty()) HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.common_servers)) },
                    leadingIcon = { Icon(Icons.Filled.Dns, null) },
                    onClick = { onManage(); menuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.common_add_server)) },
                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                    onClick = { onAdd(); menuOpen = false },
                )
            }
        },
        actions = {
            IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, stringResource(R.string.app_root_refresh_now)) }
        },
    )
}

@Composable
private fun SlBottomNav(selectedTab: String?, onSelect: (String) -> Unit) {
    // 外层保持透明,系统导航区露出背后正在滚动的内容,而不是一条实色带
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        AppSurface(
            modifier = Modifier.fillMaxWidth(),
            role = GlassRole.Chrome,
            shape = RoundedCornerShape(32.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 4.dp, vertical = 6.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TABS.forEach { tab ->
                    NavTab(
                        tab = tab,
                        selected = selectedTab == tab.route,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelect(tab.route) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SlNavigationRail(
    selectedTab: String?,
    expanded: Boolean,
    onSelect: (String) -> Unit,
) {
    val width = if (expanded) 232.dp else 104.dp
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(10.dp),
    ) {
        AppSurface(
            modifier = Modifier.fillMaxSize(),
            role = GlassRole.Chrome,
            shape = RoundedCornerShape(28.dp),
        ) {
            Column(
                Modifier.fillMaxSize().padding(vertical = 12.dp, horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TABS.forEach { tab ->
                    RailTab(
                        tab = tab,
                        selected = selectedTab == tab.route,
                        expanded = expanded,
                        onClick = { onSelect(tab.route) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NavTab(
    tab: TabItem,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val pill = animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        androidx.compose.animation.core.tween(250, easing = Motion.Standard),
        label = "tabPill",
    )
    val scale by animateFloatAsState(
        if (selected) 1f else 0.94f,
        spring(dampingRatio = 0.75f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow),
        label = "tabScale",
    )
    Column(
        modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .width(40.dp)
                .height(28.dp)
                // 颜色在绘制阶段读取，动画过程中只重绘，不重组整个底栏。
                .drawBehind {
                    drawRoundRect(pill.value, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (selected) tab.iconSelected else tab.icon,
                stringResource(tab.label),
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            stringResource(tab.label),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RailTab(
    tab: TabItem,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val background = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent
    if (expanded) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(background)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (selected) tab.iconSelected else tab.icon,
                stringResource(tab.label),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(tab.label),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(background)
                .clickable(onClick = onClick)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                if (selected) tab.iconSelected else tab.icon,
                stringResource(tab.label),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Text(
                stringResource(tab.label),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
