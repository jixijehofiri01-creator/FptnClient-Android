package com.example.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.LocalGlowController
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.theme.LocalIsOledTheme

/**
 * Shared Material 3 container, section headers, toggle rows, and dividers used across settings screens.
 * Keeps standard Light & Dark modes strictly uniform (`surfaceContainerLow` with no extra borders),
 * and adds refined hairline borders exclusively in pure-black AMOLED mode (`background == #000000`).
 */
@Composable
fun SettingsCardGroup(
    modifier: Modifier = Modifier,
    tier: GlassTier = GlassTier.CARD,
    variantSeed: Int = 0,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isPureOled = LocalIsOledTheme.current
    val oledBorder = if (isPureOled) {
        BorderStroke(width = 1.dp, color = cs.outlineVariant.copy(alpha = 0.55f))
    } else {
        null
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .glassSurfaceEffect(cornerRadius = 28.dp, tier = tier, variantSeed = variantSeed),
        shape = MaterialTheme.shapes.large,
        border = glassBorderStroke(tier = tier) ?: oledBorder,
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(cs.surfaceContainerLow, tier = tier),
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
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
            border = if (isPureOled) {
                BorderStroke(width = 1.dp, color = cs.outlineVariant.copy(alpha = 0.50f))
            } else {
                null
            },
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
            strength = if (next) 0.82f else 0.62f,
        )
        onCheckedChange(next)
    }
    val rowModifier = modifier
        .fillMaxWidth()
        .let { if (clickableRow) it.clickable { handleToggle(!checked) } else it }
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
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
        )
    }
}
