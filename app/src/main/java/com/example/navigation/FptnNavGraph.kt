package com.example.navigation

import com.example.domain.model.GlowBarMode
import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.effects.AppAmbientGlowOverlay
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.LocalGlassDesign
import com.example.core.ui.effects.LocalGlassTiltState
import com.example.core.ui.effects.WaterWaveController
import com.example.core.ui.effects.fullScreenWaterWave
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.rememberGlassTiltState
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.rememberLocalizedEnvironment
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.FptnTheme
import com.example.core.ui.theme.LocalReducedMotion
import com.example.core.ui.theme.M3ExpressiveSprings
import com.example.core.ui.theme.rememberSystemReducedMotion
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.VpnConnectionState
import com.example.feature.appearance.AppearanceSettingsScreen
import com.example.feature.backup.BackupScreen
import com.example.feature.bypass.BypassSettingsScreen
import com.example.feature.dns.DnsSettingsScreen
import com.example.feature.easteregg.PacketRunnerEasterEggDialog
import com.example.feature.help.HelpGuideScreen
import com.example.feature.home.HomeScreen
import com.example.feature.hotspot.VpnHotspotScreen
import com.example.feature.logs.LogsScreen
import com.example.feature.onboarding.FptnTributeModal
import com.example.feature.onboarding.InteractiveSectionCoachOverlay
import com.example.feature.onboarding.LocalTourAnchorRegistry
import com.example.feature.onboarding.TourAnchorRegistry
import com.example.feature.onboarding.WelcomeShowcaseScreen
import com.example.feature.presets.ManualOverridesScreen
import com.example.feature.presets.PresetsSettingsScreen
import com.example.feature.root.RootSettingsScreen
import com.example.feature.routing.ServerRoutingScreen
import com.example.feature.routing.TunnelingSettingsScreen
import com.example.feature.settings.PermissionsScreen
import com.example.feature.settings.SettingsScreen
import com.example.feature.settings.StabilitySettingsScreen
import com.example.feature.share.ShareScreen
import com.example.feature.shared.FptnViewModel
import com.example.feature.tokens.TokenManagerScreen

object FptnRoutes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val SHARE = "share"

    const val SETTINGS_TOKENS = "settings_tokens"
    const val SETTINGS_PRESETS = "settings_presets"
    const val SETTINGS_OVERRIDES = "settings_overrides"
    const val SETTINGS_BYPASS = "settings_bypass"
    const val SETTINGS_DNS = "settings_dns"
    const val SETTINGS_TUNNELING = "settings_tunneling"
    const val SETTINGS_SERVER_ROUTING = "settings_server_routing"
    const val SETTINGS_HOTSPOT = "settings_hotspot"
    const val SETTINGS_ADAWAY = "settings_adaway"
    const val SETTINGS_ROOT = "settings_root"
    const val SETTINGS_ADDITIONAL = "settings_additional"
    const val SETTINGS_APPEARANCE = "settings_appearance"
    const val SETTINGS_PERMISSIONS = "settings_permissions"
    const val SETTINGS_LOGS = "settings_logs"
    const val SETTINGS_BACKUP = "settings_backup"
    const val SETTINGS_HELP_GUIDE = "settings_help_guide"
    const val SETTINGS_ORIG_BYPASS = "settings_orig_bypass"
    const val SETTINGS_ORIG_PER_APP = "settings_orig_per_app"
    const val SETTINGS_ORIG_EXPERIMENTAL = "settings_orig_experimental"
}

private val M3EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val M3EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
private val M3ExpressiveFastSpatial = CubicBezierEasing(0.14f, 0.88f, 0.22f, 1.0f)
private val topLevelRouteOrder = listOf(FptnRoutes.HOME, FptnRoutes.SETTINGS, FptnRoutes.SHARE)
private val topLevelRouteSet = topLevelRouteOrder.toSet()

private fun topLevelDirection(fromRoute: String?, toRoute: String?): Int {
    val fromIdx = topLevelRouteOrder.indexOf(fromRoute)
    val toIdx = topLevelRouteOrder.indexOf(toRoute)
    return if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
        if (toIdx > fromIdx) 1 else -1
    } else {
        1
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.monolithicEnterTransition(
    reducedMotion: Boolean,
): EnterTransition {
    if (reducedMotion) return fadeIn(animationSpec = tween(durationMillis = 120))
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val fromTop = fromRoute in topLevelRouteSet
    val toTop = toRoute in topLevelRouteSet
    return if (fromTop && toTop) {
        val dir = topLevelDirection(fromRoute, toRoute)
        // Snappy directional tab glide without offscreen scale compositing layer
        slideInHorizontally(
            initialOffsetX = { fullWidth -> (fullWidth * 0.045f * dir).toInt() },
            animationSpec = tween(durationMillis = 190, easing = M3EmphasizedDecelerate),
        ) + fadeIn(
            animationSpec = tween(durationMillis = 150, easing = M3EmphasizedDecelerate),
        )
    } else {
        // Crisp Shared-Axis X forward into detail screen
        slideInHorizontally(
            initialOffsetX = { fullWidth -> (fullWidth * 0.10f).toInt() },
            animationSpec = tween(durationMillis = 210, easing = M3EmphasizedDecelerate),
        ) + fadeIn(
            animationSpec = tween(durationMillis = 160, easing = M3EmphasizedDecelerate),
        )
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.monolithicExitTransition(
    reducedMotion: Boolean,
): ExitTransition {
    if (reducedMotion) return fadeOut(animationSpec = tween(durationMillis = 100))
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val fromTop = fromRoute in topLevelRouteSet
    val toTop = toRoute in topLevelRouteSet
    return if (fromTop && toTop) {
        val dir = topLevelDirection(fromRoute, toRoute)
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> -(fullWidth * 0.035f * dir).toInt() },
            animationSpec = tween(durationMillis = 150, easing = M3EmphasizedAccelerate),
        ) + fadeOut(
            animationSpec = tween(durationMillis = 115, easing = M3EmphasizedAccelerate),
        )
    } else {
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> -(fullWidth * 0.05f).toInt() },
            animationSpec = tween(durationMillis = 180, easing = M3EmphasizedDecelerate),
        ) + fadeOut(
            animationSpec = tween(durationMillis = 130, easing = M3EmphasizedAccelerate),
        )
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.monolithicPopEnterTransition(
    reducedMotion: Boolean,
): EnterTransition {
    if (reducedMotion) return fadeIn(animationSpec = tween(durationMillis = 120))
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val fromTop = fromRoute in topLevelRouteSet
    val toTop = toRoute in topLevelRouteSet
    return if (fromTop && toTop) {
        val dir = topLevelDirection(fromRoute, toRoute)
        slideInHorizontally(
            initialOffsetX = { fullWidth -> (fullWidth * 0.045f * dir).toInt() },
            animationSpec = tween(durationMillis = 180, easing = M3EmphasizedDecelerate),
        ) + fadeIn(
            animationSpec = tween(durationMillis = 140, easing = M3EmphasizedDecelerate),
        )
    } else {
        slideInHorizontally(
            initialOffsetX = { fullWidth -> -(fullWidth * 0.05f).toInt() },
            animationSpec = tween(durationMillis = 200, easing = M3EmphasizedDecelerate),
        ) + fadeIn(
            animationSpec = tween(durationMillis = 150, easing = M3EmphasizedDecelerate),
        )
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.monolithicPopExitTransition(
    reducedMotion: Boolean,
): ExitTransition {
    if (reducedMotion) return fadeOut(animationSpec = tween(durationMillis = 100))
    val fromRoute = initialState.destination.route
    val toRoute = targetState.destination.route
    val fromTop = fromRoute in topLevelRouteSet
    val toTop = toRoute in topLevelRouteSet
    return if (fromTop && toTop) {
        val dir = topLevelDirection(fromRoute, toRoute)
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> -(fullWidth * 0.035f * dir).toInt() },
            animationSpec = tween(durationMillis = 145, easing = M3EmphasizedAccelerate),
        ) + fadeOut(
            animationSpec = tween(durationMillis = 110, easing = M3EmphasizedAccelerate),
        )
    } else {
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> (fullWidth * 0.10f).toInt() },
            animationSpec = tween(durationMillis = 180, easing = M3EmphasizedAccelerate),
        ) + fadeOut(
            animationSpec = tween(durationMillis = 130, easing = M3EmphasizedAccelerate),
        )
    }
}

private data class TopTabItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val topTabs = listOf(
    TopTabItem(
        route = FptnRoutes.HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_tab_home",
    ),
    TopTabItem(
        route = FptnRoutes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings",
    ),
    TopTabItem(
        route = FptnRoutes.SHARE,
        labelRes = R.string.nav_share,
        selectedIcon = Icons.Rounded.Share,
        unselectedIcon = Icons.Outlined.Share,
        testTag = "nav_tab_share",
    ),
)

@Composable
fun FptnAppRoot(
    viewModel: FptnViewModel,
    deepLinkToken: String?,
    onDeepLinkConsumed: () -> Unit,
    onExitApp: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val baseContext = LocalContext.current
    val baseConfiguration = LocalConfiguration.current
    val localized = rememberLocalizedEnvironment(
        baseContext = baseContext,
        baseConfiguration = baseConfiguration,
        appLanguage = uiState.settings.appLanguage,
    )
    val context = localized.context
    val isRu = localized.isRussian
    val view = LocalView.current

    val hapticEngine = remember(baseContext) { HapticEngine(baseContext) }
    LaunchedEffect(uiState.settings.enableHaptics) {
        hapticEngine.isEnabled = uiState.settings.enableHaptics
    }

    val waterWaveController = remember { WaterWaveController() }
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var showEasterEggGame by remember { mutableStateOf(false) }
    var showFptnTributeOnly by remember { mutableStateOf(false) }
    var activeTutorialTopicIds by remember { mutableStateOf<List<String>?>(null) }
    val tourAnchorRegistry = remember { TourAnchorRegistry() }

    // [0]=lastOriginX, [1]=lastOriginY, [2]=containerRootX, [3]=containerRootY (non-State to avoid root recomposition on layout/drag)
    val waveCoords = remember { FloatArray(4) }
    var previousConnState by remember { mutableStateOf<VpnConnectionState>(VpnConnectionState.Disconnected) }

    fun toWaveLocalOrigin(): Offset = Offset(
        x = (waveCoords[0] - waveCoords[2]).coerceAtLeast(0f),
        y = (waveCoords[1] - waveCoords[3]).coerceAtLeast(0f),
    )

    LaunchedEffect(uiState.connectionState) {
        val current = uiState.connectionState
        val prev = previousConnState
        val shouldAnimate = com.example.vpn.service.VpnStateHolder.shouldAnimateCurrentTransition()
        if (current::class != prev::class && shouldAnimate) {
            when (current) {
                is VpnConnectionState.Connecting -> {
                    waterWaveController.triggerActionRipple(isConnect = true)
                    hapticEngine.onConnectingStart()
                }
                is VpnConnectionState.SwitchingServer -> {
                    waterWaveController.triggerActionRipple(isConnect = true)
                    hapticEngine.onSwitchingServerStart()
                }
                is VpnConnectionState.Reconnecting -> {
                    waterWaveController.triggerActionRipple(isConnect = true)
                    hapticEngine.onReconnectingPulse()
                }
                is VpnConnectionState.WaitingForNetwork -> {
                    hapticEngine.onReconnectingPulse()
                }
                is VpnConnectionState.Disconnecting -> {
                    waterWaveController.triggerActionRipple(isConnect = false)
                    hapticEngine.onDisconnectingStart()
                }
                is VpnConnectionState.Connected -> {
                    if (uiState.settings.enableWaterWaveEffect) {
                        waterWaveController.triggerWave(toWaveLocalOrigin(), isConnect = true)
                    } else {
                        waterWaveController.triggerActionRipple(isConnect = true)
                    }
                    hapticEngine.onConnectWaveLaunch()
                }
                is VpnConnectionState.Error -> {
                    waterWaveController.triggerActionRipple(isConnect = false)
                    hapticEngine.onConnectionError(view)
                }
                is VpnConnectionState.Disconnected -> {
                    if (prev is VpnConnectionState.Connected || prev is VpnConnectionState.Disconnecting) {
                        if (uiState.settings.enableWaterWaveEffect) {
                            waterWaveController.triggerWave(toWaveLocalOrigin(), isConnect = false)
                        } else {
                            waterWaveController.triggerActionRipple(isConnect = false)
                        }
                        hapticEngine.onDisconnectWaveLaunch()
                    }
                }
            }
        }
        previousConnState = current
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short,
            )
            viewModel.consumeSnackbar()
        }
    }

    var pendingDeepLinkToken by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(deepLinkToken) {
        if (!deepLinkToken.isNullOrBlank()) {
            pendingDeepLinkToken = deepLinkToken
            onDeepLinkConsumed()
        }
    }

    pendingDeepLinkToken?.let { tokenCandidate ->
        val preview = remember(tokenCandidate) {
            val trimmed = tokenCandidate.trim()
            if (trimmed.length <= 42) trimmed else "${trimmed.take(22)}…${trimmed.takeLast(12)}"
        }
        AlertDialog(
            onDismissRequest = { pendingDeepLinkToken = null },
            title = {
                Text(
                    tr(
                        isRu,
                        "Импортировать токен по ссылке?",
                        "Import token from link?",
                    ),
                )
            },
            text = {
                Text(
                    tr(
                        isRu,
                        "Внешнее приложение передало FPTN-токен:\n$preview\n\nДобавляйте токены только из проверенных источников.",
                        "An external app sent an FPTN token:\n$preview\n\nOnly import tokens from sources you trust.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeepLinkToken = null
                        viewModel.addTokenProfile(name = "", rawToken = tokenCandidate)
                    },
                    modifier = Modifier.testTag("deeplink_token_confirm_button"),
                ) {
                    Text(tr(isRu, "Импортировать", "Import"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeepLinkToken = null },
                    modifier = Modifier.testTag("deeplink_token_cancel_button"),
                ) {
                    Text(tr(isRu, "Отмена", "Cancel"))
                }
            },
        )
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startVpnConnection()
        } else {
            hapticEngine.onConnectionError(view)
            viewModel.showMessage(
                tr(
                    isRu,
                    "Для запуска туннеля требуется системное разрешение VPN",
                    "System VPN permission is required to start the tunnel",
                ),
            )
        }
    }

    fun handleToggleVpn(originRootPx: Offset) {
        waveCoords[0] = originRootPx.x
        waveCoords[1] = originRootPx.y
        val state = uiState.connectionState
        if (state is VpnConnectionState.Disconnecting) return
        val isStopping = state is VpnConnectionState.Connected ||
            state is VpnConnectionState.Connecting ||
            state is VpnConnectionState.SwitchingServer ||
            state is VpnConnectionState.Reconnecting ||
            state is VpnConnectionState.WaitingForNetwork
        if (isStopping) {
            viewModel.stopVpnConnection()
        } else {
            // In Stealth Root Mode, kernel TUN fptn0 does not require Android VpnService consent
            val useStealthRoot = uiState.isRootAvailable && uiState.settings.useRootMode
            if (useStealthRoot) {
                viewModel.startVpnConnection()
            } else {
                val prepareIntent = VpnService.prepare(context)
                if (prepareIntent != null) {
                    vpnPermissionLauncher.launch(prepareIntent)
                } else {
                    viewModel.startVpnConnection()
                }
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isTopLevelRoute = currentRoute == null || topTabs.any { it.route == currentRoute }

    // Never carry a stale snackbar from a previous screen over buttons on the newly opened screen.
    LaunchedEffect(currentRoute) {
        snackbarHostState.currentSnackbarData?.dismiss()
    }

    val glassDesignConfig = remember(
        uiState.settings.enableGlassDesign,
        uiState.settings.glassMaterialStyle,
        uiState.settings.glassTiltSpecular,
        uiState.settings.glassBlurStrength,
        uiState.settings.glassTintOpacity,
        uiState.settings.glassBorderHighlight,
        uiState.settings.glassRefractionShader,
    ) { uiState.settings.glassDesignConfig() }
    val glassTiltState = rememberGlassTiltState(
        enabled = glassDesignConfig.enabled && glassDesignConfig.tiltSpecular,
    )
    val reducedMotion = rememberSystemReducedMotion()
    var showSettingsTutorialPicker by remember { mutableStateOf(false) }

    CompositionLocalProvider(
        LocalContext provides localized.context,
        LocalConfiguration provides localized.configuration,
        LocalIsRussian provides localized.isRussian,
        LocalReducedMotion provides reducedMotion,
        LocalGlassDesign provides glassDesignConfig,
        LocalGlassTiltState provides glassTiltState,
        LocalTourAnchorRegistry provides tourAnchorRegistry,
        com.example.core.ui.effects.LocalGlowController provides waterWaveController,
    ) {
        FptnTheme(
            themeMode = uiState.settings.themeMode,
            dynamicColor = uiState.settings.dynamicColor,
            materialPalette = uiState.settings.materialPalette,
        ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    waveCoords[2] = pos.x
                    waveCoords[3] = pos.y
                }
                .fullScreenWaterWave(
                    controller = waterWaveController,
                    config = remember(
                        uiState.settings.waveSpeed,
                        uiState.settings.waveStrength,
                        uiState.settings.waveSmoothness,
                        uiState.settings.waveElasticity,
                        uiState.settings.waveTintStrength,
                        uiState.settings.waveDispersion,
                        uiState.settings.waveRingWidth,
                    ) { uiState.settings.waterWaveConfig() },
                ),
        ) {
            val useNavigationRail = maxWidth >= 600.dp
            val showDockedBottomBar = !useNavigationRail && isTopLevelRoute
            // Docked NavigationBar sits strictly below the NavHost viewport so scrolled cards,
            // lists, and buttons never get obscured or have taps intercepted by bottom navigation.
            val bottomNavInset = 12.dp

            Row(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = useNavigationRail,
                    enter = expandHorizontally(tween(260, easing = M3EmphasizedDecelerate)) + fadeIn(tween(220)),
                    exit = shrinkHorizontally(tween(200, easing = M3EmphasizedAccelerate)) + fadeOut(tween(150)),
                ) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        val railCs = MaterialTheme.colorScheme
                        val isOledRail = com.example.core.ui.theme.LocalIsOledTheme.current
                        val railBaseColor = if (isOledRail) {
                            lerp(Color.Black, railCs.primaryContainer, 0.22f)
                        } else {
                            railCs.surfaceContainer
                        }
                        NavigationRail(
                            containerColor = if (isOledRail) {
                                glassContainerColor(railBaseColor, tier = GlassTier.ELEVATED)
                            } else {
                                railBaseColor
                            },
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding(),
                        ) {
                            val railItemColors = NavigationRailItemDefaults.colors(
                                selectedIconColor = railCs.onPrimaryContainer,
                                selectedTextColor = railCs.primary,
                                indicatorColor = if (isOledRail) {
                                    railCs.primaryContainer.copy(alpha = 0.88f)
                                } else {
                                    railCs.secondaryContainer
                                },
                                unselectedIconColor = railCs.onSurfaceVariant,
                                unselectedTextColor = railCs.onSurfaceVariant,
                            )
                            topTabs.forEachIndexed { index, tab ->
                                val selected = navBackStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true ||
                                    (tab.route == FptnRoutes.SETTINGS && currentRoute?.startsWith("settings_") == true)
                                val iconScale by animateFloatAsState(
                                    targetValue = if (selected && !reducedMotion) 1.08f else 1f,
                                    animationSpec = if (reducedMotion) snap() else M3ExpressiveSprings.fastSpatial(),
                                    label = "railTabIconScale_${tab.route}",
                                )
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        waterWaveController.triggerSubtlePulse(
                                            originX = (index + 0.5f) / topTabs.size.toFloat(),
                                            isConnect = true,
                                            strength = 0.85f,
                                        )
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = iconScale
                                                scaleY = iconScale
                                            },
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    colors = railItemColors,
                                    modifier = Modifier.testTag(tab.testTag),
                                )
                            }
                        }
                        VerticalDivider(
                            color = railCs.outlineVariant.copy(alpha = if (isOledRail) 0.55f else 0.40f),
                        )
                    }
                }

                // Clean vertical layout: NavHost occupies the viewport cleanly above the docked NavigationBar.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = FptnRoutes.HOME,
                            modifier = Modifier.fillMaxSize(),
                            enterTransition = { monolithicEnterTransition(reducedMotion) },
                            exitTransition = { monolithicExitTransition(reducedMotion) },
                            popEnterTransition = { monolithicPopEnterTransition(reducedMotion) },
                            popExitTransition = { monolithicPopExitTransition(reducedMotion) },
                        ) {
                            composable(FptnRoutes.HOME) {
                                HomeScreen(
                                    uiState = uiState,
                                    hapticEngine = hapticEngine,
                                    bottomNavInset = bottomNavInset,
                                    applyNavBarsInset = useNavigationRail,
                                    isRouteActive = currentRoute == null || currentRoute == FptnRoutes.HOME,
                                    tourDemoMode = !activeTutorialTopicIds.isNullOrEmpty() && (currentRoute == null || currentRoute == FptnRoutes.HOME),
                                    onToggleConnection = ::handleToggleVpn,
                                onWaveOriginUpdated = { origin ->
                                    waveCoords[0] = origin.x
                                    waveCoords[1] = origin.y
                                },
                                onSelectAutoServer = viewModel::selectAutoServer,
                                onSelectServer = viewModel::selectServer,
                                onSelectSortOrder = viewModel::updateServerSortOrder,
                                onRefreshPing = {
                                    viewModel.refreshPings(onSonarPulse = {
                                        hapticEngine.onPingSonarPulse()
                                    })
                                },
                                onRefreshHealth = { viewModel.refreshPermissionsAndRootHealth(verifyRoot = false) },
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onDismissRootRevokedWarning = viewModel::dismissRootRevokedWarning,
                                onSelectSlidingTunnel = viewModel::updateSlidingTunnelMode,
                                onSelectBypassMethod = viewModel::updateBypassMethod,
                                onApplyPreset = viewModel::applyNetworkPreset,
                                onSelectDnsMode = viewModel::selectDnsMode,
                                onSelectDnsEntry = viewModel::selectDnsEntry,
                                onCycleDnsModeQuick = viewModel::cycleDnsModeQuick,
                                onToggleRootModeQuick = viewModel::setRootModeEnabled,
                                onToggleStallWatchdogQuick = viewModel::setStallWatchdogEnabled,
                                onSelectMtuQuick = viewModel::updateTunMtu,
                                onToggleSmartRfQuick = viewModel::setSmartRfRouting,
                                onSelectBypassRegion = viewModel::updateBypassRegion,
                                onToggleAutoFailover = viewModel::setAutoFailoverServer,
                                onToggleAutoSwitchPresetQuick = viewModel::setAutoSwitchPresetsByNetwork,
                                onToggleHapticsQuick = viewModel::setEnableHaptics,
                                onAddQuickTile = viewModel::addHomeQuickTile,
                                onRemoveQuickTile = viewModel::removeHomeQuickTile,
                                onMoveQuickTile = viewModel::moveHomeQuickTile,
                                onReorderQuickTiles = viewModel::reorderHomeQuickTiles,
                                onResetQuickTiles = viewModel::resetHomeQuickTiles,
                                onShowLockedMessage = {
                                    viewModel.showMessage(
                                        tr(
                                            isRu,
                                            "Сначала отключите VPN, чтобы изменить сетевые параметры без конфликтов",
                                            "Disconnect VPN first to change network settings cleanly",
                                        ),
                                    )
                                },
                                onDismissError = viewModel::dismissConnectionError,
                                onAutoHealConnection = viewModel::autoHealConnection,
                                onAcceptFailoverSuggestion = viewModel::acceptCriticalFailoverSuggestion,
                                onDismissFailoverSuggestion = viewModel::dismissCriticalFailoverSuggestion,
                                onRefreshWeatherPassive = {
                                    if (uiState.settings.weatherEffectMode == com.example.domain.model.WeatherEffectMode.AUTO_LOCATION) {
                                        viewModel.refreshLiveWeather(force = false)
                                    }
                                },
                                onNavigateToTokens = {
                                    navController.navigate(FptnRoutes.SETTINGS_TOKENS)
                                },
                                onNavigateToPresets = {
                                    navController.navigate(FptnRoutes.SETTINGS_PRESETS)
                                },
                                onNavigateToManualOverrides = {
                                    navController.navigate(FptnRoutes.SETTINGS_OVERRIDES)
                                },
                                onNavigateToBypass = {
                                    navController.navigate(FptnRoutes.SETTINGS_BYPASS)
                                },
                                onNavigateToDns = {
                                    navController.navigate(FptnRoutes.SETTINGS_DNS)
                                },
                                onNavigateToTunneling = {
                                    navController.navigate(FptnRoutes.SETTINGS_TUNNELING)
                                },
                                onNavigateToPermissions = {
                                    navController.navigate(FptnRoutes.SETTINGS_PERMISSIONS)
                                },
                                onNavigateToLogs = {
                                    navController.navigate(FptnRoutes.SETTINGS_LOGS)
                                },
                                onNavigateToHotspot = {
                                    navController.navigate(FptnRoutes.SETTINGS_HOTSPOT)
                                },
                                onNavigateToServerRouting = {
                                    navController.navigate(FptnRoutes.SETTINGS_SERVER_ROUTING)
                                },
                                onNavigateToRoot = {
                                    navController.navigate(FptnRoutes.SETTINGS_ROOT)
                                },
                                onNavigateToAppearance = {
                                    navController.navigate(FptnRoutes.SETTINGS_APPEARANCE)
                                },
                                onNavigateToAdditional = {
                                    navController.navigate(FptnRoutes.SETTINGS_ADDITIONAL)
                                },
                                onToggleHotspotSharing = viewModel::toggleDirectRootHotspotWithVpn,
                                onToggleHotspotTtl = viewModel::setHotspotBypassCarrierTtl,
                                onToggleWifiRepeater = viewModel::toggleWifiDirectRepeater,
                                onToggleKillSwitchQuick = viewModel::setEnableKillSwitch,
                                onToggleKeepAliveQuick = viewModel::setKeepAliveOnTaskRemoved,
                                onToggleSpeedGraphQuick = viewModel::setShowSpeedGraph,
                                onToggleIpv6Quick = viewModel::setAllowIpv6,
                                onSelectWeatherModeQuick = viewModel::setWeatherEffectMode,
                                onToggleSolarGlassQuick = viewModel::setEnableSolarAtmosphere,
                            )
                        }

                        composable(FptnRoutes.SETTINGS) {
                            val appUpdateStatus by viewModel.appUpdateStatus.collectAsStateWithLifecycle()
                            val openTokens = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_TOKENS) } }
                            val openPresets = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_PRESETS) } }
                            val openOverrides = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_OVERRIDES) } }
                            val openBypass = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_BYPASS) } }
                            val openDns = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_DNS) } }
                            val openTunneling = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_TUNNELING) } }
                            val openServerRouting = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_SERVER_ROUTING) } }
                            val openHotspot = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_HOTSPOT) } }
                            val openAdAway = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_ADAWAY) } }
                            val openRoot = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_ROOT) } }
                            val openAdditional = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_ADDITIONAL) } }
                            val openAppearance = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_APPEARANCE) } }
                            val openPermissions = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_PERMISSIONS) } }
                            val openLogs = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_LOGS) } }
                            val openBackup = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_BACKUP) } }
                            val openOrigBypass = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_ORIG_BYPASS) } }
                            val openOrigPerApp = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_ORIG_PER_APP) } }
                            val openOrigExperimental = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_ORIG_EXPERIMENTAL) } }
                            val openHelpGuide = remember(navController) { { navController.navigate(FptnRoutes.SETTINGS_HELP_GUIDE) } }
                            val checkForUpdates = remember(viewModel) { { viewModel.checkForAppUpdates(manual = true) } }
                            val refreshProjectMeta = remember(viewModel) { { viewModel.refreshProjectMetaIfNeeded(force = true) } }
                            val showLockedMessage = remember(viewModel, isRu) {
                                {
                                    viewModel.showMessage(
                                        tr(
                                            isRu,
                                            "Отключите VPN, чтобы изменить этот раздел без разрыва туннеля",
                                            "Disconnect VPN first to edit this section without dropping the tunnel",
                                        ),
                                    )
                                }
                            }
                            val confirmExit = remember(viewModel, onExitApp) {
                                {
                                    viewModel.safeShutdownBeforeExit {
                                        onExitApp()
                                    }
                                }
                            }
                            SettingsScreen(
                                uiState = uiState,
                                appUpdateStatus = appUpdateStatus,
                                hapticEngine = hapticEngine,
                                bottomNavInset = bottomNavInset,
                                applyNavBarsInset = useNavigationRail,
                                onOpenTokens = openTokens,
                                onOpenPresets = openPresets,
                                onOpenManualOverrides = openOverrides,
                                onOpenBypass = openBypass,
                                onOpenDns = openDns,
                                onOpenTunneling = openTunneling,
                                onOpenServerRouting = openServerRouting,
                                onOpenHotspot = openHotspot,
                                onOpenAdAway = openAdAway,
                                onOpenRoot = openRoot,
                                onOpenAdditional = openAdditional,
                                onOpenAppearance = openAppearance,
                                onOpenPermissions = openPermissions,
                                onOpenLogs = openLogs,
                                onOpenBackup = openBackup,
                                onOpenOrigBypass = openOrigBypass,
                                onOpenOrigPerApp = openOrigPerApp,
                                onOpenOrigExperimental = openOrigExperimental,
                                onOpenHelpGuide = openHelpGuide,
                                onOpenFptnTribute = { showFptnTributeOnly = true },
                                onReplayWelcomeShowcase = viewModel::replayWelcomeShowcase,
                                onOpenLiveTutorialPicker = { showSettingsTutorialPicker = true },
                                onLaunchEasterEgg = { showEasterEggGame = true },
                                onCheckForUpdates = checkForUpdates,
                                onRefreshProjectMeta = refreshProjectMeta,
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onSelectAppLanguage = viewModel::updateAppLanguage,
                                onToggleOriginalFptnSettingsOnly = viewModel::setOriginalFptnSettingsOnly,
                                onClearLogs = viewModel::clearLogs,
                                onShowLockedMessage = showLockedMessage,
                                onConfirmExit = confirmExit,
                                onNavigateToRoute = { route ->
                                    navController.navigate(route)
                                },
                            )
                        }

                        composable(FptnRoutes.SHARE) {
                            ShareScreen(
                                hapticEngine = hapticEngine,
                                bottomNavInset = bottomNavInset,
                                applyNavBarsInset = useNavigationRail,
                                onShowMessage = viewModel::showMessage,
                            )
                        }

                        composable(FptnRoutes.SETTINGS_TOKENS) {
                            TokenManagerScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onAddToken = viewModel::addTokenProfile,
                                onClearTokenError = viewModel::clearTokenError,
                                onRenameProfile = viewModel::renameTokenProfile,
                                onToggleProfileEnabled = viewModel::setTokenProfileEnabled,
                                onDeleteProfile = viewModel::deleteTokenProfile,
                                onReorderProfiles = viewModel::reorderTokenProfiles,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_PRESETS) {
                            PresetsSettingsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onToggleAutoSwitch = viewModel::setAutoSwitchPresetsByNetwork,
                                onApplyPreset = viewModel::applyNetworkPreset,
                                onSavePreset = viewModel::saveNetworkPreset,
                                onDuplicatePreset = viewModel::duplicateNetworkPreset,
                                onDeletePreset = viewModel::deleteNetworkPreset,
                                onRestoreDefaults = viewModel::restoreDefaultNetworkPresets,
                                onRegenerateRandomSnis = viewModel::regenerateRandomizedPresetSnis,
                                onResetPresetOverride = { viewModel.resetManualOverride(ManualOverrideKey.PRESET) },
                                onDismissHint = viewModel::dismissHint,
                                onSkipAllHints = { viewModel.setSkipAllHints(true) },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_OVERRIDES) {
                            ManualOverridesScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onResetOverride = viewModel::resetManualOverride,
                                onResetAll = viewModel::resetAllManualOverrides,
                                onSelectAutoServer = viewModel::selectAutoServer,
                                onSelectServer = viewModel::selectServer,
                                onApplyPreset = viewModel::applyNetworkPreset,
                                onSelectDnsMode = viewModel::selectDnsMode,
                                onSelectDnsEntry = viewModel::selectDnsEntry,
                                onSaveIpv4Dns = viewModel::updateDnsServers,
                                onSelectBypassMethod = viewModel::updateBypassMethod,
                                onSelectSniSpoofingMode = viewModel::updateSniSpoofingMode,
                                onSaveCustomSni = viewModel::updateCustomSni,
                                onPickRandomSni = { viewModel.pickRandomSni(regionOnly = true) },
                                onSelectSlidingTunnel = viewModel::updateSlidingTunnelMode,
                                onUpdateTunMtu = viewModel::updateTunMtu,
                                onToggleStallWatchdog = viewModel::setStallWatchdogEnabled,
                                onSelectWatchdogSensitivity = viewModel::updateWatchdogSensitivity,
                                onUpdateWatchdogProbeSec = viewModel::updateWatchdogProbeSec,
                                onUpdateWatchdogStallSec = viewModel::updateWatchdogStallSec,
                                onUpdateWatchdogCooldownSec = viewModel::updateWatchdogCooldownSec,
                                onToggleReconnectOnFailure = viewModel::setReconnectOnFailure,
                                onToggleReconnectOnNetworkChange = viewModel::setReconnectOnNetworkChange,
                                onUpdateMaxReconnectAttempts = viewModel::updateMaxReconnectAttempts,
                                onUpdateKeepaliveIntervalSec = viewModel::updateKeepaliveIntervalSec,
                                onUpdateNetworkSwitchDebounceSec = viewModel::updateNetworkSwitchDebounceSec,
                                onSelectBypassRegion = viewModel::updateBypassRegion,
                                onToggleSmartRfRouting = viewModel::setSmartRfRouting,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_BYPASS) {
                            BypassSettingsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onSelectBypassMethod = viewModel::updateBypassMethod,
                                onSelectSniSpoofingMode = viewModel::updateSniSpoofingMode,
                                onSaveCustomSni = { sni ->
                                    viewModel.updateCustomSni(sni)
                                    viewModel.showMessage(tr(isRu, "SNI обновлён: ${sni.trim()}", "SNI updated: ${sni.trim()}"))
                                },
                                onToggleAutoRotateSniDaily = viewModel::setAutoRotateSniDaily,
                                onRotateSniNow = viewModel::rotateSniNow,
                                onResetDefaultSni = viewModel::resetDefaultSni,
                                onPickRandomSni = viewModel::pickRandomSni,
                                onStartSniScan = { viewModel.startSniAutoScan() },
                                onStopSniScan = viewModel::stopSniAutoScan,
                                onSelectSlidingMode = viewModel::updateSlidingTunnelMode,
                                onApplyCountryDpiProfile = viewModel::applyCountryDpiProfile,
                                onScanCountryDpiProfile = viewModel::scanSniForCountryProfile,
                                onShowMessage = viewModel::showMessage,
                                onDismissHint = viewModel::dismissHint,
                                onSkipAllHints = { viewModel.setSkipAllHints(true) },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_DNS) {
                            DnsSettingsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onSelectDnsMode = viewModel::selectDnsMode,
                                onSelectDnsEntry = viewModel::selectDnsEntry,
                                onAddCustomDnsEntry = viewModel::addCustomDnsEntry,
                                onDeleteDnsEntry = viewModel::deleteDnsEntry,
                                onRestoreDefaultDns = viewModel::restoreDefaultDnsEntries,
                                onPingSmartDns = viewModel::pingSmartDnsEntries,
                                onSaveIpv4Dns = viewModel::updateDnsServers,
                                onResetDnsOverride = { viewModel.resetManualOverride(ManualOverrideKey.DNS) },
                                onDismissHint = viewModel::dismissHint,
                                onSkipAllHints = { viewModel.setSkipAllHints(true) },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_TUNNELING) {
                            TunnelingSettingsScreen(
                                uiState = uiState,
                                geoIpStateFlow = viewModel.geoIpStateFlow,
                                hapticEngine = hapticEngine,
                                onLoadApps = viewModel::loadInstalledAppsIfNeeded,
                                onSelectBypassRegion = viewModel::updateBypassRegion,
                                onToggleGeoIpAutoUpdate = viewModel::setGeoIpAutoUpdateEnabled,
                                onSelectGeoIpUpdateIntervalDays = viewModel::setGeoIpUpdateIntervalDays,
                                onRefreshGeoIpNow = viewModel::refreshGeoIpDatabaseNow,
                                onAddCustomDirectDomain = viewModel::addCustomDirectDomain,
                                onRemoveCustomDirectDomain = viewModel::removeCustomDirectDomain,
                                onAddCustomVpnDomain = viewModel::addCustomVpnDomain,
                                onRemoveCustomVpnDomain = viewModel::removeCustomVpnDomain,
                                onToggleUnlockProtectedRuWithRoot = viewModel::setUnlockProtectedRuWithRoot,
                                onSelectSplitMode = viewModel::updateSplitTunnelMode,
                                onTogglePackage = viewModel::togglePackageSelection,
                                onAddManualPackage = viewModel::addManualPackage,
                                onToggleIpv6 = viewModel::setAllowIpv6,
                                onSelectMtu = viewModel::updateTunMtu,
                                onSelectQuickSni = { sni ->
                                    viewModel.updateCustomSni(sni)
                                    viewModel.showMessage(tr(isRu, "SNI обновлён: $sni", "SNI updated: $sni"))
                                },
                                onPickRandomSni = viewModel::pickRandomSni,
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onOpenServerRouting = { navController.navigate(FptnRoutes.SETTINGS_SERVER_ROUTING) },
                                onDismissHint = viewModel::dismissHint,
                                onSkipAllHints = { viewModel.setSkipAllHints(true) },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_SERVER_ROUTING) {
                            ServerRoutingScreen(
                                uiState = uiState,
                                secondaryTunnelStatusesFlow = viewModel.secondaryTunnelStatusesFlow,
                                hapticEngine = hapticEngine,
                                onLoadApps = viewModel::loadInstalledAppsIfNeeded,
                                onSaveRule = viewModel::saveServerRoutingRule,
                                onToggleRuleEnabled = viewModel::toggleServerRoutingRuleEnabled,
                                onDeleteRule = viewModel::deleteServerRoutingRule,
                                onAddGlobalExclusion = viewModel::addServerRoutingGlobalExclusion,
                                onRemoveGlobalExclusion = viewModel::removeServerRoutingGlobalExclusion,
                                onDismissHint = viewModel::dismissHint,
                                onSkipAllHints = { viewModel.setSkipAllHints(true) },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_HOTSPOT) {
                            VpnHotspotScreen(
                                settings = uiState.settings,
                                isRootAvailable = uiState.isRootAvailable,
                                isRootActionBusy = uiState.isRootActionBusy,
                                rootProbeDetail = uiState.rootProbeDetail,
                                isVpnConnected = uiState.connectionState is VpnConnectionState.Connected,
                                hotspotStateFlow = viewModel.hotspotStateFlow,
                                hapticEngine = hapticEngine,
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onRefreshHotspot = viewModel::refreshHotspotStatus,
                                onToggleVpnSharing = viewModel::toggleVpnHotspotSharing,
                                onToggleDirectRootHotspot = viewModel::toggleDirectRootHotspotWithVpn,
                                onToggleInterface = viewModel::toggleHotspotInterface,
                                onToggleCarrierTtlBypass = viewModel::setHotspotBypassCarrierTtl,
                                onSelectTtlValue = viewModel::setHotspotTtlValue,
                                onToggleKillSwitch = viewModel::setHotspotKillSwitch,
                                onToggleAutoShareWithVpn = viewModel::setHotspotAutoShareWithVpn,
                                onSetUseSystemHotspotConfig = viewModel::setHotspotUseSystemConfig,
                                onSaveCustomHotspotConfig = viewModel::updateHotspotCustomConfig,
                                onAddManualInterface = viewModel::addHotspotManualInterface,
                                onRemoveManualInterface = viewModel::removeHotspotManualInterface,
                                onStartWifiRepeater = viewModel::startWifiDirectRepeater,
                                onStopWifiRepeater = viewModel::stopWifiDirectRepeater,
                                onShowMessage = viewModel::showMessage,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_ADAWAY) {
                            com.example.feature.adaway.AdAwaySettingsScreen(
                                isRootAvailable = uiState.isRootAvailable,
                                isRootActionBusy = uiState.isRootActionBusy,
                                hapticEngine = hapticEngine,
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_ROOT) {
                            RootSettingsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onToggleRootMode = viewModel::setRootModeEnabled,
                                onToggleAdaptiveBoost = viewModel::setRootAdaptiveBoostEnabled,
                                onToggleSecondaryVpnChaining = viewModel::setAllowSecondaryVpnChaining,
                                onToggleDnsRedirect = viewModel::setRootDnsRedirectEnabled,
                                onToggleGlobalTtl = viewModel::setRootGlobalTtlEnabled,
                                onUpdateGlobalTtlValue = viewModel::updateRootGlobalTtlValue,
                                onUpdateTunInterfaceName = viewModel::updateRootTunInterfaceName,
                                onOpenHotspot = { navController.navigate(FptnRoutes.SETTINGS_HOTSPOT) },
                                onOpenAdAway = { navController.navigate(FptnRoutes.SETTINGS_ADAWAY) },
                                onCleanupRulesNow = viewModel::cleanupRootRulesNow,
                                onDismissHint = viewModel::dismissHint,
                                onSkipAllHints = { viewModel.setSkipAllHints(true) },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_ADDITIONAL) {
                            StabilitySettingsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onUpdateAutoPingInterval = viewModel::updateAutoPingInterval,
                                onToggleReconnectOnFailure = viewModel::setReconnectOnFailure,
                                onToggleReconnectOnNetworkChange = viewModel::setReconnectOnNetworkChange,
                                onToggleCaptivePortalBypassPrompt = viewModel::setCaptivePortalBypassPromptEnabled,
                                onUpdateMaxReconnectAttempts = viewModel::updateMaxReconnectAttempts,
                                onUpdateReconnectDelaySec = viewModel::updateReconnectDelaySec,
                                onUpdateHandshakeTimeoutSec = viewModel::updateHandshakeTimeoutSec,
                                onUpdateWsOpenTimeoutSec = viewModel::updateWsOpenTimeoutSec,
                                onToggleStallWatchdog = viewModel::setStallWatchdogEnabled,
                                onSelectWatchdogSensitivity = viewModel::updateWatchdogSensitivity,
                                onUpdateWatchdogProbeSec = viewModel::updateWatchdogProbeSec,
                                onUpdateWatchdogStallSec = viewModel::updateWatchdogStallSec,
                                onUpdateWatchdogCooldownSec = viewModel::updateWatchdogCooldownSec,
                                onUpdateKeepaliveIntervalSec = viewModel::updateKeepaliveIntervalSec,
                                onUpdateNetworkSwitchDebounceSec = viewModel::updateNetworkSwitchDebounceSec,
                                onToggleAutoRotateSniOnFail = viewModel::setAutoRotateSniOnFail,
                                onToggleAutoFailoverServer = viewModel::setAutoFailoverServer,
                                onToggleKillSwitch = viewModel::setEnableKillSwitch,
                                onToggleKeepAliveOnTaskRemoved = viewModel::setKeepAliveOnTaskRemoved,
                                onSelectNotificationMode = viewModel::setNotificationDisplayMode,
                                onToggleTrafficNotification = viewModel::setShowTrafficNotification,
                                onToggleLiveActivityPill = viewModel::setShowLiveActivityPill,
                                onToggleShowSpeedInLiveActivityPill = viewModel::setShowSpeedInLiveActivityPill,
                                onToggleShowSpeedGraph = viewModel::setShowSpeedGraph,
                                onToggleAutoStartOnBoot = viewModel::setAutoStartOnBoot,
                                onOpenPermissions = { navController.navigate(FptnRoutes.SETTINGS_PERMISSIONS) },
                                onReplayWelcome = {
                                    activeTutorialTopicIds = null
                                    viewModel.replayWelcomeShowcase()
                                },
                                onStartTopicTutorial = { ids ->
                                    if (ids.isNotEmpty()) {
                                        activeTutorialTopicIds = ids
                                    }
                                },
                                onRestoreAllHints = {
                                    viewModel.setSkipAllHints(false)
                                    viewModel.showMessage(
                                        tr(
                                            isRu,
                                            "Все обучающие подсказки снова включены",
                                            "All educational hints have been restored",
                                        ),
                                    )
                                },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_APPEARANCE) {
                            AppearanceSettingsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onSelectThemeMode = viewModel::updateThemeMode,
                                onSelectAppLanguage = viewModel::updateAppLanguage,
                                onSelectBackgroundGradient = viewModel::updateBackgroundGradientStyle,
                                onToggleDynamicColor = viewModel::setDynamicColor,
                                onSelectMaterialPalette = viewModel::selectMaterialPalette,
                                onToggleHaptics = viewModel::setEnableHaptics,
                                onToggleTrafficNotification = viewModel::setShowTrafficNotification,
                                onToggleShowSpeedGraph = viewModel::setShowSpeedGraph,
                                onToggleFlagBackdrop = viewModel::setEnableFlagBackdrop,
                                onToggleFlagMatrixTransition = viewModel::setEnableFlagMatrixTransition,
                                onSelectFlagMatrixDirection = viewModel::updateFlagMatrixDirection,
                                onUpdateFlagMatrixAngleDegrees = viewModel::updateFlagMatrixAngleDegrees,
                                onToggleFlagMatrixRandomAngle = viewModel::setFlagMatrixRandomAngle,
                                onToggleFlagAngleSnapToTicks = viewModel::setFlagAngleSnapToTicks,
                                onUpdateFlagMatrixSpeed = viewModel::updateFlagMatrixSpeed,
                                onUpdateFlagMatrixZoom = viewModel::updateFlagMatrixZoom,
                                onToggleFlagMatrixHighlightServers = viewModel::setFlagMatrixHighlightServers,
                                onToggleFlagCoatOfArms = viewModel::setFlagShowCoatOfArms,
                                onUpdateFlagScale = viewModel::updateFlagBackdropScale,
                                onUpdateFlagDim = viewModel::updateFlagBackdropDim,
                                onUpdateFlagPhysics = viewModel::updateFlagPhysicsIntensity,
                                onToggleSolarAtmosphere = viewModel::setEnableSolarAtmosphere,
                                onUpdateSolarAtmosphereIntensity = viewModel::updateSolarAtmosphereIntensity,
                                onSelectWeatherEffectMode = viewModel::setWeatherEffectMode,
                                onToggleWeatherHaptics = viewModel::setEnableWeatherHaptics,
                                onUpdateWeatherIntensity = viewModel::updateWeatherIntensity,
                                onUpdateWeatherWindStrength = viewModel::updateWeatherWindStrength,
                                onUpdateWeatherFogDepth = viewModel::updateWeatherFogDepth,
                                onRefreshLiveWeather = { viewModel.refreshLiveWeather(force = true) },
                                onToggleWaterWaveEffect = viewModel::setEnableWaterWaveEffect,
                                onUpdateWaveSpeed = viewModel::updateWaveSpeed,
                                onUpdateWaveStrength = viewModel::updateWaveStrength,
                                onUpdateWaveSmoothness = viewModel::updateWaveSmoothness,
                                onUpdateWaveElasticity = viewModel::updateWaveElasticity,
                                onUpdateWaveTint = viewModel::updateWaveTintStrength,
                                onUpdateWaveDispersion = viewModel::updateWaveDispersion,
                                onUpdateWaveRingWidth = viewModel::updateWaveRingWidth,
                                onApplyWavePreset = viewModel::applyWavePreset,
                                onResetWaveDefaults = viewModel::resetWaveDefaults,
                                onTestWave = { isConnect ->
                                    waterWaveController.triggerWave(Offset.Unspecified, isConnect = isConnect)
                                },
                                onToggleGlassDesign = viewModel::setEnableGlassDesign,
                                onSelectGlassMaterialStyle = viewModel::selectGlassMaterialStyle,
                                onToggleGlassTiltSpecular = viewModel::setGlassTiltSpecular,
                                onUpdateGlassBlur = viewModel::updateGlassBlurStrength,
                                onUpdateGlassTint = viewModel::updateGlassTintOpacity,
                                onUpdateGlassBorder = viewModel::updateGlassBorderHighlight,
                                onToggleGlassRefraction = viewModel::setGlassRefractionShader,
                                onSelectGlowBarMode = viewModel::selectGlowBarMode,
                                onUpdateGlowBarIntensity = viewModel::updateGlowBarIntensity,
                                onToggleGlowBarReactToVpn = viewModel::setGlowBarReactToVpn,
                                onToggleGlowBarRootSystemHook = viewModel::setGlowBarRootSystemHook,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_PERMISSIONS) {
                            PermissionsScreen(
                                uiState = uiState,
                                hapticEngine = hapticEngine,
                                onRequestRootAccess = viewModel::requestRootAccessManually,
                                onVerifyRootLive = viewModel::verifyRootAccessLive,
                                onShowMessage = viewModel::showMessage,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_LOGS) {
                            LaunchedEffect(Unit) {
                                com.example.core.logging.AppLogStore.syncLogsSnapshot()
                            }
                            val liveLogs by viewModel.logsFlow.collectAsStateWithLifecycle()
                            LogsScreen(
                                logs = liveLogs,
                                hapticEngine = hapticEngine,
                                onExportLogs = viewModel::exportLogsText,
                                onClearLogs = viewModel::clearLogs,
                                onShowMessage = viewModel::showMessage,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_BACKUP) {
                            val backupPassphrase by viewModel.backupExportPassphrase.collectAsStateWithLifecycle()
                            val pendingEncryptedImport by viewModel.pendingEncryptedImportText.collectAsStateWithLifecycle()
                            BackupScreen(
                                hapticEngine = hapticEngine,
                                backupPassphrase = backupPassphrase,
                                onBackupPassphraseChange = viewModel::updateBackupExportPassphrase,
                                pendingEncryptedImportText = pendingEncryptedImport,
                                onDismissEncryptedImport = { viewModel.setPendingEncryptedImportText(null) },
                                onStorePendingFilePayload = viewModel::storePendingBackupFilePayload,
                                onConsumePendingFilePayload = viewModel::consumePendingBackupFilePayload,
                                onExportBackup = { pass, onReady ->
                                    viewModel.exportBackup(passphrase = pass, onReady = onReady)
                                },
                                onExportOfficialBackup = viewModel::exportOfficialCompatibleBackup,
                                onExportRawTokens = viewModel::exportRawTokensText,
                                onImportBackup = { json, pass ->
                                    viewModel.importBackup(jsonText = json, passphrase = pass)
                                },
                                onShowMessage = viewModel::showMessage,
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_HELP_GUIDE) {
                            HelpGuideScreen(
                                hapticEngine = hapticEngine,
                                onReplayWelcome = {
                                    activeTutorialTopicIds = null
                                    viewModel.replayWelcomeShowcase()
                                },
                                onStartTopicTutorial = { ids ->
                                    if (ids.isNotEmpty()) {
                                        activeTutorialTopicIds = ids
                                    }
                                },
                                onRestoreAllHints = {
                                    viewModel.setSkipAllHints(false)
                                    viewModel.showMessage(
                                        tr(
                                            isRu,
                                            "Все обучающие подсказки снова включены",
                                            "All educational hints have been restored",
                                        ),
                                    )
                                },
                                onNavigateBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_ORIG_BYPASS) {
                            com.example.feature.settings.OriginalFptnBypassScreen(
                                settings = uiState.settings,
                                sniCatalogCount = uiState.sniCatalog.size,
                                sniScanProgress = uiState.sniScanProgress,
                                isVpnActive = uiState.isVpnActive,
                                hapticEngine = hapticEngine,
                                onSelectConnectionStrategy = viewModel::updateSlidingTunnelMode,
                                onSelectBypassMethod = viewModel::updateBypassMethod,
                                onSelectSniSpoofingMode = viewModel::updateSniSpoofingMode,
                                onUpdateCustomSni = viewModel::updateCustomSni,
                                onResetDefaultSni = viewModel::resetDefaultSni,
                                onStartSniAutoScan = { viewModel.startSniAutoScan() },
                                onStopSniAutoScan = viewModel::stopSniAutoScan,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_ORIG_PER_APP) {
                            com.example.feature.settings.OriginalFptnPerAppScreen(
                                settings = uiState.settings,
                                installedApps = uiState.installedApps,
                                isLoadingApps = uiState.isLoadingApps,
                                isVpnActive = uiState.isVpnActive,
                                hapticEngine = hapticEngine,
                                onLoadInstalledApps = viewModel::loadInstalledAppsIfNeeded,
                                onSetSplitTunnelDomainsEnabled = viewModel::setSmartRfRouting,
                                onSaveDirectDomains = viewModel::replaceCustomDirectDomains,
                                onSelectSplitTunnelMode = viewModel::updateSplitTunnelMode,
                                onTogglePackage = viewModel::togglePackageSelection,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(FptnRoutes.SETTINGS_ORIG_EXPERIMENTAL) {
                            com.example.feature.settings.OriginalFptnExperimentalScreen(
                                settings = uiState.settings,
                                isVpnActive = uiState.isVpnActive,
                                hapticEngine = hapticEngine,
                                onSetBlockAdsDns = viewModel::setBlockAdsDns,
                                onSetDomainBlacklistEnabled = viewModel::setSmartRfRouting,
                                onSaveDomainBlacklist = viewModel::replaceCustomVpnDomains,
                                onSetCustomDnsEnabled = { enabled ->
                                    viewModel.selectDnsMode(
                                        if (enabled) com.example.domain.model.DnsMode.CUSTOM_IPV4
                                        else com.example.domain.model.DnsMode.AUTO_VPN,
                                    )
                                },
                                onUpdateCustomDnsIpv4 = { ip ->
                                    viewModel.updateDnsServers(ip, uiState.settings.dnsSecondary)
                                },
                                onSetShowTrafficInNotification = viewModel::setShowTrafficNotification,
                                onSetShowSpeedGraph = viewModel::setShowSpeedGraph,
                                onSetAutoFailoverServer = viewModel::setAutoFailoverServer,
                                onUpdateMaxReconnectAttempts = viewModel::updateMaxReconnectAttempts,
                                onUpdateReconnectDelaySec = viewModel::updateReconnectDelaySec,
                                onSetReconnectOnNetworkChange = viewModel::setReconnectOnNetworkChange,
                                onSetEnableKillSwitch = viewModel::setEnableKillSwitch,
                                onResetExperimentalDefaults = viewModel::resetOriginalExperimentalDefaults,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }

                    // Transparent floating Material 3 toast pill overlay at TopCenter:
                    // zero opaque background band, zero layout jump, never blocks bottom action buttons or NavigationBar.
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) { data ->
                        val msg = data.visuals.message
                        val lower = msg.lowercase()
                        val isWarning = lower.contains("сначала") ||
                            lower.contains("не найден") ||
                            lower.contains("ошибк") ||
                            lower.contains("требует") ||
                            lower.contains("отключите") ||
                            lower.contains("error") ||
                            lower.contains("failed") ||
                            lower.contains("disconnect") ||
                            lower.contains("required")
                        val isSuccess = lower.contains("обновл") ||
                            lower.contains("сохран") ||
                            lower.contains("включен") ||
                            lower.contains("готов") ||
                            lower.contains("updated") ||
                            lower.contains("saved") ||
                            lower.contains("restored")
                        val accentBg = when {
                            isWarning -> MaterialTheme.colorScheme.errorContainer
                            isSuccess -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.primaryContainer
                        }
                        val accentFg = when {
                            isWarning -> MaterialTheme.colorScheme.onErrorContainer
                            isSuccess -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onPrimaryContainer
                        }
                        val badgeIcon = when {
                            isWarning -> Icons.Rounded.WarningAmber
                            isSuccess -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.Info
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isWarning) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.34f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    },
                                ),
                                tonalElevation = 6.dp,
                                shadowElevation = 8.dp,
                                modifier = Modifier
                                    .widthIn(min = 220.dp, max = 460.dp)
                                    .clickable { data.dismiss() }
                                    .testTag("app_top_snackbar"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = accentBg,
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = badgeIcon,
                                                contentDescription = null,
                                                tint = accentFg,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = tr("Закрыть", "Dismiss"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable { data.dismiss() },
                                    )
                                }
                            }
                        }
                    }
                    }

                    // Docked Material 3 NavigationBar strictly below NavHost: zero overlap with lists or buttons.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showDockedBottomBar,
                        enter = expandVertically(
                            expandFrom = Alignment.Top,
                            animationSpec = tween(durationMillis = 220, easing = M3EmphasizedDecelerate),
                        ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                        exit = shrinkVertically(
                            shrinkTowards = Alignment.Top,
                            animationSpec = tween(durationMillis = 180, easing = M3EmphasizedAccelerate),
                        ) + fadeOut(animationSpec = tween(durationMillis = 140)),
                    ) {
                        val barCs = MaterialTheme.colorScheme
                        val isOledBar = com.example.core.ui.theme.LocalIsOledTheme.current
                        val navBarBaseColor = if (isOledBar) {
                            lerp(Color.Black, barCs.primaryContainer, 0.22f)
                        } else {
                            barCs.surfaceContainer
                        }
                        val navBarItemColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = barCs.onPrimaryContainer,
                            selectedTextColor = barCs.primary,
                            indicatorColor = if (isOledBar) {
                                barCs.primaryContainer.copy(alpha = 0.88f)
                            } else {
                                barCs.secondaryContainer
                            },
                            unselectedIconColor = barCs.onSurfaceVariant,
                            unselectedTextColor = barCs.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = barCs.outlineVariant.copy(alpha = if (isOledBar) 0.55f else 0.34f),
                            )
                            NavigationBar(
                                containerColor = if (isOledBar) {
                                    glassContainerColor(navBarBaseColor, tier = GlassTier.ELEVATED)
                                } else {
                                    navBarBaseColor
                                },
                                tonalElevation = 0.dp,
                            ) {
                                topTabs.forEachIndexed { index, tab ->
                                    val selected =
                                        navBackStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true
                                    val iconScale by animateFloatAsState(
                                        targetValue = if (selected && !reducedMotion) 1.08f else 1f,
                                        animationSpec = if (reducedMotion) snap() else M3ExpressiveSprings.fastSpatial(),
                                        label = "barTabIconScale_${tab.route}",
                                    )
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            hapticEngine.performSegmentTick(view)
                                            waterWaveController.triggerSubtlePulse(
                                                originX = (index + 0.5f) / topTabs.size.toFloat(),
                                                isConnect = true,
                                                strength = 0.88f,
                                            )
                                            navController.navigate(tab.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes),
                                                modifier = Modifier.graphicsLayer {
                                                    scaleX = iconScale
                                                    scaleY = iconScale
                                                },
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) },
                                        colors = navBarItemColors,
                                        modifier = Modifier.testTag(tab.testTag),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Living Google-spectrum ambient bottom glow coupled to wave physics (touch-transparent)
            // Pause GPU ambient glow while Welcome Showcase or Interactive Coach scrim is active
            val showWelcomeShowcase = uiState.isSettingsLoaded && !uiState.settings.hasSeenWelcomeShowcase
            val isLiveCoachActive = !showFptnTributeOnly && !activeTutorialTopicIds.isNullOrEmpty()
            if (!showWelcomeShowcase && !isLiveCoachActive) {
                AppAmbientGlowOverlay(
                    mode = uiState.settings.glowBarMode,
                    intensity = uiState.settings.glowBarIntensity,
                    reactToVpn = uiState.settings.glowBarReactToVpn,
                    connectionState = uiState.connectionState,
                    waterWaveController = waterWaveController,
                )
            }

            // Quick 14-section live tutorial picker opened directly from Settings header / quick card
            if (showSettingsTutorialPicker) {
                com.example.feature.onboarding.TutorialTopicPickerSheet(
                    hapticEngine = hapticEngine,
                    onDismiss = { showSettingsTutorialPicker = false },
                    onStartSelected = { ids ->
                        showSettingsTutorialPicker = false
                        if (ids.isNotEmpty()) {
                            activeTutorialTopicIds = ids
                        }
                    },
                )
            }

            // Material Design 3 First-Launch Welcome Showcase (pure opaque aurora backdrop)
            if (showWelcomeShowcase) {
                WelcomeShowcaseScreen(
                    hapticEngine = hapticEngine,
                    currentLanguage = uiState.settings.appLanguage,
                    onSelectLanguage = viewModel::updateAppLanguage,
                    projectMeta = uiState.projectMeta,
                    originalFptnSettingsOnly = uiState.settings.originalFptnSettingsOnly,
                    onToggleOriginalFptnSettingsOnly = viewModel::setOriginalFptnSettingsOnly,
                    onLaunchInteractiveTopics = { ids ->
                        viewModel.markWelcomeShowcaseSeen()
                        if (ids.isNotEmpty()) {
                            activeTutorialTopicIds = ids
                        }
                    },
                    onFinish = {
                        activeTutorialTopicIds = null
                        viewModel.markWelcomeShowcaseSeen()
                    },
                    onOpenHelpGuide = {
                        activeTutorialTopicIds = null
                        viewModel.markWelcomeShowcaseSeen()
                        navController.navigate(FptnRoutes.SETTINGS_HELP_GUIDE)
                    },
                )
            }

            // Standalone FPTN Tribute Modal (opened from FPTN pill in Settings without Welcome pager)
            if (showFptnTributeOnly && !showWelcomeShowcase) {
                FptnTributeModal(
                    projectMeta = uiState.projectMeta,
                    hapticEngine = hapticEngine,
                    onDismiss = { showFptnTributeOnly = false },
                )
            }

            // Interactive Live-Screen Section Coach (real measured spotlight + auto-scroll + instant Home return)
            val liveCoachTopics = activeTutorialTopicIds
            if (!showWelcomeShowcase && !showFptnTributeOnly && !liveCoachTopics.isNullOrEmpty()) {
                InteractiveSectionCoachOverlay(
                    topicIds = liveCoachTopics,
                    hapticEngine = hapticEngine,
                    onNavigateToRoute = { route ->
                        if (currentRoute != route) {
                            if (route == FptnRoutes.HOME) {
                                navController.popBackStack(FptnRoutes.HOME, inclusive = false)
                            } else {
                                navController.navigate(route) {
                                    popUpTo(FptnRoutes.HOME) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        }
                    },
                    onFinish = {
                        activeTutorialTopicIds = null
                    },
                )
            }

            // Hidden Google-style Easter Egg Mini-Game (7 taps on FPTN version badge in Settings)
            if (showEasterEggGame) {
                PacketRunnerEasterEggDialog(
                    bestScore = uiState.settings.easterEggBestScore,
                    hapticEngine = hapticEngine,
                    onRecordBestScore = viewModel::recordEasterEggScore,
                    onDismiss = { showEasterEggGame = false },
                )
            }
        }
    }
    }
}
