package com.example.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.R
import com.example.domain.model.FptnServer
import com.example.domain.model.ServerSortOrder
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SafeBottomSheetDialog
import com.example.core.ui.flags.ServerFlagIcon
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.core.ui.theme.LocalReducedMotion
import com.example.core.ui.theme.M3ExpressiveSprings

/**
 * Rock-solid non-collapsing server selector modal:
 * - Hosted in a bottom-aligned Dialog sheet so scrolling the LazyColumn NEVER accidentally collapses/dismisses it!
 * - Includes compact Sort Toggle ("По порядку" vs "По пингу") persisted in settings so servers stay rock-steady during auto-ping.
 */
@Composable
fun ServerPickerSheet(
    servers: List<FptnServer>,
    selectedServerId: Long?,
    autoSelectBest: Boolean,
    sortOrder: ServerSortOrder,
    isPinging: Boolean,
    hapticEngine: HapticEngine,
    showCoatOfArms: Boolean = true,
    onSelectSortOrder: (ServerSortOrder) -> Unit,
    onSelectAuto: () -> Unit,
    onSelectServer: (FptnServer) -> Unit,
    onRefreshPing: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val reducedMotion = LocalReducedMotion.current

    val profileNames = remember(servers) {
        servers.map { it.profileName }.filter { it.isNotBlank() }.distinct()
    }
    var selectedProfileFilter by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(profileNames) {
        if (selectedProfileFilter != null && (profileNames.size <= 1 || selectedProfileFilter !in profileNames)) {
            selectedProfileFilter = null
        }
    }
    val activeProfileFilter = selectedProfileFilter?.takeIf { profileNames.size > 1 && it in profileNames }
    var searchQuery by remember { mutableStateOf("") }

    val filteredServers = remember(servers, activeProfileFilter, searchQuery, sortOrder) {
        val q = searchQuery.trim().lowercase()
        val base = servers.filter { srv ->
            (activeProfileFilter == null || srv.profileName == activeProfileFilter) &&
                (q.isEmpty() ||
                    srv.displayTitle.lowercase().contains(q) ||
                    srv.host.lowercase().contains(q))
        }
        when (sortOrder) {
            ServerSortOrder.ORIGINAL -> base
            ServerSortOrder.BY_PING -> base.sortedWith(
                compareBy<FptnServer> { it.pingMs ?: Int.MAX_VALUE }.thenBy { it.name },
            )
        }
    }

    SafeBottomSheetDialog(
        onDismiss = onDismiss,
        maxWidth = 620.dp,
        maxHeightFraction = 0.86f,
        surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow,
        containerTestTag = "server_picker_modal",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    top = 8.dp,
                ),
        ) {
                    // Header: Title + Ping refresh + Explicit Close button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.home_select_server_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = tr(
                                    "Доступно: ${servers.size} • ${sortOrder.localizedTitle().lowercase()}",
                                    "Available: ${servers.size} • ${sortOrder.localizedTitle().lowercase()}",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FilledTonalIconButton(
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                onRefreshPing()
                            },
                            enabled = !isPinging,
                            modifier = Modifier.testTag("sheet_refresh_ping_button"),
                        ) {
                            if (isPinging) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.home_ping_refresh),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("server_picker_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.close_cd),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Compact Sort Toggle ("По порядку" vs "По пингу") + optional profile chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = sortOrder == ServerSortOrder.ORIGINAL,
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                onSelectSortOrder(ServerSortOrder.ORIGINAL)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.FormatListNumbered,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(ServerSortOrder.ORIGINAL.localizedTitle()) },
                            modifier = Modifier.testTag("server_sort_original_chip"),
                        )
                        FilterChip(
                            selected = sortOrder == ServerSortOrder.BY_PING,
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                onSelectSortOrder(ServerSortOrder.BY_PING)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(ServerSortOrder.BY_PING.localizedTitle()) },
                            modifier = Modifier.testTag("server_sort_ping_chip"),
                        )

                        if (profileNames.size > 1) {
                            Spacer(modifier = Modifier.width(4.dp))
                            FilterChip(
                                selected = selectedProfileFilter == null,
                                onClick = {
                                    hapticEngine.performSegmentTick(view)
                                    selectedProfileFilter = null
                                },
                                label = { Text(tr("Все (${servers.size})", "All (${servers.size})")) },
                            )
                            profileNames.forEach { profileName ->
                                FilterChip(
                                    selected = selectedProfileFilter == profileName,
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        selectedProfileFilter = profileName
                                    },
                                    label = { Text(profileName) },
                                )
                            }
                        }
                    }

                    if (servers.size > 3) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                AnimatedVisibility(
                                    visible = searchQuery.isNotEmpty(),
                                    enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.8f),
                                    exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.8f),
                                ) {
                                    IconButton(
                                        onClick = {
                                            hapticEngine.performSegmentTick(view)
                                            searchQuery = ""
                                        },
                                        modifier = Modifier.testTag("server_picker_search_clear"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.close_cd),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                            placeholder = { Text(tr("Поиск страны, узла или профиля…", "Search country, server, or profile…")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("server_picker_search"),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Auto-select best ping row
                    val autoBg by animateColorAsState(
                        targetValue = if (autoSelectBest) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        animationSpec = M3ExpressiveSprings.defaultEffects(),
                        label = "autoServerBg",
                    )
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = autoBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("server_auto_option")
                            .clickable {
                                hapticEngine.performConfirm(view)
                                onSelectAuto()
                                onDismiss()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (autoSelectBest) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.home_server_auto),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (autoSelectBest) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Text(
                                    text = tr("Автоматически выбирает самый быстрый узел", "Automatically selects the fastest server"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (autoSelectBest) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            AnimatedVisibility(
                                visible = autoSelectBest,
                                enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.78f),
                                exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.78f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(8.dp))

                    // Scrollable server list cleanly bounded above system navigation bar
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .testTag("server_picker_list"),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = filteredServers,
                            key = { it.id },
                            contentType = { "server_row" },
                        ) { server ->
                            val isSelected = !autoSelectBest && server.id == selectedServerId
                            ServerPickerRow(
                                server = server,
                                isSelected = isSelected,
                                showCoatOfArms = showCoatOfArms,
                                modifier = if (reducedMotion) {
                                    Modifier
                                } else {
                                    Modifier.animateItem(
                                        placementSpec = M3ExpressiveSprings.defaultSpatial(),
                                    )
                                },
                                onClick = {
                                    hapticEngine.performConfirm(view)
                                    onSelectServer(server)
                                    onDismiss()
                                },
                            )
                        }
                    }
        }
    }
}

@Composable
private fun ServerPickerRow(
    server: FptnServer,
    isSelected: Boolean,
    showCoatOfArms: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val rowBg by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = M3ExpressiveSprings.defaultEffects(),
        label = "serverRowBg",
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = rowBg,
        modifier = modifier
            .fillMaxWidth()
            .testTag("server_item_${server.id}")
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServerFlagIcon(
                countryCode = server.countryCode,
                isCensoredZone = server.isCensoredZone,
                size = 34.dp,
                showCoatOfArms = showCoatOfArms,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = server.cleanDisplayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = server.endpoint,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (server.isCensoredZone) {
                        Text(
                            text = stringResource(R.string.home_censored_server_tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            PingBadge(pingMs = server.pingMs)
        }
    }
}

@Composable
fun PingBadge(pingMs: Int?) {
    val msUnit = tr("мс", "ms")
    val (label, targetContainerColor, targetContentColor) = when {
        pingMs == null -> Triple(
            "- $msUnit",
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        pingMs < 90 -> Triple(
            "$pingMs $msUnit",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
        )
        pingMs < 200 -> Triple(
            "$pingMs $msUnit",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        else -> Triple(
            "$pingMs $msUnit",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
        )
    }

    val containerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = M3ExpressiveSprings.defaultEffects(),
        label = "pingBadgeContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContentColor,
        animationSpec = M3ExpressiveSprings.defaultEffects(),
        label = "pingBadgeContent",
    )

    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFamily,
                fontFeatureSettings = "tnum",
            ),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
