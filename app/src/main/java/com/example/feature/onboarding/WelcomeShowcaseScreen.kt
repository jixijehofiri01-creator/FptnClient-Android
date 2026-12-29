package com.example.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SafeBottomSheetDialog
import com.example.core.ui.components.controlSafeVerticalFadeMask
import com.example.core.ui.effects.MaterialAuroraBackdrop
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.tr
import com.example.data.repository.FptnProjectMeta
import com.example.data.repository.SponsorsFetcher
import com.example.domain.model.AppLanguage
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure Material Design 3 first-launch Welcome Showcase (4 swipeable slides via HorizontalPager)
 * on an opaque [MaterialAuroraBackdrop] with soft top/bottom feathered fade edges:
 * - Slide 0: Language switcher, FPTN shield emblem, "FPTN VPN" title, and clear human list of features.
 * - Slide 1: "Всё уже настроено" - 6 equal-height borderless tiles with everyday explanations.
 * - Slide 2: Borderless "Спасибо проекту FPTN" tribute.
 * - Slide 3: Interactive Live Walkthrough section picker.
 */
@Composable
fun WelcomeShowcaseScreen(
    hapticEngine: HapticEngine,
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    projectMeta: FptnProjectMeta = SponsorsFetcher.fallbackMeta,
    originalFptnSettingsOnly: Boolean = false,
    onToggleOriginalFptnSettingsOnly: (Boolean) -> Unit = {},
    onLaunchInteractiveTopics: (List<String>) -> Unit = {},
    onFinish: () -> Unit,
    onOpenHelpGuide: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val totalSlides = 4
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { totalSlides })
    val currentSlide = pagerState.currentPage

    var pickedTopicIds by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(currentSlide) {
        if (currentSlide == 2) {
            hapticEngine.onOnboardingFptnHeartbeat()
        }
    }

    BackHandler {
        if (currentSlide > 0) {
            hapticEngine.onOnboardingSlideTransition(forward = false)
            scope.launch { pagerState.animateScrollToPage(currentSlide - 1) }
        } else {
            hapticEngine.performNavigationClick(view)
            onFinish()
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val slideContentPadding = PaddingValues(
        start = 20.dp,
        end = 20.dp,
        top = statusTop + 80.dp,
        bottom = navBottom + 106.dp,
    )

    MaterialAuroraBackdrop(
        glowIntensity = 0.40f,
        glowHeight = 240.dp,
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f)
            .testTag("welcome_showcase_root"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.Center),
        ) {
            // Hardware-accelerated DstIn alpha dissolve: scrolled content vanishes smoothly to 0%
            // BEFORE reaching top (dots/Skip) or bottom (Back/Continue) controls - zero overlap
            // underneath buttons and zero opaque/tinted bar seam over the aurora backdrop.
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .controlSafeVerticalFadeMask(
                        topClearZone = statusTop + 56.dp,
                        topFadeSpan = 24.dp,
                        bottomClearZone = navBottom + 78.dp,
                        bottomFadeSpan = 26.dp,
                    ),
                beyondViewportPageCount = 1,
            ) { page ->
                when (page) {
                    0 -> WelcomeOverviewSlide(
                        currentLanguage = currentLanguage,
                        onSelectLanguage = { lang ->
                            hapticEngine.performSegmentTick(view)
                            onSelectLanguage(lang)
                        },
                        contentPadding = slideContentPadding,
                    )
                    1 -> PreconfiguredSlide(
                        originalFptnSettingsOnly = originalFptnSettingsOnly,
                        onToggleOriginalFptnSettingsOnly = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onToggleOriginalFptnSettingsOnly(enabled)
                        },
                        contentPadding = slideContentPadding,
                    )
                    2 -> FptnTributeShowcase(
                        projectMeta = projectMeta,
                        hapticEngine = hapticEngine,
                        contentPadding = slideContentPadding,
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> LiveTutorialPickerSlide(
                        pickedTopicIds = pickedTopicIds,
                        onToggleTopic = { id ->
                            hapticEngine.performSegmentTick(view)
                            pickedTopicIds = if (id in pickedTopicIds) {
                                pickedTopicIds - id
                            } else {
                                pickedTopicIds + id
                            }
                        },
                        onSelectOriginalFptnOnly = {
                            hapticEngine.performSegmentTick(view)
                            val origSet = TutorialCatalog.originalFptnTopicIds.toSet()
                            pickedTopicIds = if (pickedTopicIds == origSet) emptySet() else origSet
                        },
                        onSelectAllToggle = {
                            hapticEngine.performSegmentTick(view)
                            pickedTopicIds = if (pickedTopicIds.size == TutorialCatalog.topics.size) {
                                emptySet()
                            } else {
                                TutorialCatalog.topics.map { it.id }.toSet()
                            }
                        },
                        contentPadding = slideContentPadding,
                    )
                }
            }

            // Floating top bar: interactive slide dots + Skip button
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(totalSlides) { idx ->
                        val active = idx == currentSlide
                        val pillWidth by animateDpAsState(
                            targetValue = if (active) 26.dp else 8.dp,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            label = "slideIndicatorWidth",
                        )
                        val pillColor by animateColorAsState(
                            targetValue = when {
                                active -> cs.primary
                                idx < currentSlide -> cs.primary.copy(alpha = 0.42f)
                                else -> cs.onSurfaceVariant.copy(alpha = 0.22f)
                            },
                            animationSpec = tween(220),
                            label = "slideIndicatorColor",
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(pillWidth)
                                .clip(CircleShape)
                                .background(pillColor)
                                .clickable {
                                    if (idx != currentSlide) {
                                        hapticEngine.onOnboardingSlideTransition(forward = idx > currentSlide)
                                        scope.launch { pagerState.animateScrollToPage(idx) }
                                    }
                                },
                        )
                    }
                }

                TextButton(
                    onClick = {
                        hapticEngine.performNavigationClick(view)
                        onFinish()
                    },
                    modifier = Modifier.testTag("welcome_skip_button"),
                ) {
                    Text(
                        text = tr("Пропустить", "Skip"),
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            // Floating bottom navigation bar
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentSlide > 0) {
                    FilledTonalButton(
                        onClick = {
                            hapticEngine.onOnboardingSlideTransition(forward = false)
                            scope.launch { pagerState.animateScrollToPage(currentSlide - 1) }
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(0.36f)
                            .heightIn(min = 50.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("Назад", "Back"))
                    }
                }

                val isLast = currentSlide == totalSlides - 1
                Button(
                    onClick = {
                        if (!isLast) {
                            hapticEngine.onOnboardingSlideTransition(forward = true)
                            scope.launch { pagerState.animateScrollToPage(currentSlide + 1) }
                        } else if (pickedTopicIds.isNotEmpty()) {
                            hapticEngine.onOnboardingSlideTransition(forward = true)
                            val ordered = TutorialCatalog.topics
                                .filter { it.id in pickedTopicIds }
                                .map { it.id }
                            onLaunchInteractiveTopics(ordered)
                        } else {
                            hapticEngine.onOnboardingComplete()
                            onFinish()
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(if (currentSlide > 0) 0.64f else 1f)
                        .heightIn(min = 50.dp)
                        .testTag(if (isLast) "welcome_finish_button" else "welcome_next_button"),
                ) {
                    Text(
                        text = when {
                            !isLast -> tr("Далее", "Continue")
                            pickedTopicIds.isNotEmpty() -> tr(
                                "Показать на экране (${pickedTopicIds.size})",
                                "Start Live Guide (${pickedTopicIds.size})",
                            )
                            else -> tr("Начать работу", "Get Started")
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = if (isLast && pickedTopicIds.isEmpty()) {
                            Icons.Rounded.Check
                        } else {
                            Icons.AutoMirrored.Rounded.ArrowForward
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  Slide 0: Language Switcher + Classic FPTN Shield + Clean Feature Summary  */
/* -------------------------------------------------------------------------- */

private data class UpgradeHighlight(
    val icon: ImageVector,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String,
    val detailEn: String,
)

private val clientHighlights: List<UpgradeHighlight> = listOf(
    UpgradeHighlight(
        icon = Icons.Rounded.HealthAndSafety,
        titleRu = "Стабильность подключения",
        titleEn = "Connection Stability",
        detailRu = "Сам замечает зависания и мягко переподключает туннель",
        detailEn = "Detects stalled connections and automatically restores the tunnel",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.Tune,
        titleRu = "Сетевые профили",
        titleEn = "Network Profiles",
        detailRu = "Автоматически подстраивается под Wi-Fi, мобильную сеть и слабый сигнал",
        detailEn = "Automatically adapts to Wi-Fi, cellular data, and weak links",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.AdminPanelSettings,
        titleRu = "Режим Root",
        titleEn = "Root Mode",
        detailRu = "Скрытая работа VPN на уровне системы для рутированных устройств",
        detailEn = "System-level hidden tunnel mode for rooted devices",
    ),
    UpgradeHighlight(
        icon = Icons.AutoMirrored.Rounded.AltRoute,
        titleRu = "Умная маршрутизация",
        titleEn = "Smart Routing",
        detailRu = "Локальные сайты и банки работают напрямую, а нужные сервисы через VPN",
        detailEn = "Local sites and banking apps stay direct while chosen services use VPN",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.Hub,
        titleRu = "Несколько серверов сразу",
        titleEn = "Multi-Server Routing",
        detailRu = "Разные сайты и приложения можно направить через разные страны",
        detailEn = "Route specific domains or apps through separate countries at once",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.Dns,
        titleRu = "Свой DNS и антиреклама",
        titleEn = "Custom DNS & Ad Blocking",
        detailRu = "Каталог проверенных DNS-серверов, выбор самого быстрого и защита от рекламы",
        detailEn = "Built-in catalog of fast DNS resolvers with one-tap ad blocking",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.Radar,
        titleRu = "Автоподбор маскировки",
        titleEn = "Automatic Masking Finder",
        detailRu = "Сам находит рабочие домены для вашего оператора и меняет их при сбое",
        detailEn = "Automatically finds working masking domains on your network",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.WifiTethering,
        titleRu = "Раздача VPN",
        titleEn = "VPN Hotspot",
        detailRu = "Удобная раздача защищённого интернета на ноутбук, планшет или ТВ",
        detailEn = "Share your protected connection to laptops, tablets, and TVs",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.Backup,
        titleRu = "Мульти-токены и бэкапы",
        titleEn = "Multi-Tokens & Backups",
        detailRu = "Храните несколько профилей доступа и переносите все настройки одним файлом",
        detailEn = "Keep multiple access profiles and export or restore everything in one file",
    ),
    UpgradeHighlight(
        icon = Icons.Rounded.Palette,
        titleRu = "Оформление и быстрые плитки",
        titleEn = "Design & Quick Controls",
        detailRu = "Настраиваемый главный экран, Material You, живые флаги, погода и стиль «Стекло»",
        detailEn = "Customizable home tiles, Material You, live flags, weather, and Glass style",
    ),
)

@Composable
private fun WelcomeOverviewSlide(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
) {
    val cs = MaterialTheme.colorScheme
    val isRu = LocalIsRussian.current
    val effectiveIsRu = when (currentLanguage) {
        AppLanguage.RU -> true
        AppLanguage.EN -> false
        AppLanguage.SYSTEM -> isRu
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Clean borderless language switcher
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = cs.surfaceContainerHigh.copy(alpha = 0.85f),
            modifier = Modifier.padding(bottom = 14.dp),
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LanguagePillOption(
                    label = "Русский",
                    selected = effectiveIsRu,
                    onClick = { onSelectLanguage(AppLanguage.RU) },
                    testTag = "welcome_lang_ru",
                )
                LanguagePillOption(
                    label = "English",
                    selected = !effectiveIsRu,
                    onClick = { onSelectLanguage(AppLanguage.EN) },
                    testTag = "welcome_lang_en",
                )
            }
        }

        // Classic FPTN Shield floating over soft orbiting glow
        FptnAuroraShieldEmblem(sizeDp = 118.dp)

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "FPTN VPN",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = cs.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = tr(
                "Открытый некоммерческий клиент на базе FPTN",
                "Open-source non-profit client built on FPTN",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr("Что нового в этом клиенте", "What this client adds"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.primary,
            )
            Text(
                text = tr("Свайпните влево →", "Swipe left →"),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Borderless, ultra-clean tonal list container
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainerLow.copy(alpha = 0.88f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            ) {
                clientHighlights.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (index % 2 == 0) {
                                        cs.primaryContainer.copy(alpha = 0.72f)
                                    } else {
                                        cs.secondaryContainer.copy(alpha = 0.72f)
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = if (index % 2 == 0) cs.onPrimaryContainer else cs.onSecondaryContainer,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(item.titleRu, item.titleEn),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(item.detailRu, item.detailEn),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun LanguagePillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val cs = MaterialTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (selected) cs.primaryContainer else Color.Transparent,
        animationSpec = tween(200),
        label = "langBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
        animationSpec = tween(200),
        label = "langText",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
            )
        }
    }
}

@Composable
private fun FptnAuroraShieldEmblem(
    sizeDp: androidx.compose.ui.unit.Dp,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val reducedMotion = com.example.core.ui.theme.LocalReducedMotion.current

    val orbitPhaseState: androidx.compose.runtime.State<Float>?
    val breatheState: androidx.compose.runtime.State<Float>?
    if (!reducedMotion) {
        val transition = rememberInfiniteTransition(label = "shieldAuroraOrbit")
        orbitPhaseState = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shieldOrbitPhase",
        )
        breatheState = transition.animateFloat(
            initialValue = 0.95f,
            targetValue = 1.05f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "shieldBreathe",
        )
    } else {
        orbitPhaseState = null
        breatheState = null
    }

    // Authentic Google Material 3 4-color brand palette
    val googleBlue = remember { Color(0xFF4285F4) }
    val googleRed = remember { Color(0xFFEA4335) }
    val googleYellow = remember { Color(0xFFFBBC05) }
    val googleGreen = remember { Color(0xFF34A853) }

    // Generous outer canvas so every radial halo fades to exact 0.0 alpha well inside bounds (zero square clipping!)
    val haloBoxSize = sizeDp * 1.62f

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(haloBoxSize),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val orbitPhase = orbitPhaseState?.value ?: 0f
            val breathe = breatheState?.value ?: 1f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val maxR = size.minDimension * 0.5f
            val orbitR = maxR * 0.24f
            // Strictly guarantee orbitR + blobR < maxR * 0.96 so no edge ever clips
            val blobR = (maxR * 0.66f * breathe).coerceAtMost(maxR - orbitR - 2f)
            val alpha = if (isDark) 0.44f else 0.30f

            val halfPi = (PI * 0.5).toFloat()
            val blobs = arrayOf(
                Triple(googleBlue, orbitPhase, 1.00f),
                Triple(googleGreen, orbitPhase + halfPi, 0.92f),
                Triple(googleYellow, orbitPhase + halfPi * 2f, 0.84f),
                Triple(googleRed, orbitPhase + halfPi * 3f, 0.86f),
            )

            for ((color, angle, weight) in blobs) {
                val center = Offset(
                    x = cx + cos(angle) * orbitR,
                    y = cy + sin(angle) * orbitR,
                )
                val r = blobR * weight
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to color.copy(alpha = alpha * weight),
                            0.46f to color.copy(alpha = alpha * weight * 0.36f),
                            1.00f to Color.Transparent,
                        ),
                        center = center,
                        radius = r,
                    ),
                    radius = r,
                    center = center,
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(sizeDp * 0.64f)
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            cs.surfaceContainerHighest.copy(alpha = if (isDark) 0.82f else 0.92f),
                            cs.surfaceContainerHigh.copy(alpha = if (isDark) 0.64f else 0.80f),
                        ),
                    ),
                ),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_qs_fptn),
                contentDescription = "FPTN",
                tint = googleBlue,
                modifier = Modifier.size(sizeDp * 0.38f),
            )
        }
    }
}

/* -------------------------------------------------------------------------- */
/*  Slide 1: "Всё уже настроено" - 6 Uniform Borderless Everyday Tiles        */
/* -------------------------------------------------------------------------- */

private data class ReadyTileItem(
    val icon: ImageVector,
    val titleRu: String,
    val titleEn: String,
    val bodyRu: String,
    val bodyEn: String,
)

private val readyOutOfTheBoxTiles: List<ReadyTileItem> = listOf(
    ReadyTileItem(
        icon = Icons.Rounded.Bolt,
        titleRu = "Автовыбор сервера",
        titleEn = "Auto Server",
        bodyRu = "Сам находит самый быстрый и живой сервер при каждом запуске.",
        bodyEn = "Picks the fastest working server automatically on every launch.",
    ),
    ReadyTileItem(
        icon = Icons.Rounded.HealthAndSafety,
        titleRu = "Стабильность подключения",
        titleEn = "Connection Stability",
        bodyRu = "Замечает обрывы и тихо восстанавливает туннель без вашего участия.",
        bodyEn = "Detects silent drops and restores the tunnel automatically.",
    ),
    ReadyTileItem(
        icon = Icons.AutoMirrored.Rounded.AltRoute,
        titleRu = "Умная маршрутизация",
        titleEn = "Smart Routing",
        bodyRu = "Местные банки и сервисы работают напрямую, а базы обновляются сами.",
        bodyEn = "Local banks and sites bypass automatically with auto-updated lists.",
    ),
    ReadyTileItem(
        icon = Icons.Rounded.Tune,
        titleRu = "Сетевые профили",
        titleEn = "Network Profiles",
        bodyRu = "Автопереключение между Wi-Fi и мобильной сетью уже включено.",
        bodyEn = "Auto-switching between Wi-Fi and cellular data is ready by default.",
    ),
    ReadyTileItem(
        icon = Icons.Rounded.NotificationsActive,
        titleRu = "Уведомления и скорость",
        titleEn = "Live Status",
        bodyRu = "Текущая скорость и состояние подключения всегда видны в шторке.",
        bodyEn = "Current speed and status stay visible right in your notification shade.",
    ),
    ReadyTileItem(
        icon = Icons.Rounded.BatteryChargingFull,
        titleRu = "Экономия заряда",
        titleEn = "Battery Friendly",
        bodyRu = "Спокойная фоновая работа без лишней нагрузки на процессор и батарею.",
        bodyEn = "Lightweight background operation designed to preserve battery life.",
    ),
)

@Composable
private fun PreconfiguredSlide(
    originalFptnSettingsOnly: Boolean = false,
    onToggleOriginalFptnSettingsOnly: (Boolean) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
) {
    val cs = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(cs.tertiaryContainer.copy(alpha = 0.75f)),
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = cs.onTertiaryContainer,
                modifier = Modifier.size(34.dp),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = tr("Всё уже настроено за вас", "Ready Out of the Box"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = cs.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = tr(
                "Ничего крутить не нужно - всё основное для стабильной работы уже включено по умолчанию.",
                "No manual tuning needed - the essential stability features are already active by default.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(modifier = Modifier.height(18.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            readyOutOfTheBoxTiles.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { tile ->
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow.copy(alpha = 0.90f),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(cs.primaryContainer.copy(alpha = 0.72f)),
                                ) {
                                    Icon(
                                        imageVector = tile.icon,
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                Text(
                                    text = tr(tile.titleRu, tile.titleEn),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tr(tile.bodyRu, tile.bodyEn),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    minLines = 3,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.primaryContainer.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VpnKey,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = tr(
                        "Достаточно вставить токен доступа FPTN и потянуть ползунок подключения.",
                        "Just paste your FPTN access token and slide to connect.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurface,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Classical Original FPTN Settings Only option card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable { onToggleOriginalFptnSettingsOnly(!originalFptnSettingsOnly) },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Только настройки ориг. FPTN", "Original FPTN settings only"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                    )
                    Text(
                        text = tr(
                            "Можно оставить в Настройках только классическое меню оригинального FPTN — без лишних разделов. Всегда переключается вверху Настроек.",
                            "You can keep only the classic original FPTN menu in Settings — switchable anytime at the top of Settings.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = originalFptnSettingsOnly,
                    onCheckedChange = onToggleOriginalFptnSettingsOnly,
                    modifier = Modifier.testTag("welcome_original_fptn_only_switch"),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

/* -------------------------------------------------------------------------- */
/*  Slide 3: Interactive Live-Screen Tutorial Picker                          */
/* -------------------------------------------------------------------------- */

@Composable
private fun LiveTutorialPickerSlide(
    pickedTopicIds: Set<String>,
    onToggleTopic: (String) -> Unit,
    onSelectOriginalFptnOnly: () -> Unit,
    onSelectAllToggle: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
) {
    val cs = MaterialTheme.colorScheme
    val allSelected = pickedTopicIds.size == TutorialCatalog.topics.size
    val originalFptnSelected = remember(pickedTopicIds) {
        pickedTopicIds == TutorialCatalog.originalFptnTopicIds.toSet()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(cs.primaryContainer.copy(alpha = 0.78f)),
        ) {
            Icon(
                imageVector = Icons.Rounded.TouchApp,
                contentDescription = null,
                tint = cs.onPrimaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = tr("Интерактивный гид по экранам", "Interactive Screen Guide"),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = cs.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = tr(
                "Отметьте нужные разделы или выберите готовый набор «Только ориг. FPTN» — приложение откроет реальные экраны и покажет каждый элемент.",
                "Pick any sections or tap 'Original FPTN only' — the app opens real screens and highlights what each control does.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cs.secondaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.School,
                    contentDescription = null,
                    tint = cs.onSecondaryContainer,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = tr(
                        "Вернуться к обучению можно в любой момент в «Настройки → Помощь и обучение».",
                        "You can reopen this guide anytime in Settings → Help & Guide.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSecondaryContainer,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr(
                    "Разделы (${pickedTopicIds.size}/${TutorialCatalog.topics.size})",
                    "Sections (${pickedTopicIds.size}/${TutorialCatalog.topics.size})",
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
            )
            TextButton(onClick = onSelectAllToggle) {
                Text(
                    text = if (allSelected) tr("Сбросить", "Clear") else tr("Выбрать все", "Select all"),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        // Quick preset chip for Original FPTN Settings tutorial
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = originalFptnSelected,
                onClick = onSelectOriginalFptnOnly,
                label = {
                    Text(
                        text = tr(
                            "Только ориг. FPTN (${TutorialCatalog.originalFptnTopicIds.size})",
                            "Original FPTN only (${TutorialCatalog.originalFptnTopicIds.size})",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (originalFptnSelected) Icons.Rounded.Check else Icons.Rounded.Tune,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                modifier = Modifier.testTag("tutorial_preset_original_fptn"),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TutorialCatalog.topics.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { topic ->
                        val selected = topic.id in pickedTopicIds
                        val tileColor by animateColorAsState(
                            targetValue = if (selected) {
                                cs.primaryContainer.copy(alpha = 0.85f)
                            } else {
                                cs.surfaceContainerLow.copy(alpha = 0.90f)
                            },
                            animationSpec = tween(180),
                            label = "topicPickBg",
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = tileColor,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onToggleTopic(topic.id) }
                                .testTag("welcome_topic_chip_${topic.id}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.CheckCircle else topic.icon,
                                    contentDescription = null,
                                    tint = if (selected) cs.primary else cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = tr(topic.shortTitleRu, topic.shortTitleEn),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) cs.onPrimaryContainer else cs.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

/* -------------------------------------------------------------------------- */
/*  Reusable Section Picker Bottom Sheet ("Дополнительно" / "Помощь")         */
/* -------------------------------------------------------------------------- */

@Composable
fun TutorialTopicPickerSheet(
    hapticEngine: HapticEngine,
    onDismiss: () -> Unit,
    onStartSelected: (List<String>) -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    SafeBottomSheetDialog(
        onDismiss = onDismiss,
        containerTestTag = "tutorial_topic_picker_sheet",
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Обучение по разделам", "Interactive Guide"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr(
                            "Откроем выбранные экраны и покажем подсказки прямо поверх них",
                            "Opens selected screens with clear spotlight hints",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        hapticEngine.performSegmentTick(view)
                        selectedIds = if (selectedIds.size == TutorialCatalog.topics.size) {
                            emptySet()
                        } else {
                            TutorialCatalog.topics.map { it.id }.toSet()
                        }
                    },
                ) {
                    Text(
                        text = if (selectedIds.size == TutorialCatalog.topics.size) {
                            tr("Сбросить", "Clear")
                        } else {
                            tr("Все (${TutorialCatalog.topics.size})", "All (${TutorialCatalog.topics.size})")
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            val sheetOrigSelected = selectedIds == TutorialCatalog.originalFptnTopicIds.toSet()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = sheetOrigSelected,
                    onClick = {
                        hapticEngine.performSegmentTick(view)
                        val origSet = TutorialCatalog.originalFptnTopicIds.toSet()
                        selectedIds = if (selectedIds == origSet) emptySet() else origSet
                    },
                    label = {
                        Text(
                            text = tr(
                                "Только ориг. FPTN (${TutorialCatalog.originalFptnTopicIds.size})",
                                "Original FPTN only (${TutorialCatalog.originalFptnTopicIds.size})",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (sheetOrigSelected) Icons.Rounded.Check else Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.testTag("picker_preset_original_fptn"),
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(TutorialCatalog.topics, key = { it.id }) { topic ->
                    val checked = topic.id in selectedIds
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (checked) cs.primaryContainer.copy(alpha = 0.65f) else cs.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                hapticEngine.performSegmentTick(view)
                                selectedIds = if (checked) selectedIds - topic.id else selectedIds + topic.id
                            }
                            .testTag("picker_topic_row_${topic.id}"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = topic.icon,
                                contentDescription = null,
                                tint = if (checked) cs.primary else cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr(topic.titleRu, topic.titleEn),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tr(topic.adviceNoteRu, topic.adviceNoteEn),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    hapticEngine.performSegmentTick(view)
                                    selectedIds = if (checked) selectedIds - topic.id else selectedIds + topic.id
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        hapticEngine.performNavigationClick(view)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(0.40f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(tr("Отмена", "Cancel"))
                }
                Button(
                    onClick = {
                        hapticEngine.onOnboardingSlideTransition(forward = true)
                        val ordered = TutorialCatalog.topics
                            .filter { it.id in selectedIds }
                            .map { it.id }
                        onDismiss()
                        if (ordered.isNotEmpty()) {
                            onStartSelected(ordered)
                        }
                    },
                    enabled = selectedIds.isNotEmpty(),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .weight(0.60f)
                        .heightIn(min = 48.dp)
                        .testTag("picker_start_selected_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            tr("Выберите разделы", "Pick sections")
                        } else {
                            tr("Показать (${selectedIds.size})", "Start (${selectedIds.size})")
                        },
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
