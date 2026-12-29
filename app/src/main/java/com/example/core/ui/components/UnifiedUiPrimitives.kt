package com.example.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource

/** Semantic visual tone for shared info/status banners across the app. */
enum class UnifiedBannerTone {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

/** Semantic button hierarchy for shared action buttons across cards, dialogs, and sheets. */
enum class UnifiedButtonStyle {
    PRIMARY,
    TONAL,
    OUTLINED,
    DESTRUCTIVE,
}

/**
 * Single shared card container for settings, banners, and feature modules:
 * uniform corner radius, uniform theme-aware border (`standardCardBorder`), Glass support,
 * and optional springy bounce press feedback.
 */
@Composable
fun UnifiedCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tier: GlassTier = GlassTier.CARD,
    variantSeed: Int = 0,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val baseColor = containerColor ?: if (selected) {
        cs.primaryContainer.copy(alpha = 0.36f)
    } else {
        cs.surfaceContainerLow
    }
    val interaction = rememberExpressiveInteractionSource()
    val cardModifier = modifier
        .fillMaxWidth()
        .glassSurfaceEffect(cornerRadius = 24.dp, tier = tier, variantSeed = variantSeed)
        .let { m ->
            if (onClick != null) {
                m.expressiveBounce(interaction, pressedScale = 0.985f)
                    .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            } else {
                m
            }
        }
    Card(
        modifier = cardModifier,
        shape = shape,
        border = standardCardBorder(selected = selected, tier = tier),
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(baseColor, tier = tier),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/**
 * Single shared status/info/tip plank used across all screens so every banner shares
 * identical spacing, icon badge, typography, and theme-aware outline.
 */
@Composable
fun UnifiedInfoBanner(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    monoDetail: String? = null,
    badge: String? = null,
    tone: UnifiedBannerTone = UnifiedBannerTone.INFO,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val (bg, iconBg, iconTint, titleColor, subColor) = when (tone) {
        UnifiedBannerTone.INFO -> arrayOf(
            cs.secondaryContainer.copy(alpha = 0.42f),
            cs.primary.copy(alpha = 0.16f),
            cs.primary,
            cs.onSurface,
            cs.onSurfaceVariant,
        )
        UnifiedBannerTone.SUCCESS -> arrayOf(
            cs.tertiaryContainer.copy(alpha = 0.50f),
            cs.tertiary,
            cs.onTertiary,
            cs.onTertiaryContainer,
            cs.onTertiaryContainer.copy(alpha = 0.84f),
        )
        UnifiedBannerTone.WARNING -> arrayOf(
            cs.secondaryContainer.copy(alpha = 0.60f),
            cs.secondary,
            cs.onSecondary,
            cs.onSecondaryContainer,
            cs.onSecondaryContainer.copy(alpha = 0.86f),
        )
        UnifiedBannerTone.ERROR -> arrayOf(
            cs.errorContainer.copy(alpha = 0.56f),
            cs.error,
            cs.onError,
            cs.onErrorContainer,
            cs.onErrorContainer.copy(alpha = 0.88f),
        )
    }

    UnifiedCard(
        modifier = modifier,
        containerColor = bg,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = iconBg,
                modifier = Modifier.size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!badge.isNullOrBlank()) {
                        UnifiedStatusPill(label = badge)
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor,
                    )
                }
                if (!monoDetail.isNullOrBlank()) {
                    Text(
                        text = monoDetail,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = subColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            UnifiedActionButton(
                label = actionLabel,
                onClick = onAction,
                style = UnifiedButtonStyle.TONAL,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Compact shared status pill for badges and tags across all cards and banners.
 */
@Composable
fun UnifiedStatusPill(
    label: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/**
 * Single shared Material 3 Expressive button guaranteeing 48.dp touch target, consistent
 * corner shape (16.dp), spring press bounce, and crisp icon + text centering everywhere.
 */
@Composable
fun UnifiedActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: UnifiedButtonStyle = UnifiedButtonStyle.PRIMARY,
    enabled: Boolean = true,
    loading: Boolean = false,
    testTag: String? = null,
) {
    val interaction = rememberExpressiveInteractionSource()
    val shape = RoundedCornerShape(16.dp)
    val btnModifier = modifier
        .heightIn(min = 48.dp)
        .expressiveBounce(interaction, pressedScale = 0.965f)
        .let { if (testTag != null) it.testTag(testTag) else it }
    val inner: @Composable () -> Unit = {
        if (loading) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    when (style) {
        UnifiedButtonStyle.PRIMARY -> Button(
            onClick = onClick,
            enabled = enabled && !loading,
            shape = shape,
            interactionSource = interaction,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = btnModifier,
        ) { inner() }

        UnifiedButtonStyle.TONAL -> FilledTonalButton(
            onClick = onClick,
            enabled = enabled && !loading,
            shape = shape,
            interactionSource = interaction,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = btnModifier,
        ) { inner() }

        UnifiedButtonStyle.OUTLINED -> OutlinedButton(
            onClick = onClick,
            enabled = enabled && !loading,
            shape = shape,
            interactionSource = interaction,
            border = standardCardBorder(selected = false),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = btnModifier,
        ) { inner() }

        UnifiedButtonStyle.DESTRUCTIVE -> Button(
            onClick = onClick,
            enabled = enabled && !loading,
            shape = shape,
            interactionSource = interaction,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = btnModifier,
        ) { inner() }
    }
}

/**
 * Shared selectable option row combining a unified card outline, optional leading icon,
 * title/subtitle, and [StandardSelectionTick].
 */
@Composable
fun UnifiedSelectionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badge: String? = null,
    leadingIcon: ImageVector? = null,
    testTag: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    UnifiedCard(
        modifier = modifier.let { if (testTag != null) it.testTag(testTag) else it },
        selected = selected,
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) cs.primary else cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!badge.isNullOrBlank()) {
                        UnifiedStatusPill(label = badge)
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            StandardSelectionTick(selected = selected)
        }
    }
}

/**
 * Shared popup dialog wrapper giving every modal confirmation/input dialog uniform
 * M3 Expressive rounding, icon header, and standardized primary/dismiss buttons.
 */
@Composable
fun UnifiedPopupDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    body: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        icon = icon?.let { vec ->
            {
                Icon(
                    imageVector = vec,
                    contentDescription = null,
                    tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = body,
        confirmButton = {
            UnifiedActionButton(
                label = confirmLabel,
                onClick = onConfirm,
                enabled = confirmEnabled,
                style = if (destructive) UnifiedButtonStyle.DESTRUCTIVE else UnifiedButtonStyle.PRIMARY,
            )
        },
        dismissButton = dismissLabel?.let { label ->
            {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(label)
                }
            }
        },
    )
}
