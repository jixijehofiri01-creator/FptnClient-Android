package com.example.feature.logs

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.clipboard.ClipboardHelper
import com.example.core.haptics.HapticEngine
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.domain.model.LogEntry
import com.example.domain.model.LogLevel
import com.example.feature.onboarding.tourAnchor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LogFilterMode {
    ALL,
    ERRORS,
    WARNINGS,
    TECHNICAL,
}

/**
 * Displays live deep technical diagnostic logs from AppLogStore with millisecond timestamps,
 * level/text filters, single-entry tap copy, full diagnostic report copy, and system share.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
    logs: List<LogEntry>,
    hapticEngine: HapticEngine,
    onExportLogs: () -> String,
    onClearLogs: () -> Unit,
    onShowMessage: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    var filterMode by remember { mutableStateOf(LogFilterMode.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val errorCount by remember(logs) { derivedStateOf { logs.count { it.level == LogLevel.ERROR } } }
    val warnCount by remember(logs) { derivedStateOf { logs.count { it.level == LogLevel.WARN } } }
    val debugCount by remember(logs) { derivedStateOf { logs.count { it.level == LogLevel.DEBUG } } }

    val filteredLogs by remember(logs, filterMode, searchQuery) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            logs.asReversed().filter { entry ->
                val matchesLevel = when (filterMode) {
                    LogFilterMode.ALL -> true
                    LogFilterMode.ERRORS -> entry.level == LogLevel.ERROR
                    LogFilterMode.WARNINGS -> entry.level == LogLevel.WARN || entry.level == LogLevel.ERROR
                    LogFilterMode.TECHNICAL -> entry.level == LogLevel.DEBUG
                }
                if (!matchesLevel) return@filter false
                if (q.isEmpty()) return@filter true
                entry.tag.lowercase().contains(q) ||
                    entry.message.lowercase().contains(q) ||
                    entry.level.name.lowercase().contains(q)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_logs_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("logs_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                actions = {
                    Row(modifier = Modifier.tourAnchor("logs_actions_bar")) {
                        IconButton(
                            onClick = {
                                hapticEngine.performSuccess(view)
                                val report = onExportLogs()
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "FPTN Technical Diagnostics")
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent.createChooser(
                                            shareIntent,
                                            context.getString(R.string.logs_share_chooser),
                                        ),
                                    )
                                }.onFailure {
                                    ClipboardHelper.copyText(context, "FPTN Logs", report)
                                    onShowMessage(context.getString(R.string.logs_copied))
                                }
                            },
                            modifier = Modifier.testTag("logs_share_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = stringResource(R.string.logs_share_cd),
                            )
                        }
                        IconButton(
                            onClick = {
                                hapticEngine.performSuccess(view)
                                ClipboardHelper.copyText(context, "FPTN Logs", onExportLogs())
                                onShowMessage(context.getString(R.string.logs_copied))
                            },
                            modifier = Modifier.testTag("logs_copy_button"),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy_cd))
                        }
                        IconButton(
                            onClick = {
                                hapticEngine.performDestructiveAction(view)
                                onClearLogs()
                            },
                            modifier = Modifier.testTag("logs_clear_button"),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = stringResource(R.string.logs_clear_cd),
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (logs.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp)
                    .tourAnchor("logs_events_list"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.logs_empty),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.logs_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.tokens_cancel_button))
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("logs_search_input"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = filterMode == LogFilterMode.ALL,
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            filterMode = LogFilterMode.ALL
                        },
                        label = { Text(stringResource(R.string.logs_filter_all, logs.size)) },
                        modifier = Modifier.testTag("logs_filter_all"),
                    )
                    FilterChip(
                        selected = filterMode == LogFilterMode.ERRORS,
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            filterMode = LogFilterMode.ERRORS
                        },
                        label = { Text(stringResource(R.string.logs_filter_errors, errorCount)) },
                        modifier = Modifier.testTag("logs_filter_errors"),
                    )
                    FilterChip(
                        selected = filterMode == LogFilterMode.WARNINGS,
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            filterMode = LogFilterMode.WARNINGS
                        },
                        label = { Text(stringResource(R.string.logs_filter_warnings, warnCount + errorCount)) },
                        modifier = Modifier.testTag("logs_filter_warnings"),
                    )
                    FilterChip(
                        selected = filterMode == LogFilterMode.TECHNICAL,
                        onClick = {
                            hapticEngine.performSegmentTick(view)
                            filterMode = LogFilterMode.TECHNICAL
                        },
                        label = { Text(stringResource(R.string.logs_filter_debug, debugCount)) },
                        modifier = Modifier.testTag("logs_filter_debug"),
                    )
                }

                if (filteredLogs.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .tourAnchor("logs_events_list"),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.logs_no_matches),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .tourAnchor("logs_events_list"),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 56.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = filteredLogs,
                            key = { it.id },
                            contentType = { "log_entry" },
                        ) { entry ->
                            val badgeColor = when (entry.level) {
                                LogLevel.ERROR -> MaterialTheme.colorScheme.error
                                LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
                                LogLevel.INFO -> MaterialTheme.colorScheme.primary
                                LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val formattedTime = timeFormat.format(Date(entry.timestampMillis))
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        hapticEngine.performSegmentTick(view)
                                        ClipboardHelper.copyText(
                                            context,
                                            "FPTN Log Entry",
                                            "[$formattedTime] [${entry.level.name}] [${entry.tag}] ${entry.message}",
                                        )
                                        onShowMessage(context.getString(R.string.logs_entry_copied))
                                    },
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (entry.level == LogLevel.ERROR) {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                ),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "$formattedTime • ${entry.level.name} • ${entry.tag}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = badgeColor,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = entry.message,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
