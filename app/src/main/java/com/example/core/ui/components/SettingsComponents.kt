package com.example.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.LocalGlowController
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.core.ui.theme.LocalIsOledTheme
import com.example.core.ui.theme.M3ExpressiveSprings
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource

/**
 * Shared consistent card outline across all themes (Light, Dark, AMOLED, Glass) so every
 * settings section has crisp, uniform contours.
 */
@Composable
fun standardCardBorder(
    selected: Boolean = false,
    tier: GlassTier = GlassTier.CARD,
): BorderStroke {
    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    val isDark = cs.surface.luminance() < 0.45f
    return if (selected) {
        BorderStroke(
            width = 1.25.dp,
            color = cs.primary.copy(alpha = if (isDark) 0.58f else 0.52f),
        )
    } else {
        BorderStroke(
            width = 0.9.dp,
            color = cs.outlineVariant.copy(
                alpha = when {
                    isPureOled -> 0.55f
                    isDark -> 0.36f
                    else -> 0.44f
                },
            ),
        )
    }
}

/**
 * Shared Material 3 container used across settings screens with zero-overhead native rendering.
 */
@Composable
fun SettingsCardGroup(
    modifier: Modifier = Modifier,
    tier: GlassTier = GlassTier.CARD,
    variantSeed: Int = 0,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = standardCardBorder(tier = tier),
        colors = CardDefaults.cardColors(
            containerColor = cs.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/**
 * Standardized Material 3 circular selection badge used across pickers and sheets.
 */
@Composable
fun StandardSelectionTick(
    selected: Boolean,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (selected) cs.primary else Color.Transparent,
        border = if (selected) {
            null
        } else {
            BorderStroke(1.5.dp, cs.outlineVariant.copy(alpha = 0.85f))
        },
        modifier = modifier.size(22.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = contentDescription,
                    tint = cs.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * Unified dark obsidian open-source attribution card used across modules (VPN Hotspot, AdAway, etc.)
 * so every open-source credit shares the exact same visual language, icon badge, and link styling.
 */
data class OpenSourceCreditLink(
    val label: String,
    val url: String,
    val icon: ImageVector = Icons.AutoMirrored.Rounded.OpenInNew,
    val testTag: String? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenSourceCreditCard(
    title: String,
    licenseBadge: String,
    description: String,
    primaryUrlLabel: String,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLinks: List<OpenSourceCreditLink> = emptyList(),
    onOpenUrl: ((String) -> Unit)? = null,
    cardTestTag: String? = null,
) {
    val interactionSource = rememberExpressiveInteractionSource()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF0A0B0E),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier
            .fillMaxWidth()
            .expressiveBounce(interactionSource, pressedScale = 0.985f)
            .let { if (cardTestTag != null) it.testTag(cardTestTag) else it }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onPrimaryClick,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = licenseBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = Color.White.copy(alpha = 0.62f),
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = primaryUrlLabel,
                    tint = Color.White.copy(alpha = 0.80f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
            )
            if (secondaryLinks.isEmpty()) {
                Text(
                    text = primaryUrlLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = Color.White.copy(alpha = 0.92f),
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    secondaryLinks.forEach { link ->
                        val linkInteraction = rememberExpressiveInteractionSource()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .expressiveBounce(linkInteraction, pressedScale = 0.96f)
                                .let { if (link.testTag != null) it.testTag(link.testTag) else it }
                                .clickable(
                                    interactionSource = linkInteraction,
                                    indication = null,
                                ) {
                                    onOpenUrl?.invoke(link.url) ?: onPrimaryClick()
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = link.icon,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = link.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    color = Color.White.copy(alpha = 0.94f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    Row(
        modifier = modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (isPureOled) cs.surfaceContainerLow else cs.surfaceContainerHigh.copy(alpha = 0.85f),
            border = BorderStroke(
                width = 0.9.dp,
                color = cs.outlineVariant.copy(alpha = if (isPureOled) 0.50f else 0.34f),
            ),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = cs.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 18.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f),
    )
}

@Composable
fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    testTag: String? = null,
    clickableRow: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
) {
    val glowController = LocalGlowController.current
    val handleToggle: (Boolean) -> Unit = { next ->
        glowController?.triggerSubtlePulse(
            originX = 0.82f,
            isConnect = next,
            strength = if (next) 0.72f else 0.52f,
        )
        onCheckedChange(next)
    }
    val rowModifier = modifier
        .fillMaxWidth()
        .let {
            if (clickableRow) {
                it.clickable { handleToggle(!checked) }
            } else {
                it
            }
        }
        .padding(contentPadding)
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = titleStyle)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = subtitleStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = handleToggle,
            thumbContent = if (checked) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else {
                null
            },
            modifier = Modifier.let { if (testTag != null) it.testTag(testTag) else it },
        )
    }
}
