package com.example.feature.onboarding

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.core.config.FptnConstants
import com.example.core.haptics.HapticEngine
import com.example.core.ui.localization.tr
import com.example.data.repository.FptnProjectMeta
import com.example.data.repository.SponsorsFetcher
import com.example.domain.model.SponsorItem
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Builds a Material 3 Expressive scalloped starburst ("cookie") / clover path centered in [width] x [height].
 * Built once inside [drawWithCache] or [GenericShape] so GPU rendering runs at locked 60/120fps.
 */
private fun buildExpressiveScallopPath(
    width: Float,
    height: Float,
    petals: Int,
    waveDepth: Float,
): Path {
    val cx = width * 0.5f
    val cy = height * 0.5f
    val baseR = min(width, height) * 0.5f * (1f - waveDepth)
    val amp = min(width, height) * 0.5f * waveDepth
    val steps = petals * 10
    return Path().apply {
        for (i in 0..steps) {
            val theta = (2.0 * PI * i / steps).toFloat()
            val r = baseR + amp * cos(petals * theta)
            val x = cx + r * cos(theta)
            val y = cy + r * sin(theta)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

private val ExpressiveCookie12Shape: Shape = GenericShape { size, _ ->
    addPath(buildExpressiveScallopPath(size.width, size.height, petals = 12, waveDepth = 0.085f))
}

private val ExpressiveClover4Shape: Shape = GenericShape { size, _ ->
    addPath(buildExpressiveScallopPath(size.width, size.height, petals = 4, waveDepth = 0.16f))
}

private val ExpressiveStar8Shape: Shape = GenericShape { size, _ ->
    addPath(buildExpressiveScallopPath(size.width, size.height, petals = 8, waveDepth = 0.12f))
}

/**
 * Full-screen Material 3 Expressive modal displaying the FPTN Tribute Showcase.
 * Uses virtualized [LazyColumn] + lightweight gradient edge scrims (zero offscreen DstIn passes)
 * for silky 60/120fps scrolling.
 */
@Composable
fun FptnTributeModal(
    projectMeta: FptnProjectMeta,
    hapticEngine: HapticEngine,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(Unit) {
        hapticEngine.onOnboardingFptnHeartbeat()
    }

    BackHandler {
        hapticEngine.performNavigationClick(view)
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(42f)
            .offset { IntOffset(0, dragOffsetY.value.roundToInt().coerceAtLeast(0)) }
            .background(cs.background)
            .testTag("fptn_tribute_modal"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.Center),
        ) {
            FptnTributeShowcase(
                projectMeta = projectMeta,
                hapticEngine = hapticEngine,
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = statusTop + 90.dp,
                    bottom = navBottom + 36.dp,
                ),
                modifier = Modifier.fillMaxSize(),
            )

            // Lightweight GPU-cheap top edge fade scrim behind floating header (no full-screen Offscreen buffer)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(statusTop + 86.dp)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to cs.background,
                                0.68f to cs.background.copy(alpha = 0.92f),
                                1.0f to Color.Transparent,
                            ),
                        ),
                    ),
            )

            // Floating swipe-to-dismiss header
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { dragOffsetY.snapTo(next) }
                            },
                            onDragEnd = {
                                if (dragOffsetY.value > dismissThresholdPx) {
                                    hapticEngine.performNavigationClick(view)
                                    onDismiss()
                                } else {
                                    scope.launch {
                                        dragOffsetY.animateTo(
                                            0f,
                                            spring(
                                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                                stiffness = Spring.StiffnessMedium,
                                            ),
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch { dragOffsetY.animateTo(0f) }
                            },
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(cs.onSurfaceVariant.copy(alpha = 0.32f)),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isDark) cs.surfaceContainerLowest else cs.surfaceContainerHigh,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(ExpressiveCookie12Shape)
                                    .background(cs.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                            Text(
                                text = tr("О проекте FPTN", "About FPTN"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("fptn_tribute_close_button"),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isDark) cs.surfaceContainerLowest else cs.surfaceContainerHigh,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f)),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = tr("Закрыть", "Close"),
                                    tint = cs.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Material 3 Expressive FPTN Tribute Showcase:
 * - Virtualized [LazyColumn] for zero-jank 60/120fps scrolling.
 * - Authentic Google / M3 Expressive geometric shapes (12-scallop cookie, 4-leaf clover,
 *   8-point soft star, organic capsules) animated cleanly on GPU via [graphicsLayer].
 * - Dark-toned high-contrast surface plates with crisp borders, live GitHub stats & avatars.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FptnTributeShowcase(
    projectMeta: FptnProjectMeta,
    hapticEngine: HapticEngine,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val context = LocalContext.current
    val view = LocalView.current

    val plateSurface = if (isDark) cs.surfaceContainerLowest else cs.surfaceContainerLow
    val plateBorder = cs.outlineVariant.copy(alpha = if (isDark) 0.44f else 0.34f)
    val innerPlateSurface = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHigh

    val sponsorList = remember(projectMeta) {
        val primary = projectMeta.officialSponsors.ifEmpty { projectMeta.sponsors }
        primary.ifEmpty { SponsorsFetcher.fallbackMeta.officialSponsors }
    }
    val contributorList = remember(projectMeta) {
        projectMeta.contributors.take(10)
    }

    val openUrl = remember(context, hapticEngine, view) {
        { url: String ->
            hapticEngine.performNavigationClick(view)
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
            Unit
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("fptn_tribute_showcase"),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Official FPTN Brand Hero with Material 3 Expressive animated interactive shapes
        item(key = "tribute_hero_brand") {
            FptnOfficialBrandCard(
                projectMeta = projectMeta,
                hapticEngine = hapticEngine,
                onOpenOrg = { openUrl(FptnConstants.OFFICIAL_GITHUB_ORG_URL) },
            )
        }

        // 2. Material 3 Expressive Gratitude Note (clean opaque badge, zero overlapping shapes)
        item(key = "tribute_gratitude_card") {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = plateSurface,
                border = BorderStroke(1.dp, plateBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        InteractiveExpressiveShape(
                            petals = 4,
                            waveDepth = 0.15f,
                            color = cs.primaryContainer,
                            size = 50.dp,
                            rotationDurationMs = 18_000,
                            reverseDirection = true,
                            hapticEngine = hapticEngine,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Спасибо авторам и волонтёрам FPTN", "Thank You to FPTN Authors & Volunteers"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                            Text(
                                text = tr("Основа этого клиента", "The foundation behind this client"),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.primary,
                            )
                        }
                    }

                    Text(
                        text = tr(
                            "Команда fptn-project создала с нуля открытый протокол обхода блокировок, быстрое C++ ядро и некоммерческую сеть серверов без рекламы и подписок. Этот Android-клиент бережно опирается на их разработку и полностью совместим с токенами FPTN.",
                            "The fptn-project team built an open anti-censorship protocol, a fast C++ tunnel core, and a volunteer server network with zero ads or subscriptions. This Android client builds respectfully on their work and stays fully compatible with FPTN tokens.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }

        // 3. Independent Open-Source Fork Card (crisp solid layout, zero overlapping translucent shapes)
        item(key = "tribute_fork_author_card") {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = if (isDark) cs.surfaceContainerLow else cs.secondaryContainer.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, cs.primary.copy(alpha = if (isDark) 0.34f else 0.24f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fptn_fork_author_card"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            InteractiveExpressiveShape(
                                petals = 8,
                                waveDepth = 0.12f,
                                color = cs.primary,
                                size = 48.dp,
                                rotationDurationMs = 16_000,
                                reverseDirection = false,
                                hapticEngine = hapticEngine,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Об этом клиенте · Авторский форк", "About This Client · Independent Fork"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                )
                                Text(
                                    text = tr(
                                        "Открытая некоммерческая сборка на базе ядра FPTN",
                                        "Open-source non-commercial build powered by FPTN core",
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.primary,
                                )
                            }
                        }

                        Text(
                            text = tr(
                                "Создан энтузиастом для ежедневного комфортного использования: интерфейс Material 3 Expressive, умная маршрутизация по серверам и регионам, автоподбор SNI, сетевые пресеты, стабильность подключения, Root-режим и раздача VPN, а также полная совместимость с оригинальными токенами и резервными копиями.",
                                "Crafted independently for effortless daily use: Material 3 Expressive UI, per-server and regional smart routing, SNI auto-scanner, network presets, connection stability, Root & VPN Hotspot support, and full compatibility with official FPTN tokens and backups.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp,
                            color = cs.onSurfaceVariant,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                tr("Material 3 Expressive", "Material 3 Expressive"),
                                tr("Умная маршрутизация", "Smart Routing"),
                                tr("Анти-DPI и SNI", "Anti-DPI & SNI"),
                                tr("Root и раздача VPN", "Root & Hotspot"),
                                tr("Совместимость с FPTN", "FPTN Compatible"),
                            ).forEach { badge ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = innerPlateSurface,
                                    border = BorderStroke(1.dp, plateBorder),
                                ) {
                                    Text(
                                        text = badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cs.onSurface,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
            }
        }

        // 4. Official Repositories & Resources Directory
        item(key = "tribute_resources_block") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = plateSurface,
                    border = BorderStroke(1.dp, plateBorder),
                ) {
                    Text(
                        text = tr("Официальные ресурсы проекта", "Official Project Resources"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }

                // Featured Core Repo Card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (isDark) cs.surfaceContainerLowest else cs.primaryContainer.copy(alpha = 0.56f),
                    border = BorderStroke(1.dp, cs.primary.copy(alpha = if (isDark) 0.36f else 0.22f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { openUrl("https://github.com/fptn-project/fptn") },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(ExpressiveCookie12Shape)
                                .background(cs.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = cs.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "fptn-project/fptn",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) cs.onSurface else cs.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = tr(
                                    "Исходный код протокола, сервера и клиентов для ПК",
                                    "Core protocol, server engine, and desktop clients",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDark) cs.onSurfaceVariant else cs.onPrimaryContainer.copy(alpha = 0.86f),
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = if (isDark) cs.primary else cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // 2-Column Split: Official Android Repo & Official Site
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FptnResourceTile(
                        icon = Icons.Rounded.Android,
                        title = "FptnClient-Android",
                        subtitle = tr("Оригинальный клиент", "Official Android repo"),
                        containerColor = if (isDark) cs.surfaceContainerLowest else cs.secondaryContainer.copy(alpha = 0.70f),
                        contentColor = if (isDark) cs.onSurface else cs.onSecondaryContainer,
                        accentColor = cs.secondary,
                        borderColor = plateBorder,
                        badgeShape = ExpressiveClover4Shape,
                        onClick = { openUrl(FptnConstants.OFFICIAL_ANDROID_GITHUB_URL) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    FptnResourceTile(
                        icon = Icons.Rounded.Language,
                        title = "fptn.org",
                        subtitle = tr("Официальный сайт", "Official website"),
                        containerColor = if (isDark) cs.surfaceContainerLowest else cs.tertiaryContainer.copy(alpha = 0.70f),
                        contentColor = if (isDark) cs.onSurface else cs.onTertiaryContainer,
                        accentColor = cs.tertiary,
                        borderColor = plateBorder,
                        badgeShape = ExpressiveStar8Shape,
                        onClick = { openUrl(FptnConstants.OFFICIAL_SITE_URL) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }

        // 5. Real GitHub Contributors (with live GitHub avatars)
        if (contributorList.isNotEmpty()) {
            item(key = "tribute_contributors_card") {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = plateSurface,
                    border = BorderStroke(1.dp, plateBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("Разработчики на GitHub", "GitHub Contributors"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface,
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = innerPlateSurface,
                                border = BorderStroke(1.dp, plateBorder),
                            ) {
                                Text(
                                    text = "${contributorList.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = cs.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            contributorList.forEach { dev ->
                                ContributorAvatarChip(
                                    contributor = dev,
                                    surfaceColor = innerPlateSurface,
                                    borderColor = plateBorder,
                                    onClick = { dev.url?.let(openUrl) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Official Sponsors & Volunteers
        if (sponsorList.isNotEmpty()) {
            item(key = "tribute_sponsors_card") {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = plateSurface,
                    border = BorderStroke(1.dp, plateBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = tr("Спонсоры и сообщество", "Sponsors & Community"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sponsorList.take(10).forEach { sponsor ->
                                val href = sponsor.url?.takeIf { it.isNotBlank() }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = innerPlateSurface,
                                    border = BorderStroke(1.dp, plateBorder),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = href != null) { href?.let(openUrl) },
                                ) {
                                    Text(
                                        text = sponsor.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Direct Official Actions
        item(key = "tribute_direct_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { openUrl(FptnConstants.OFFICIAL_SITE_URL) },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("fptn_open_official_site_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Открыть fptn.org", "Visit fptn.org"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FptnLinkPillButton(
                        icon = Icons.Rounded.Code,
                        label = "GitHub",
                        onClick = { openUrl(FptnConstants.OFFICIAL_GITHUB_ORG_URL) },
                        modifier = Modifier.weight(1f),
                    )
                    FptnLinkPillButton(
                        icon = Icons.Rounded.SmartToy,
                        label = tr("Бот", "Bot"),
                        onClick = { openUrl(FptnConstants.OFFICIAL_TELEGRAM_BOT_URL) },
                        modifier = Modifier.weight(1f),
                    )
                    FptnLinkPillButton(
                        icon = Icons.Rounded.Forum,
                        label = "Telegram",
                        onClick = { openUrl(FptnConstants.OFFICIAL_TELEGRAM_CHANNEL_URL) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * GPU-cached Material 3 Expressive scalloped geometric shape accent.
 */
@Composable
private fun ExpressiveShapeAccent(
    petals: Int,
    waveDepth: Float,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val path = buildExpressiveScallopPath(
                    width = this.size.width,
                    height = this.size.height,
                    petals = petals,
                    waveDepth = waveDepth,
                )
                onDrawBehind {
                    drawPath(path = path, color = color)
                }
            },
    )
}

/**
 * Reusable Material 3 Expressive interactive geometric shape (cookie / clover / starburst):
 * - Smooth lifecycle-gated GPU rotation (0% background CPU/battery).
 * - Tapping triggers an elastic jelly squish-and-rebound spring, +90° spin impulse, and haptic tick.
 */
@Composable
fun InteractiveExpressiveShape(
    petals: Int,
    waveDepth: Float,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    rotationDurationMs: Int = 14_000,
    reverseDirection: Boolean = false,
    hapticEngine: HapticEngine? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val reducedMotion = com.example.core.ui.theme.LocalReducedMotion.current
    val pausedSpin = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val spinState: androidx.compose.runtime.State<Float> = if (isResumed && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "expressiveShapeSpin_$petals")
        transition.animateFloat(
            initialValue = if (reverseDirection) 360f else 0f,
            targetValue = if (reverseDirection) 0f else 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = rotationDurationMs.coerceAtLeast(4_000), easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shapeAngle_$petals",
        )
    } else {
        pausedSpin
    }

    val tapScale = remember { Animatable(1f) }
    val kickAngle = remember { Animatable(0f) }

    Box(
        modifier = modifier
            .size(size)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
            ) {
                hapticEngine?.performSegmentTick(view)
                scope.launch {
                    launch {
                        tapScale.snapTo(0.90f)
                        tapScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
                        )
                    }
                    launch {
                        val delta = if (reverseDirection) -90f else 90f
                        kickAngle.animateTo(
                            targetValue = kickAngle.value + delta,
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = spinState.value + kickAngle.value
                    val s = tapScale.value
                    scaleX = s
                    scaleY = s
                }
                .drawWithCache {
                    val path = buildExpressiveScallopPath(
                        width = this.size.width,
                        height = this.size.height,
                        petals = petals,
                        waveDepth = waveDepth,
                    )
                    onDrawBehind {
                        drawPath(path = path, color = color)
                    }
                },
        )
        if (content != null) {
            Box(
                modifier = Modifier.graphicsLayer {
                    val s = 1f + (tapScale.value - 1f) * 0.5f
                    scaleX = s
                    scaleY = s
                },
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}

/**
 * Material 3 Expressive Official FPTN Brand Hero Card:
 * - Animated, interactive GPU-layer Google / M3 Expressive abstract geometric shapes (12-scallop cookie,
 *   4-leaf clover, and playful tilted capsule) with lifecycle gating.
 * - Real official GitHub organization logo (`github.com/fptn-project.png`) and live telemetry.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FptnOfficialBrandCard(
    projectMeta: FptnProjectMeta,
    hapticEngine: HapticEngine,
    onOpenOrg: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f

    var orgLogo by remember(projectMeta.orgAvatarUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(projectMeta.orgAvatarUrl) {
        orgLogo = SponsorsFetcher.loadGithubImage(projectMeta.orgAvatarUrl)
            ?: SponsorsFetcher.loadGithubImage("https://github.com/fptn-project.png?size=256")
    }

    val headerBandBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(
                cs.surfaceContainerHigh,
                cs.surfaceContainerLow,
            )
        } else {
            listOf(
                cs.primaryContainer.copy(alpha = 0.55f),
                cs.surfaceContainerLow,
            )
        },
    )

    Surface(
        shape = RoundedCornerShape(30.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = if (isDark) 0.45f else 0.36f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .clickable(onClick = onOpenOrg),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Crisp editorial hero header band — zero overlapping translucent shapes!
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBandBrush)
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Sharp solid-framed official FPTN emblem (zero translucent overlapping halo)
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = if (isDark) Color(0xFF0E1B2A) else Color(0xFFEAF3FF),
                        border = BorderStroke(2.dp, cs.primary.copy(alpha = 0.55f)),
                        shadowElevation = 4.dp,
                        modifier = Modifier.size(72.dp),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val loaded = orgLogo
                            if (loaded != null) {
                                Image(
                                    bitmap = loaded,
                                    contentDescription = "FPTN Official Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(22.dp)),
                                )
                            } else {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                    contentDescription = "FPTN Logo",
                                    modifier = Modifier.size(60.dp),
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = cs.primaryContainer,
                        ) {
                            Text(
                                text = "github.com/fptn-project",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "FPTN",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = cs.onSurface,
                        )
                        Text(
                            text = "Free Protection Tunnel Network",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }

                // Clean opaque principle pills
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        tr("Открытый код", "Open Source"),
                        tr("Без рекламы", "Zero Ads"),
                        tr("Некоммерческий проект", "Non-Profit"),
                    ).forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isDark) cs.surfaceContainerLowest else cs.surface,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.40f)),
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = cs.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))

            // Live Open-Source Metrics Row in clean uniform plates
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FptnMetricPill(
                    icon = Icons.Rounded.Star,
                    value = projectMeta.githubStars?.toString() ?: "Open",
                    label = tr("Звёзд", "Stars"),
                    modifier = Modifier.weight(1f),
                )
                FptnMetricPill(
                    icon = Icons.Rounded.Code,
                    value = projectMeta.latestRelease ?: (projectMeta.forksCount?.toString() ?: "C++"),
                    label = if (projectMeta.latestRelease != null) tr("Релиз", "Release") else tr("Ядро", "Core"),
                    modifier = Modifier.weight(1f),
                )
                FptnMetricPill(
                    icon = Icons.Rounded.Gavel,
                    value = projectMeta.licenseName,
                    label = tr("Лицензия", "License"),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FptnMetricPill(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isDark) cs.surfaceContainerLow else cs.surfaceContainerHighest.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = if (isDark) 0.38f else 0.25f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FptnResourceTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    accentColor: Color,
    borderColor: Color,
    badgeShape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(badgeShape)
                    .background(accentColor.copy(alpha = 0.20f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ContributorAvatarChip(
    contributor: SponsorItem,
    surfaceColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var avatar by remember(contributor.avatarUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(contributor.avatarUrl) {
        val url = contributor.avatarUrl
        if (!url.isNullOrBlank()) {
            val sizedUrl = if (url.contains('?')) "$url&s=64" else "$url?s=64"
            avatar = SponsorsFetcher.loadGithubImage(sizedUrl)
        }
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = !contributor.url.isNullOrBlank(), onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 5.dp, end = 11.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(cs.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = avatar
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = contributor.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(
                text = contributor.name,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FptnLinkPillButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
