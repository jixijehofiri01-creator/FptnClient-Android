package com.example.feature.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.clipboard.ClipboardHelper
import com.example.core.config.FptnConstants
import com.example.core.ui.components.SafeBottomSheetDialog
import com.example.feature.hotspot.openSystemTetheringSettings
import com.example.vpn.hotspot.VpnHotspotManager
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.domain.model.BypassMethod
import com.example.domain.model.BypassRegion
import com.example.domain.model.DnsMode
import com.example.domain.model.FptnServer
import com.example.domain.model.HomeQuickTileId
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.SavedDnsEntry
import com.example.domain.model.SlidingTunnelMode
import com.example.domain.model.VpnErrorInfo
import com.example.domain.model.VpnSettings
import com.example.domain.model.WeatherEffectMode
import com.example.core.ui.flags.ServerFlagIcon
import com.example.core.ui.localization.localizedDescription
import com.example.core.ui.localization.localizedName
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.localizedSubtitle
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.theme.LocalReducedMotion
import com.example.core.ui.theme.M3ExpressiveSprings
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import com.example.core.ui.theme.rememberExpressiveShape
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.vpn.root.RootShellManager

@Composable
fun ActiveServerSelectorCard(
    server: FptnServer?,
    autoSelect: Boolean,
    isPinging: Boolean,
    isVpnActive: Boolean = false,
    isPickerOpen: Boolean = false,
    showCoatOfArms: Boolean = true,
    onOpenPicker: () -> Unit,
    onRefreshPing: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (isPickerOpen) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else M3ExpressiveSprings.fastSpatial(),
        label = "serverPickerChevronRotation",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Distinct clickable server selector card with M3 Expressive jelly press bounce + clipped Material ripple
        val selectorInteraction = rememberExpressiveInteractionSource()
        val selectorShape = rememberExpressiveShape(
            interactionSource = selectorInteraction,
            selected = isPickerOpen,
            restingRadius = 28.dp,
            selectedRadius = 22.dp,
            pressedRadius = 18.dp,
        )
        val cs = MaterialTheme.colorScheme
        val oledBorder = if (cs.background.red + cs.background.green + cs.background.blue < 0.01f) {
            BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f))
        } else {
            null
        }
        Card(
            modifier = Modifier
                .weight(1f)
                .expressiveBounce(selectorInteraction, pressedScale = 0.97f)
                .testTag("home_server_selector_card")
                .glassSurfaceEffect(cornerRadius = 28.dp, tier = GlassTier.HERO, variantSeed = 0)
                .clip(selectorShape)
                .clickable(
                    interactionSource = selectorInteraction,
                    indication = LocalIndication.current,
                    onClick = onOpenPicker,
                ),
            shape = selectorShape,
            border = glassBorderStroke(tier = GlassTier.HERO) ?: oledBorder,
            colors = CardDefaults.cardColors(
                containerColor = glassContainerColor(cs.surfaceContainerLow, tier = GlassTier.HERO),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ServerFlagIcon(
                    countryCode = server?.countryCode,
                    isCensoredZone = server?.isCensoredZone == true,
                    size = 38.dp,
                    showCoatOfArms = showCoatOfArms,
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isVpnActive -> stringResource(R.string.home_server_tap_to_switch)
                            autoSelect -> stringResource(R.string.home_server_auto)
                            else -> stringResource(R.string.home_server_selector_label)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isVpnActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    AnimatedContent(
                        targetState = Pair(
                            server?.cleanDisplayTitle ?: stringResource(R.string.home_select_server_placeholder),
                            server?.endpoint,
                        ),
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(140)).togetherWith(fadeOut(tween(110)))
                            } else {
                                (slideInVertically(tween(220)) { it / 4 } + fadeIn(tween(200)))
                                    .togetherWith(slideOutVertically(tween(150)) { -it / 5 } + fadeOut(tween(130)))
                            }
                        },
                        label = "activeServerLabelAnim",
                    ) { (displayTitle, endpoint) ->
                        Column {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (endpoint != null) {
                                Text(
                                    text = endpoint,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                PingBadge(pingMs = server?.pingMs)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.home_select_server_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
        }

        // Clearly separated standalone squircle Ping Refresh button (zero mis-taps with server selector!)
        val pingInteraction = rememberExpressiveInteractionSource()
        FilledTonalIconButton(
            onClick = onRefreshPing,
            enabled = !isPinging,
            interactionSource = pingInteraction,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .size(56.dp)
                .expressiveBounce(pingInteraction, pressedScale = 0.94f)
                .testTag("home_refresh_ping_button"),
        ) {
            if (isPinging) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.2.dp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.home_ping_refresh),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionErrorDiagnosticCard(
    errorInfo: VpnErrorInfo,
    onAutoHeal: () -> Unit = {},
    onOpenLogs: () -> Unit,
    onDismiss: () -> Unit,
) {
    var expanded by remember(errorInfo) { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_error_diagnostic_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.34f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = errorInfo.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!expanded && errorInfo.hint.isNotBlank()) {
                        Text(
                            text = errorInfo.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("home_error_dismiss_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.home_error_dismiss),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (errorInfo.details.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                        ) {
                            Text(
                                text = errorInfo.details,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    if (errorInfo.hint.isNotBlank()) {
                        Text(
                            text = errorInfo.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("home_error_toggle_details_button"),
                ) {
                    Text(
                        text = if (expanded) tr("Свернуть", "Less") else tr("Подробнее", "Details"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onOpenLogs,
                    modifier = Modifier.testTag("home_error_logs_button"),
                ) {
                    Text(stringResource(R.string.home_error_logs))
                }
                FilledTonalButton(
                    onClick = onAutoHeal,
                    modifier = Modifier.testTag("home_error_auto_heal_button"),
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.home_error_auto_heal))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissingPermissionsBanner(
    missingNotifications: Boolean,
    missingBatteryUnrestricted: Boolean,
    missingVpnConsent: Boolean = false,
    onGrantNotifications: () -> Unit,
    onGrantBattery: () -> Unit,
    onGrantVpn: () -> Unit,
    onOpenPermissions: () -> Unit,
    onDismiss: () -> Unit,
) {
    val reasonNotif = stringResource(R.string.home_perm_reason_notifications)
    val reasonBattery = stringResource(R.string.home_perm_reason_battery)
    val reasonVpn = stringResource(R.string.home_perm_reason_vpn)
    val reason = buildList {
        if (missingNotifications) add(reasonNotif)
        if (missingBatteryUnrestricted) add(reasonBattery)
        if (missingVpnConsent) add(reasonVpn)
    }.joinToString(", ")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_permissions_banner"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_perm_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_cd),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.home_perm_banner_desc, reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (missingNotifications) {
                    AssistChip(
                        onClick = onGrantNotifications,
                        label = { Text(stringResource(R.string.home_perm_notifications)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("home_perm_fix_notifications"),
                    )
                }
                if (missingBatteryUnrestricted) {
                    AssistChip(
                        onClick = onGrantBattery,
                        label = { Text(stringResource(R.string.home_perm_battery)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("home_perm_fix_battery"),
                    )
                }
                if (missingVpnConsent) {
                    AssistChip(
                        onClick = onGrantVpn,
                        label = { Text(stringResource(R.string.home_perm_vpn)) },
                        leadingIcon = {
                            Icon(Icons.Rounded.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("home_perm_fix_vpn"),
                    )
                }
                AssistChip(
                    onClick = onOpenPermissions,
                    label = { Text(stringResource(R.string.home_perm_all)) },
                    modifier = Modifier.testTag("home_permissions_open_button"),
                )
            }
        }
    }
}

@Composable
fun RootRevokedWarningBanner(
    onRecheckRoot: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_root_revoked_banner"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr("Root-доступ отключён", "Root access revoked"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = tr(
                    "Проверка su показала отзыв прав в Magisk/KernelSU. Root-режим и расширенные функции автоматически отключены.",
                    "Live su verification detected revoked root permissions in Magisk/KernelSU. Root mode has been turned off automatically.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.90f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(tr("Понятно", "Got it"), color = MaterialTheme.colorScheme.onErrorContainer)
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilledTonalButton(onClick = onRecheckRoot) {
                    Text(tr("Проверить Root", "Check Root"))
                }
            }
        }
    }
}

@Composable
fun EmptyTokenStateCard(
    onAddToken: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_empty_token_card")
            .glassSurfaceEffect(cornerRadius = 28.dp, tier = GlassTier.HERO, variantSeed = 2),
        shape = MaterialTheme.shapes.large,
        border = glassBorderStroke(tier = GlassTier.HERO),
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(MaterialTheme.colorScheme.surfaceContainerLow, tier = GlassTier.HERO),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.VpnKey,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.home_no_tokens_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_no_tokens_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            val context = LocalContext.current
            Spacer(modifier = Modifier.height(16.dp))
            FilledTonalButton(
                onClick = {
                    val opened = runCatching {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(FptnConstants.OFFICIAL_TELEGRAM_BOT_URL),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }.isSuccess
                    if (!opened) {
                        ClipboardHelper.copyText(
                            context,
                            "FPTN Bot",
                            FptnConstants.OFFICIAL_TELEGRAM_BOT_URL,
                        )
                        Toast.makeText(
                            context,
                            context.getString(
                                R.string.tokens_bot_copied_toast,
                                FptnConstants.OFFICIAL_TELEGRAM_BOT_URL,
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("home_open_official_bot_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.home_get_token_bot_action))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onAddToken,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("home_add_token_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.home_add_token_action))
            }
        }
    }
}
