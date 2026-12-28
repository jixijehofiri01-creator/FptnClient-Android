package com.example.feature.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.core.config.FptnConstants
import com.example.core.haptics.HapticEngine
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.M3ExpressiveSprings
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import com.example.data.repository.FptnProjectMeta
import com.example.domain.model.AppLanguage
import com.example.feature.onboarding.InteractiveExpressiveShape

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsSponsorsAndAboutContent(
    expanded: Boolean,
    projectMeta: FptnProjectMeta,
    isLoadingProjectMeta: Boolean,
    hapticEngine: HapticEngine,
    onRefreshProjectMeta: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f

    // Strictly vertical top-anchored accordion expansion (no horizontal slide/pop-out from left)
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn(tween(220)) + expandVertically(
            animationSpec = M3ExpressiveSprings.defaultSpatial(),
            expandFrom = Alignment.Top,
        ),
        exit = fadeOut(tween(140)) + shrinkVertically(
            animationSpec = tween(200),
            shrinkTowards = Alignment.Top,
        ),
    ) {
        var showAllContributors by remember { mutableStateOf(false) }
        val officialSponsors = remember(projectMeta) {
            projectMeta.officialSponsors.ifEmpty { projectMeta.sponsors }
        }
        val contributors = projectMeta.contributors

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

            // Material 3 Expressive FPTN Gratitude Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (isDark) cs.surfaceContainer else cs.primaryContainer.copy(alpha = 0.26f),
                border = BorderStroke(
                    1.dp,
                    cs.primary.copy(alpha = if (isDark) 0.28f else 0.24f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        InteractiveExpressiveShape(
                            petals = 10,
                            waveDepth = 0.12f,
                            color = cs.primaryContainer.copy(alpha = if (isDark) 0.72f else 0.90f),
                            size = 48.dp,
                            rotationDurationMs = 16_000,
                            hapticEngine = hapticEngine,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = cs.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Оригинальный проект FPTN", "Original FPTN Project"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = projectMeta.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                onRefreshProjectMeta()
                            },
                            enabled = !isLoadingProjectMeta,
                            modifier = Modifier.testTag("sponsors_refresh_button"),
                        ) {
                            if (isLoadingProjectMeta) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.settings_sponsors_refresh_cd),
                                )
                            }
                        }
                    }

                    if (projectMeta.githubStars != null || projectMeta.latestRelease != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            projectMeta.githubStars?.let { stars ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = cs.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "GitHub: $stars",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = cs.onSurface,
                                        )
                                    }
                                }
                            }
                            projectMeta.latestRelease?.let { release ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_sponsors_release, release),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (officialSponsors.isNotEmpty()) {
                        Text(
                            text = tr(
                                "Официальные спонсоры (${officialSponsors.size})",
                                "Official Sponsors (${officialSponsors.size})",
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            officialSponsors.forEach { sponsor ->
                                val sponsorInteraction = rememberExpressiveInteractionSource()
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = cs.surfaceContainerLow,
                                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .expressiveBounce(sponsorInteraction, pressedScale = 0.96f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(
                                            enabled = !sponsor.url.isNullOrBlank(),
                                            interactionSource = sponsorInteraction,
                                            indication = ripple(),
                                        ) {
                                            hapticEngine.performNavigationClick(view)
                                            sponsor.url?.let { url ->
                                                runCatching {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                                }
                                            }
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = sponsor.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = cs.onSurface,
                                            )
                                            Text(
                                                text = sponsor.tier,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                            )
                                        }
                                        if (!sponsor.url.isNullOrBlank()) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (contributors.isNotEmpty()) {
                        val visibleContributors = if (showAllContributors) contributors else contributors.take(10)
                        Text(
                            text = tr(
                                "Контрибьюторы fptn-project (${contributors.size})",
                                "fptn-project Contributors (${contributors.size})",
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            visibleContributors.forEach { contributor ->
                                AssistChip(
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        contributor.url?.let { url ->
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = contributor.name,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                )
                            }
                        }
                        if (contributors.size > 10) {
                            TextButton(
                                onClick = {
                                    hapticEngine.performSegmentTick(view)
                                    showAllContributors = !showAllContributors
                                },
                                modifier = Modifier.testTag("sponsors_toggle_all_contributors"),
                            ) {
                                Text(
                                    if (showAllContributors) {
                                        tr("Свернуть список", "Show fewer")
                                    } else {
                                        tr(
                                            "Показать всех (${contributors.size})",
                                            "Show all (${contributors.size})",
                                        )
                                    },
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AboutLinkPill(
                            icon = Icons.Rounded.Language,
                            label = "fptn.org",
                            testTag = "sponsors_site_button",
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(FptnConstants.OFFICIAL_SITE_URL)),
                                    )
                                }
                            },
                        )
                        AboutLinkPill(
                            icon = Icons.Rounded.Code,
                            label = "Original FPTN",
                            testTag = "sponsors_github_button",
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(FptnConstants.OFFICIAL_ANDROID_GITHUB_URL),
                                        ),
                                    )
                                }
                            },
                        )
                        AboutLinkPill(
                            icon = Icons.Rounded.Send,
                            label = "Telegram",
                            testTag = "sponsors_telegram_button",
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(FptnConstants.OFFICIAL_TELEGRAM_CHANNEL_URL)),
                                    )
                                }
                            },
                        )
                    }
                }
            }

            // Styled M3 Fork summary card
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    cs.outlineVariant.copy(alpha = 0.45f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InteractiveExpressiveShape(
                            petals = 6,
                            waveDepth = 0.15f,
                            color = cs.tertiaryContainer.copy(alpha = if (isDark) 0.65f else 0.85f),
                            size = 48.dp,
                            rotationDurationMs = 14_000,
                            reverseDirection = true,
                            hapticEngine = hapticEngine,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = cs.onTertiaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = tr("Этот клиент (форк FPTN VPN)", "This Client (FPTN VPN Fork)"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                        )
                    }
                    Text(
                        text = tr(
                            "Собран на оригинальном ядре libfptn: интерфейс Material 3, маршрутизация по серверам, раздача VPN Hotspot (по мотивам Mygod/VPNHotspot), Root-режим и Kill Switch. Инфраструктура и протокол принадлежат команде FPTN.",
                            "Built on the official libfptn core: Material 3 UI, per-server routing, VPN Hotspot (inspired by Mygod/VPNHotspot), Root mode, and Kill Switch. Core protocol and servers belong to the FPTN team.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    AboutLinkPill(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = "FPTN VPN GitHub",
                        testTag = "sponsors_fork_github_button",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(FptnConstants.FORK_GITHUB_URL)),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutLinkPill(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val interaction = rememberExpressiveInteractionSource()
    FilledTonalButton(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(999.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .expressiveBounce(interaction, pressedScale = 0.92f)
            .testTag(testTag),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun EasterEggVersionFooter(
    hapticEngine: HapticEngine,
    bestScore: Int,
    onLaunchEasterEgg: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isRu = LocalIsRussian.current
    var tapCount by remember { mutableIntStateOf(0) }
    var lastTapMs by remember { mutableLongStateOf(0L) }
    val pillInteraction = rememberExpressiveInteractionSource()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = Color.Transparent,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .expressiveBounce(pillInteraction, pressedScale = 0.90f)
                .clip(RoundedCornerShape(50))
                .testTag("settings_version_easter_egg_pill")
                .clickable(
                    interactionSource = pillInteraction,
                    indication = ripple(),
                ) {
                    val now = System.currentTimeMillis()
                    if (now - lastTapMs > 1800L) {
                        tapCount = 1
                    } else {
                        tapCount++
                    }
                    lastTapMs = now
                    val remaining = 7 - tapCount
                    when {
                        remaining <= 0 -> {
                            tapCount = 0
                            hapticEngine.onConnectWaveLaunch()
                            onLaunchEasterEgg()
                        }
                        remaining in 1..3 -> {
                            hapticEngine.performConfirm(view)
                            Toast.makeText(
                                context,
                                tr(
                                    isRu,
                                    "Ещё $remaining нажатия до секретного пакета FPTN...",
                                    "$remaining more taps to unlock FPTN secret...",
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        else -> {
                            hapticEngine.performSegmentTick(view)
                        }
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = buildString {
                        append("FPTN VPN • v${BuildConfig.VERSION_NAME}")
                        if (bestScore > 0) {
                            append("  •  ★ $bestScore")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

@Composable
internal fun CompactLanguageToggle(
    isRussianActive: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.testTag("settings_language_switcher"),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LanguageSegmentPill(
                label = "RU",
                selected = isRussianActive,
                testTag = "settings_lang_ru",
                onClick = { onSelectLanguage(AppLanguage.RU) },
            )
            LanguageSegmentPill(
                label = "EN",
                selected = !isRussianActive,
                testTag = "settings_lang_en",
                onClick = { onSelectLanguage(AppLanguage.EN) },
            )
        }
    }
}

@Composable
private fun LanguageSegmentPill(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        label = "langPillBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "langPillText",
    )
    val pillInteraction = rememberExpressiveInteractionSource()
    Box(
        modifier = Modifier
            .expressiveBounce(pillInteraction, pressedScale = 0.88f)
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .clickable(
                interactionSource = pillInteraction,
                indication = ripple(),
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 7.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
        )
    }
}
