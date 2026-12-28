package com.example.feature.help

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.localization.tr
import com.example.feature.onboarding.TutorialAdviceLevel
import com.example.feature.onboarding.TutorialCatalog
import com.example.feature.onboarding.TutorialTopicPickerSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpGuideScreen(
    hapticEngine: HapticEngine,
    onReplayWelcome: () -> Unit,
    onStartTopicTutorial: (List<String>) -> Unit = {},
    onRestoreAllHints: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val view = LocalView.current
    val cs = MaterialTheme.colorScheme
    var showTopicPicker by remember { mutableStateOf(false) }

    if (showTopicPicker) {
        TutorialTopicPickerSheet(
            hapticEngine = hapticEngine,
            onDismiss = { showTopicPicker = false },
            onStartSelected = { ids -> onStartTopicTutorial(ids) },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(tr("Помощь и обучение", "Help & Tutorial")) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("help_guide_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 52.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "help_hero_actions") {
                    SettingsCardGroup {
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
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = cs.primary,
                                )
                                Text(
                                    text = tr("Что нужно трогать, а что нет?", "What should you actually touch?"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = tr(
                                    "Нажмите на любой раздел ниже, чтобы открыть интерактивный мини-урок по нему, или выберите сразу несколько тем.",
                                    "Tap any section below to launch its focused interactive lesson, or pick multiple topics at once.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        hapticEngine.performConfirm(view)
                                        onReplayWelcome()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("help_replay_welcome_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("Введение", "Intro"), maxLines = 1)
                                }
                                FilledTonalButton(
                                    onClick = {
                                        hapticEngine.performNavigationClick(view)
                                        showTopicPicker = true
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("help_pick_topics_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Checklist,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("Выбрать темы", "Pick Topics"), maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    hapticEngine.performSegmentTick(view)
                                    onRestoreAllHints()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 46.dp)
                                    .testTag("help_restore_hints_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Вернуть скрытые подсказки на экранах", "Restore Dismissed Hints"), maxLines = 1)
                            }
                        }
                    }
                }

                items(TutorialCatalog.topics, key = { it.id }) { entry ->
                    val (badgeLabel, badgeContainer, badgeContent) = when (entry.advice) {
                        TutorialAdviceLevel.LEAVE_DEFAULT -> Triple(
                            tr("Обычному пользователю: не трогать", "Average user: leave default"),
                            cs.primaryContainer.copy(alpha = 0.72f),
                            cs.onPrimaryContainer,
                        )
                        TutorialAdviceLevel.OPTIONAL_TUNE -> Triple(
                            tr("Можно настроить под себя", "Safe to customize"),
                            cs.secondaryContainer.copy(alpha = 0.72f),
                            cs.onSecondaryContainer,
                        )
                        TutorialAdviceLevel.ADVANCED_ONLY -> Triple(
                            tr("Для опытных", "Advanced users"),
                            cs.tertiaryContainer.copy(alpha = 0.72f),
                            cs.onTertiaryContainer,
                        )
                    }

                    SettingsCardGroup {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    hapticEngine.performSegmentTick(view)
                                    onStartTopicTutorial(listOf(entry.id))
                                }
                                .padding(15.dp)
                                .testTag("help_topic_card_${entry.id}"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = entry.icon,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = tr(entry.titleRu, entry.titleEn),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.primary.copy(alpha = 0.12f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = cs.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = tr("Урок", "Guide"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.primary,
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = badgeContainer,
                                border = BorderStroke(0.6.dp, badgeContent.copy(alpha = 0.22f)),
                            ) {
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeContent,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = tr(entry.summaryRu, entry.summaryEn),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                            Text(
                                text = "• ${tr(entry.adviceNoteRu, entry.adviceNoteEn)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}
