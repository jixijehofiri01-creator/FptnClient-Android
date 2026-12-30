package com.example.feature.home

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedCard
import com.example.core.ui.localization.tr
import com.example.feature.onboarding.tourAnchor
import com.example.vpn.hotspot.VpnHotspotManager
import com.example.domain.atmosphere.SolarAtmosphereEngine
import com.example.domain.model.BackgroundGradientStyle
import com.example.domain.model.BypassMethod
import com.example.domain.model.BypassRegion
import com.example.domain.model.DnsMode
import com.example.domain.model.FptnServer
import com.example.domain.model.HomeQuickTileId
import com.example.domain.model.SavedDnsEntry
import com.example.domain.model.ServerSortOrder
import com.example.domain.model.SlidingTunnelMode
import com.example.domain.model.VpnConnectionState
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.WeatherEffectMode
import com.example.core.haptics.HapticEngine
import com.example.core.ui.flags.CinematicFlagHeroBackdrop
import com.example.core.ui.theme.LocalReducedMotion
import com.example.core.ui.theme.M3ExpressiveSprings
import com.example.feature.shared.FptnUiState
import kotlinx.coroutines.delay

private val SmoothEase = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

private class HomeBackdropBrushCache {
    private val ovalCache = com.example.core.ui.effects.OvalFrostedEdgeBrushCache()

    fun drawBackdrop(
        scope: androidx.compose.ui.graphics.drawscope.DrawScope,
        gradientStyle: BackgroundGradientStyle,
        statusAccent: Color,
        secondaryAccent: Color,
        isConnected: Boolean,
    ) {
        if (gradientStyle == BackgroundGradientStyle.MINIMAL_CLEAN) return
        val strength = if (isConnected) 0.92f else 0.58f
        val (topColor, sideColor, accentColor) = when (gradientStyle) {
            BackgroundGradientStyle.MINIMAL_CLEAN -> return
            BackgroundGradientStyle.GLASS_AURORA -> Triple(statusAccent, secondaryAccent, statusAccent)
            BackgroundGradientStyle.DEEP_COSMOS -> Triple(Color(0xFF1D2B64), Color(0xFF2B3E8C), statusAccent)
            BackgroundGradientStyle.EMERALD_PULSE -> Triple(Color(0xFF00897B), Color(0xFF26A69A), Color(0xFF4DB6AC))
            BackgroundGradientStyle.SUNSET_GLOW -> Triple(Color(0xFFD84315), Color(0xFF8E24AA), Color(0xFFFF7043))
        }
        ovalCache.ensureUpdated(
            width = scope.size.width,
            height = scope.size.height,
            topColor = topColor,
            sideColor = sideColor,
            accentColor = accentColor,
            strength = strength,
        )
        ovalCache.drawInto(scope)
    }
}

@Composable
fun HomeScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    bottomNavInset: Dp,
    applyNavBarsInset: Boolean = false,
    isRouteActive: Boolean = true,
    tourDemoMode: Boolean = false,
    onToggleConnection: (originRootPx: Offset) -> Unit,
    onWaveOriginUpdated: (originRootPx: Offset) -> Unit,
    onSelectAutoServer: () -> Unit,
    onSelectServer: (FptnServer) -> Unit,
    onSelectSortOrder: (ServerSortOrder) -> Unit,
    onRefreshPing: () -> Unit,
    onRefreshHealth: () -> Unit,
    onVerifyRootLive: () -> Unit,
    onDismissRootRevokedWarning: () -> Unit,
    onSelectSlidingTunnel: (SlidingTunnelMode) -> Unit,
    onSelectBypassMethod: (BypassMethod) -> Unit,
    onApplyPreset: (String) -> Unit,
    onSelectDnsMode: (DnsMode) -> Unit,
    onSelectDnsEntry: (SavedDnsEntry) -> Unit = {},
    onCycleDnsModeQuick: () -> Unit = {},
    onToggleRootModeQuick: (Boolean) -> Unit,
    onToggleStallWatchdogQuick: (Boolean) -> Unit,
    onSelectMtuQuick: (Int) -> Unit,
    onToggleSmartRfQuick: (Boolean) -> Unit,
    onSelectBypassRegion: (BypassRegion) -> Unit = {},
    onToggleAutoFailover: (Boolean) -> Unit = {},
    onToggleAutoSwitchPresetQuick: (Boolean) -> Unit,
    onToggleHapticsQuick: (Boolean) -> Unit,
    onAddQuickTile: (HomeQuickTileId) -> Unit,
    onRemoveQuickTile: (HomeQuickTileId) -> Unit,
    onMoveQuickTile: (HomeQuickTileId, Int) -> Unit,
    onReorderQuickTiles: (List<HomeQuickTileId>) -> Unit = {},
    onResetQuickTiles: () -> Unit,
    onShowLockedMessage: () -> Unit,
    onDismissError: () -> Unit,
    onAutoHealConnection: () -> Unit = {},
    onAcceptFailoverSuggestion: () -> Unit = {},
    onDismissFailoverSuggestion: () -> Unit = {},
    onRefreshWeatherPassive: () -> Unit = {},
    onNavigateToTokens: () -> Unit,
    onNavigateToPresets: () -> Unit,
    onNavigateToManualOverrides: () -> Unit = {},
    onNavigateToBypass: () -> Unit,
    onNavigateToDns: () -> Unit,
    onNavigateToTunneling: () -> Unit,
    onNavigateToPermissions: () -> Unit,
    onNavigateToLogs: () -> Unit,
    onNavigateToHotspot: () -> Unit = {},
    onNavigateToServerRouting: () -> Unit = {},
    onNavigateToRoot: () -> Unit = {},
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToAdditional: () -> Unit = {},
    onToggleHotspotSharing: () -> Unit = {},
    onToggleHotspotTtl: (Boolean) -> Unit = {},
    onToggleWifiRepeater: () -> Unit = {},
    onToggleKillSwitchQuick: (Boolean) -> Unit = {},
    onToggleKeepAliveQuick: (Boolean) -> Unit = {},
    onToggleSpeedGraphQuick: (Boolean) -> Unit = {},
    onToggleIpv6Quick: (Boolean) -> Unit = {},
    onSelectWeatherModeQuick: (WeatherEffectMode) -> Unit = {},
    onToggleSolarGlassQuick: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val glowController = com.example.core.ui.effects.LocalGlowController.current

    var showServerPicker by remember { mutableStateOf(false) }
    var dismissedPermissionsBanner by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        onRefreshHealth()
    }

    val vpnConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            hapticEngine.performSuccess(view)
        }
        onRefreshHealth()
    }

    // Re-show permission banner if a previously granted permission is revoked later
    val permHealth = uiState.permissionHealth
    LaunchedEffect(
        permHealth.missingNotifications,
        permHealth.missingBatteryUnrestricted,
        permHealth.missingVpnConsent,
    ) {
        if (permHealth.hasMissingSystemPermissions) {
            dismissedPermissionsBanner = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshHealth()
                onRefreshWeatherPassive()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val connState = uiState.connectionState
    val isConnected = connState is VpnConnectionState.Connected
    val isVpnActive = uiState.isVpnActive
    val settings = uiState.settings

    // Periodically evaluate astronomical NOAA solar phase every 60s only when Home is active
    var solarMinuteTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(settings.enableSolarAtmosphere, isRouteActive) {
        if (settings.enableSolarAtmosphere && isRouteActive) {
            while (true) {
                solarMinuteTick = System.currentTimeMillis() / 60_000L
                delay(60_000L)
            }
        }
    }
    val solarState = remember(settings.enableSolarAtmosphere, solarMinuteTick) {
        if (settings.enableSolarAtmosphere) SolarAtmosphereEngine.evaluate() else null
    }

    // Cache last error info so AnimatedVisibility fades & collapses smoothly when Error clears
    var cachedErrorInfo by remember { mutableStateOf<VpnErrorInfo?>(null) }
    LaunchedEffect(connState) {
        if (connState is VpnConnectionState.Error) {
            cachedErrorInfo = connState.errorInfo
        }
    }

    val statusAccentState = animateColorAsState(
        targetValue = when (connState) {
            is VpnConnectionState.Connected -> MaterialTheme.colorScheme.tertiary
            is VpnConnectionState.SwitchingServer,
            is VpnConnectionState.Reconnecting,
            is VpnConnectionState.WaitingForNetwork,
            -> Color(0xFFE5A100)
            is VpnConnectionState.Connecting -> MaterialTheme.colorScheme.primary
            is VpnConnectionState.Disconnecting -> MaterialTheme.colorScheme.secondary
            is VpnConnectionState.Error -> MaterialTheme.colorScheme.error
            is VpnConnectionState.Disconnected -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(durationMillis = 560, easing = SmoothEase),
        label = "statusAccent",
    )
    val secondaryAccent = MaterialTheme.colorScheme.secondary
    val bgColor = MaterialTheme.colorScheme.background

    val effectiveWeatherMode = remember(settings.weatherEffectMode, uiState.liveWeather.condition) {
        when (settings.weatherEffectMode) {
            WeatherEffectMode.AUTO_LOCATION -> uiState.liveWeather.condition
            else -> settings.weatherEffectMode
        }
    }

    // Unrecognized server locations automatically resolve to Pirate Flag for the Mystery Glass Shatter reveal
    val activeHeroCountryCode = when (connState) {
        is VpnConnectionState.Connected -> connState.server.countryCode ?: com.example.domain.model.CountryFlagResolver.CODE_PIRATE
        is VpnConnectionState.SwitchingServer -> connState.toServer.countryCode ?: com.example.domain.model.CountryFlagResolver.CODE_PIRATE
        is VpnConnectionState.WaitingForNetwork -> connState.server.countryCode ?: com.example.domain.model.CountryFlagResolver.CODE_PIRATE
        else -> uiState.activeServer?.let { it.countryCode ?: com.example.domain.model.CountryFlagResolver.CODE_PIRATE }
    }

    val availableServerCountryCodes = remember(uiState.enabledServers) {
        uiState.enabledServers.mapNotNull { it.countryCode?.uppercase() }.toSet()
    }

    val backdropBrushCache = remember { HomeBackdropBrushCache() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .drawBehind {
                // When Time-of-Day is OFF, render the soft rounded-oval frosted edge-glass in the chosen gradient palette.
                // When Time-of-Day is ON, SolarAtmosphereBackdrop tints that exact same oval frosted glass in the time-of-day palette.
                if (solarState == null || !isRouteActive) {
                    backdropBrushCache.drawBackdrop(
                        scope = this,
                        gradientStyle = settings.backgroundGradientStyle,
                        statusAccent = statusAccentState.value,
                        secondaryAccent = secondaryAccent,
                        isConnected = isConnected,
                    )
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val reducedMotion = LocalReducedMotion.current

        // Subtle rounded-oval frosted edge-glass tinted in the current Time-of-Day palette
        if (solarState != null && isRouteActive) {
            com.example.core.ui.effects.SolarAtmosphereBackdrop(
                solarState = solarState,
                intensity = settings.solarAtmosphereIntensity,
                animate = !reducedMotion,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val isTabletTwoPane = maxWidth >= 600.dp

        // Large atmospheric silk-cloth flag backdrop (pauses GPU physics loop when off Home route)
        CinematicFlagHeroBackdrop(
            connectionState = connState,
            fallbackCountryCode = activeHeroCountryCode,
            enabled = settings.enableFlagBackdrop && isRouteActive,
            matrixTransitionEnabled = settings.enableFlagMatrixTransition,
            backdropScale = settings.flagBackdropScale,
            dimAmount = settings.flagBackdropDim,
            showCoatOfArms = settings.flagShowCoatOfArms,
            physicsIntensity = settings.flagPhysicsIntensity,
            hapticEngine = hapticEngine,
            matrixDirection = settings.flagMatrixDirection,
            matrixAngleDegrees = settings.flagMatrixAngleDegrees,
            matrixRandomAngle = settings.flagMatrixRandomAngle,
            matrixSpeed = settings.flagMatrixSpeed,
            matrixZoom = settings.flagMatrixZoom,
            highlightAvailableServers = settings.flagMatrixHighlightServers,
            availableServerCountryCodes = availableServerCountryCodes,
            modifier = Modifier.fillMaxSize(),
        )

        // Smooth crossfaded 3D volumetric weather atmosphere (only runs while Home route is active - zero background GPU waste!)
        if (isRouteActive) {
            androidx.compose.animation.Crossfade(
                targetState = effectiveWeatherMode,
                animationSpec = tween(durationMillis = 1400, easing = SmoothEase),
                label = "weatherSmoothCrossfade",
                modifier = Modifier.fillMaxSize(),
            ) { targetWeather ->
                if (targetWeather != WeatherEffectMode.OFF && targetWeather != WeatherEffectMode.AUTO_LOCATION) {
                    WeatherAtmosphereOverlay(
                        mode = targetWeather,
                        intensity = settings.weatherIntensity,
                        windStrength = settings.weatherWindStrength,
                        fogDepth = settings.weatherFogDepth,
                        enableHaptics = settings.enableHaptics && settings.enableWeatherHaptics,
                        onRaindropImpact = { strength, isDrizzle, isHeavy ->
                            hapticEngine.onRaindropImpact(
                                intensity = strength,
                                isDrizzle = isDrizzle,
                                isHeavy = isHeavy,
                            )
                        },
                        onThunderPulse = { hapticEngine.onDistantThunder() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val heroHeaderSection: @Composable () -> Unit = {
            val rootActiveMode = uiState.isRootAvailable && settings.useRootMode

            AssistChip(
                onClick = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToBypass()
                },
                modifier = if (reducedMotion) {
                    Modifier
                } else {
                    Modifier.animateContentSize(animationSpec = M3ExpressiveSprings.defaultSpatial())
                },
                label = {
                    Text(
                        text = if (rootActiveMode) {
                            "${stringResource(R.string.home_route_mode_root)} • ${settings.effectiveCensorshipStrategyName()}"
                        } else {
                            "${stringResource(R.string.home_route_mode_vpn)} • ${settings.effectiveCensorshipStrategyName()}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (rootActiveMode) Icons.Rounded.AdminPanelSettings else Icons.Rounded.Shield,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Bespoke Minimalist Animated Vector Shield Hero with exact shield-centered cracked glass on Error
            Box(
                modifier = Modifier.size(if (isTabletTwoPane) 192.dp else 176.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (connState is VpnConnectionState.Error) {
                    com.example.core.ui.effects.CrackedErrorGlassBackdrop(
                        isError = true,
                        centerYFraction = 0.50f,
                        modifier = Modifier.requiredSize(
                            if (isTabletTwoPane) 380.dp else 332.dp,
                        ),
                    )
                }
                MinimalistShieldHero(
                    connectionState = connState,
                    size = if (isTabletTwoPane) 178.dp else 162.dp,
                    disconnectedAtMillis = uiState.disconnectedAtMillis,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val statusTitleText = when (connState) {
                is VpnConnectionState.Disconnected -> stringResource(R.string.status_disconnected)
                is VpnConnectionState.Connecting -> stringResource(R.string.status_connecting)
                is VpnConnectionState.SwitchingServer -> stringResource(R.string.status_switching_server)
                is VpnConnectionState.Reconnecting -> stringResource(R.string.status_reconnecting)
                is VpnConnectionState.WaitingForNetwork -> tr("Ожидание сети", "Waiting for network")
                is VpnConnectionState.Connected -> stringResource(R.string.status_connected)
                is VpnConnectionState.Disconnecting -> stringResource(R.string.status_disconnecting)
                is VpnConnectionState.Error -> stringResource(R.string.status_error)
            }

            AnimatedContent(
                targetState = statusTitleText,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(150)).togetherWith(fadeOut(tween(120)))
                    } else {
                        (slideInVertically(tween(260, easing = SmoothEase)) { it / 4 } +
                            fadeIn(tween(240, easing = SmoothEase)))
                            .togetherWith(
                                slideOutVertically(tween(170, easing = SmoothEase)) { -it / 5 } +
                                    fadeOut(tween(150)),
                            )
                    }
                },
                label = "statusTitleAnim",
            ) { title ->
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_status_title"),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            val subtitleText = when (connState) {
                is VpnConnectionState.Connected -> buildString {
                    append("${connState.server.cleanDisplayTitle} • ${connState.assignedIp}")
                    if (connState.isRootMode) append(" • Root")
                    if (!connState.activeDohUrl.isNullOrBlank()) {
                        append(" • DoH")
                    } else {
                        append(" • DNS ${connState.dnsServer}")
                    }
                }
                is VpnConnectionState.Connecting -> connState.stage
                is VpnConnectionState.SwitchingServer -> {
                    val fromName = connState.fromServer?.cleanName
                    if (!fromName.isNullOrBlank()) {
                        "$fromName → ${connState.toServer.cleanName} • ${connState.stage}"
                    } else {
                        "${connState.toServer.cleanName} • ${connState.stage}"
                    }
                }
                is VpnConnectionState.Reconnecting -> "${connState.reason} (${connState.attempt}/${connState.maxAttempts})"
                is VpnConnectionState.WaitingForNetwork -> "${connState.server.cleanName} • ${connState.reason}"
                is VpnConnectionState.Disconnecting -> connState.stage
                is VpnConnectionState.Error -> connState.errorInfo.title
                is VpnConnectionState.Disconnected -> "SNI: ${settings.customSni}"
            }

            AnimatedContent(
                targetState = subtitleText,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(150)).togetherWith(fadeOut(tween(120)))
                    } else {
                        (slideInVertically(tween(250, easing = SmoothEase)) { it / 5 } +
                            fadeIn(tween(240, easing = SmoothEase)))
                            .togetherWith(
                                slideOutVertically(tween(160, easing = SmoothEase)) { -it / 6 } +
                                    fadeOut(tween(140)),
                            )
                    }
                },
                label = "statusSubtitleAnim",
            ) { subtitle ->
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (connState is VpnConnectionState.Error) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        val statusBannersSection: @Composable () -> Unit = {
            // Background Root revocation warning (when Root revoked in Magisk/KernelSU)
            AnimatedVisibility(
                visible = permHealth.rootRevokedWarning,
                enter = fadeIn(tween(280, easing = SmoothEase)) + expandVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
                exit = fadeOut(tween(200)) + shrinkVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
            ) {
                Column {
                    RootRevokedWarningBanner(
                        onRecheckRoot = {
                            hapticEngine.performNavigationClick(view)
                            onVerifyRootLive()
                            onDismissRootRevokedWarning()
                        },
                        onDismiss = {
                            hapticEngine.performNavigationClick(view)
                            onDismissRootRevokedWarning()
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            // Live background permission alert with direct 1-tap system links
            val showPermBanner = !dismissedPermissionsBanner &&
                permHealth.hasMissingSystemPermissions &&
                uiState.enabledServers.isNotEmpty()
            AnimatedVisibility(
                visible = showPermBanner,
                enter = fadeIn(tween(300, easing = SmoothEase)) + expandVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
                exit = fadeOut(tween(220)) + shrinkVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
            ) {
                Column {
                    MissingPermissionsBanner(
                        missingNotifications = permHealth.missingNotifications,
                        missingBatteryUnrestricted = permHealth.missingBatteryUnrestricted,
                        missingVpnConsent = permHealth.missingVpnConsent,
                        onGrantNotifications = {
                            hapticEngine.performNavigationClick(view)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        },
                                    )
                                }
                            } else {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                }
                            }
                        },
                        onGrantBattery = {
                            hapticEngine.performNavigationClick(view)
                            com.example.feature.settings.openAppBatterySettings(context)
                        },
                        onGrantVpn = {
                            hapticEngine.performNavigationClick(view)
                            val intent = runCatching { VpnService.prepare(context) }.getOrNull()
                            if (intent != null) {
                                vpnConsentLauncher.launch(intent)
                            } else {
                                onRefreshHealth()
                            }
                        },
                        onOpenPermissions = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateToPermissions()
                        },
                        onDismiss = {
                            hapticEngine.performNavigationClick(view)
                            dismissedPermissionsBanner = true
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            val failoverSuggestion = uiState.criticalFailoverSuggestion
            AnimatedVisibility(
                visible = failoverSuggestion != null,
                enter = fadeIn(tween(300, easing = SmoothEase)) + expandVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
                exit = fadeOut(tween(220)) + shrinkVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
            ) {
                if (failoverSuggestion != null) {
                    Column {
                        CriticalFailoverSuggestionBanner(
                            suggestion = failoverSuggestion,
                            onSwitchServer = {
                                hapticEngine.performSuccess(view)
                                onAcceptFailoverSuggestion()
                            },
                            onStay = {
                                hapticEngine.performNavigationClick(view)
                                onDismissFailoverSuggestion()
                            },
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }

            AnimatedVisibility(
                visible = connState is VpnConnectionState.Error,
                enter = fadeIn(tween(320, easing = SmoothEase)) + expandVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
                exit = fadeOut(tween(240, easing = SmoothEase)) + shrinkVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
            ) {
                val displayError = (connState as? VpnConnectionState.Error)?.errorInfo ?: cachedErrorInfo
                if (displayError != null) {
                    Column {
                        ConnectionErrorDiagnosticCard(
                            errorInfo = displayError,
                            onAutoHeal = {
                                hapticEngine.performSuccess(view)
                                onAutoHealConnection()
                            },
                            onOpenLogs = {
                                hapticEngine.performNavigationClick(view)
                                onNavigateToLogs()
                            },
                            onDismiss = {
                                hapticEngine.performNavigationClick(view)
                                onDismissError()
                            },
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }
            }
        }

        val connectAndServerSection: @Composable () -> Unit = {
            if (!uiState.isSettingsLoaded && uiState.enabledServers.isEmpty() && !tourDemoMode) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp)
                            .testTag("home_hydrating_slider_placeholder"),
                        shape = RoundedCornerShape(40.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)),
                    ) {}
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.80f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
                    ) {}
                }
            } else if (uiState.enabledServers.isEmpty() && !tourDemoMode) {
                EmptyTokenStateCard(
                    onAddToken = {
                        hapticEngine.performSuccess(view)
                        onNavigateToTokens()
                    },
                )
            } else {
                val isDemoPreview = uiState.enabledServers.isEmpty() && tourDemoMode
                val displayServer = uiState.activeServer ?: if (isDemoPreview) {
                    FptnServer(
                        id = -1L,
                        profileName = "FPTN",
                        name = "Amsterdam (NL)",
                        host = "nl.fptn.org",
                        port = 443,
                        md5Fingerprint = "",
                        isCensoredZone = false,
                        pingMs = 38,
                    )
                } else {
                    null
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tourAnchor("home_connect_slider"),
                ) {
                    PullToConnectTrack(
                        connectionState = connState,
                        enabled = !isDemoPreview,
                        hapticEngine = hapticEngine,
                        onToggleTriggered = onToggleConnection,
                        onOriginUpdated = onWaveOriginUpdated,
                        glowBarMode = settings.glowBarMode,
                        glowBarIntensity = settings.glowBarIntensity,
                        glowBarReactToVpn = settings.glowBarReactToVpn,
                        disconnectedAtMillis = uiState.disconnectedAtMillis,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Always unlocked - selecting a new server while connected seamlessly reconnects!
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tourAnchor("home_server_card"),
                ) {
                    ActiveServerSelectorCard(
                        server = displayServer,
                        autoSelect = settings.autoSelectBestServer,
                        isPinging = uiState.isPinging,
                        isVpnActive = isVpnActive,
                        isPickerOpen = showServerPicker,
                        showCoatOfArms = settings.flagShowCoatOfArms,
                        onOpenPicker = {
                            if (!isDemoPreview) {
                                hapticEngine.performNavigationClick(view)
                                glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = true, strength = 0.80f)
                                showServerPicker = true
                            }
                        },
                        onRefreshPing = {
                            if (!isDemoPreview) {
                                hapticEngine.performNavigationClick(view)
                                glowController?.triggerSubtlePulse(originX = 0.85f, isConnect = true, strength = 0.85f)
                                onRefreshPing()
                            }
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        val telemetryAndQuickGridSection: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = isConnected,
                enter = fadeIn(tween(360, easing = SmoothEase)) + expandVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
                exit = fadeOut(tween(240)) + shrinkVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow),
                ),
            ) {
                val connectedAt = (connState as? VpnConnectionState.Connected)?.connectedAtMillis ?: 0L
                Column {
                    LiveSpeedTelemetryCard(
                        connectedAtMillis = connectedAt,
                        showSpeedGraph = settings.showSpeedGraph,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Root-only 1-tap direct Wi-Fi Hotspot + VPN Sharing quick bar (shown when Hotspot tile is not already pinned)
            if (uiState.isRootAvailable && HomeQuickTileId.VPN_HOTSPOT !in settings.homeQuickTiles) {
                HomeDirectRootHotspotBar(
                    isVpnConnected = isConnected,
                    onToggleDirectHotspot = {
                        hapticEngine.performToggle(view, enabled = true)
                        onToggleHotspotSharing()
                    },
                    onOpenHotspotSettings = {
                        hapticEngine.performNavigationClick(view)
                        onNavigateToHotspot()
                    },
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .tourAnchor("home_quick_tiles"),
            ) {
            HomeQuickSettingsGrid(
                settings = settings,
                isRootAvailable = uiState.isRootAvailable,
                isVpnActive = isVpnActive,
                onSelectSlidingTunnel = { mode ->
                    hapticEngine.performToggle(view, enabled = true)
                    glowController?.triggerSubtlePulse(originX = 0.35f, isConnect = true, strength = 0.82f)
                    onSelectSlidingTunnel(mode)
                },
                onSelectBypassMethod = { method ->
                    hapticEngine.performToggle(view, enabled = true)
                    glowController?.triggerSubtlePulse(originX = 0.65f, isConnect = true, strength = 0.82f)
                    onSelectBypassMethod(method)
                },
                onApplyPreset = { presetId ->
                    hapticEngine.performSuccess(view)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = true, strength = 0.95f)
                    onApplyPreset(presetId)
                },
                onSelectDnsMode = { mode ->
                    hapticEngine.performToggle(view, enabled = true)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = true, strength = 0.82f)
                    onSelectDnsMode(mode)
                },
                onSelectDnsEntry = { entry ->
                    hapticEngine.performSuccess(view)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = true, strength = 0.88f)
                    onSelectDnsEntry(entry)
                },
                onCycleDnsMode = {
                    hapticEngine.performToggle(view, enabled = true)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = true, strength = 0.78f)
                    onCycleDnsModeQuick()
                },
                onToggleRootMode = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = enabled, strength = 0.92f)
                    onToggleRootModeQuick(enabled)
                },
                onToggleStallWatchdog = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = enabled, strength = 0.76f)
                    onToggleStallWatchdogQuick(enabled)
                },
                onSelectMtu = { mtu ->
                    hapticEngine.performToggle(view, enabled = true)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = true, strength = 0.76f)
                    onSelectMtuQuick(mtu)
                },
                onToggleSmartRf = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    glowController?.triggerSubtlePulse(originX = 0.50f, isConnect = enabled, strength = 0.82f)
                    onToggleSmartRfQuick(enabled)
                },
                onSelectBypassRegion = { region ->
                    hapticEngine.performToggle(view, enabled = true)
                    onSelectBypassRegion(region)
                },
                onToggleAutoFailover = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleAutoFailover(enabled)
                },
                onToggleAutoSwitchPreset = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleAutoSwitchPresetQuick(enabled)
                },
                onToggleHaptics = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleHapticsQuick(enabled)
                },
                onAddQuickTile = { tile ->
                    hapticEngine.performSuccess(view)
                    onAddQuickTile(tile)
                },
                onRemoveQuickTile = { tile ->
                    hapticEngine.performDestructiveAction(view)
                    onRemoveQuickTile(tile)
                },
                onMoveQuickTile = { tile, delta ->
                    hapticEngine.performSliderStep(view)
                    onMoveQuickTile(tile, delta)
                },
                onReorderQuickTiles = { newOrder ->
                    onReorderQuickTiles(newOrder)
                },
                hapticEngine = hapticEngine,
                onResetQuickTiles = {
                    hapticEngine.performSuccess(view)
                    onResetQuickTiles()
                },
                onVerifyRootAccess = {
                    hapticEngine.performSuccess(view)
                    onVerifyRootLive()
                },
                onLockedAttempt = {
                    hapticEngine.performLockedReject(view)
                    onShowLockedMessage()
                },
                onOpenPresetsSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToPresets()
                },
                onOpenManualOverrides = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToManualOverrides()
                },
                onOpenBypassSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToBypass()
                },
                onOpenDnsSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToDns()
                },
                onOpenTunnelingSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToTunneling()
                },
                onOpenLogs = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToLogs()
                },
                onOpenHotspotSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToHotspot()
                },
                onOpenServerRoutingSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToServerRouting()
                },
                onOpenRootSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToRoot()
                },
                onOpenAppearanceSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToAppearance()
                },
                onOpenAdditionalSettings = {
                    hapticEngine.performNavigationClick(view)
                    onNavigateToAdditional()
                },
                onToggleHotspotSharing = {
                    hapticEngine.performToggle(view, enabled = true)
                    onToggleHotspotSharing()
                },
                onToggleHotspotTtl = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleHotspotTtl(enabled)
                },
                onToggleWifiRepeater = {
                    hapticEngine.performToggle(view, enabled = true)
                    onToggleWifiRepeater()
                },
                onToggleKillSwitch = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleKillSwitchQuick(enabled)
                },
                onToggleKeepAlive = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleKeepAliveQuick(enabled)
                },
                onToggleSpeedGraph = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleSpeedGraphQuick(enabled)
                },
                onSelectAutoServerQuick = {
                    hapticEngine.performSuccess(view)
                    onSelectAutoServer()
                },
                onToggleIpv6 = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleIpv6Quick(enabled)
                },
                onSelectWeatherMode = { mode ->
                    hapticEngine.performToggle(view, mode != WeatherEffectMode.OFF)
                    onSelectWeatherModeQuick(mode)
                },
                onToggleSolarGlass = { enabled ->
                    hapticEngine.performToggle(view, enabled)
                    onToggleSolarGlassQuick(enabled)
                },
            )
            }

            Spacer(modifier = Modifier.height(22.dp))
        }

        if (isTabletTwoPane) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .let { m -> if (applyNavBarsInset) m.navigationBarsPadding() else m }
                    .widthIn(max = 1180.dp)
                    .padding(horizontal = 28.dp, vertical = 16.dp)
                    .padding(bottom = bottomNavInset),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    heroHeaderSection()
                    connectAndServerSection()
                }

                Column(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    statusBannersSection()
                    telemetryAndQuickGridSection()
                }
            }
        } else {
            val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val density = LocalDensity.current
            val statusBarTopPx = with(density) { statusBarTop.toPx() }
            val topFadeEndPx = with(density) { (statusBarTop + 22.dp).toPx() }
            val bottomFadePx = with(density) { 20.dp.toPx() }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .let { m -> if (applyNavBarsInset) m.navigationBarsPadding() else m }
                    .widthIn(max = 600.dp)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        // Pure transparent alpha dissolve (BlendMode.DstIn): fades scrolled cards
                        // cleanly into transparency under status icons with ZERO dark color bar over the wallpaper!
                        if (topFadeEndPx > 1f) {
                            val clearStop = (statusBarTopPx * 0.65f / topFadeEndPx).coerceIn(0.08f, 0.65f)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    clearStop to Color.Transparent,
                                    1.0f to Color.Black,
                                    startY = 0f,
                                    endY = topFadeEndPx,
                                ),
                                size = Size(size.width, topFadeEndPx),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        if (bottomFadePx > 1f && size.height > bottomFadePx * 2f) {
                            val startY = size.height - bottomFadePx
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Black,
                                    1.0f to Color.Transparent,
                                    startY = startY,
                                    endY = size.height,
                                ),
                                topLeft = Offset(0f, startY),
                                size = Size(size.width, bottomFadePx),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = statusBarTop + 12.dp,
                    bottom = bottomNavInset + 18.dp,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "home_hero_header") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        heroHeaderSection()
                    }
                }
                item(key = "home_status_banners") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        statusBannersSection()
                    }
                }
                item(key = "home_connect_and_server") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        connectAndServerSection()
                    }
                }
                item(key = "home_telemetry_and_quick") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        telemetryAndQuickGridSection()
                    }
                }
            }
        }
    }

    if (showServerPicker) {
        ServerPickerSheet(
            servers = uiState.enabledServers,
            selectedServerId = settings.selectedServerId,
            autoSelectBest = settings.autoSelectBestServer,
            sortOrder = settings.serverSortOrder,
            isPinging = uiState.isPinging,
            showCoatOfArms = settings.flagShowCoatOfArms,
            hapticEngine = hapticEngine,
            onSelectSortOrder = onSelectSortOrder,
            onSelectAuto = onSelectAutoServer,
            onSelectServer = onSelectServer,
            onRefreshPing = onRefreshPing,
            onDismiss = { showServerPicker = false },
        )
    }
}

@Composable
private fun HomeDirectRootHotspotBar(
    isVpnConnected: Boolean,
    onToggleDirectHotspot: () -> Unit,
    onOpenHotspotSettings: () -> Unit,
) {
    val hotspotState by VpnHotspotManager.state.collectAsStateWithLifecycle()
    val isActive = hotspotState.isSharingActive
    UnifiedCard(
        selected = isActive,
        containerColor = if (isActive) {
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
        } else {
            null
        },
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        onClick = onOpenHotspotSettings,
        modifier = Modifier.testTag("home_direct_root_hotspot_bar"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiTethering,
                contentDescription = null,
                tint = if (isActive) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isActive) {
                        tr("Раздача Wi-Fi с VPN активна", "Wi-Fi Hotspot + VPN active")
                    } else {
                        tr("Раздача с VPN (Root)", "Share Wi-Fi + VPN (Root)")
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        isActive && hotspotState.activeClientCount > 0 ->
                            tr("Подключено устройств: ${hotspotState.activeClientCount}", "Connected devices: ${hotspotState.activeClientCount}")
                        isActive ->
                            tr("Трафик точки доступа идёт через VPN", "Hotspot traffic is routed through VPN")
                        isVpnConnected ->
                            tr("Включить точку доступа с VPN", "Start Wi-Fi Hotspot with VPN")
                        else ->
                            tr("Подключите VPN для раздачи защищённого Wi-Fi", "Connect VPN to share protected Wi-Fi")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hotspotState.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.2.dp,
                )
            } else {
                Switch(
                    checked = isActive,
                    onCheckedChange = { onToggleDirectHotspot() },
                    modifier = Modifier.testTag("home_direct_root_hotspot_switch"),
                )
            }
        }
    }
}

@Composable
private fun CriticalFailoverSuggestionBanner(
    suggestion: com.example.domain.model.CriticalFailoverSuggestion,
    onSwitchServer: () -> Unit,
    onStay: () -> Unit,
) {
    UnifiedCard(
        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.86f),
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag("home_critical_failover_banner"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr(
                        "Сервер ${suggestion.failedServer.cleanName} не отвечает",
                        "Server ${suggestion.failedServer.cleanName} is unreachable",
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = tr(
                        "${suggestion.reason}. Выбранный сервер сохранён — переключиться на ${suggestion.suggestedServer.cleanName}?",
                        "${suggestion.reason}. Selected server is held — switch to ${suggestion.suggestedServer.cleanName}?",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UnifiedActionButton(
                label = tr(
                    "Переключить на ${suggestion.suggestedServer.cleanName}",
                    "Switch to ${suggestion.suggestedServer.cleanName}",
                ),
                style = UnifiedButtonStyle.TONAL,
                testTag = "critical_failover_accept_button",
                onClick = onSwitchServer,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onStay,
                modifier = Modifier.testTag("critical_failover_dismiss_button"),
            ) {
                Text(tr("Остаться", "Stay"))
            }
        }
    }
}
