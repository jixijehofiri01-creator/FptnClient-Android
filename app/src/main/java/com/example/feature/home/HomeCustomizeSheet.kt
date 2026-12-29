package com.example.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SafeBottomSheetDialog
import com.example.core.ui.localization.localizedDescription
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.domain.model.HomeQuickTileId
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class QuickTileCategory {
    ALL,
    CONNECTION,
    BYPASS_DNS,
    NETWORK,
    VISUAL,
}

private fun HomeQuickTileId.category(): QuickTileCategory = when (this) {
    HomeQuickTileId.PRESET,
    HomeQuickTileId.AUTO_SWITCH_PRESET,
    HomeQuickTileId.AUTO_SERVER,
    HomeQuickTileId.AUTO_FAILOVER,
    HomeQuickTileId.STALL_WATCHDOG,
    HomeQuickTileId.KEEP_ALIVE,
    HomeQuickTileId.KILL_SWITCH,
    -> QuickTileCategory.CONNECTION

    HomeQuickTileId.SLIDING_TUNNEL,
    HomeQuickTileId.BYPASS_METHOD,
    HomeQuickTileId.BYPASS_REGION,
    HomeQuickTileId.SMART_DNS,
    HomeQuickTileId.ADBLOCK_DNS,
    HomeQuickTileId.MANUAL_OVERRIDES,
    HomeQuickTileId.SMART_RF,
    -> QuickTileCategory.BYPASS_DNS

    HomeQuickTileId.SERVER_ROUTING,
    HomeQuickTileId.SPLIT_APPS,
    HomeQuickTileId.VPN_HOTSPOT,
    HomeQuickTileId.ROOT_STEALTH,
    HomeQuickTileId.MTU,
    HomeQuickTileId.IPV6_TUNNEL,
    HomeQuickTileId.LOGS,
    -> QuickTileCategory.NETWORK

    HomeQuickTileId.SPEED_GRAPH,
    HomeQuickTileId.WEATHER_EFFECT,
    HomeQuickTileId.SOLAR_GLASS,
    HomeQuickTileId.HAPTICS,
    -> QuickTileCategory.VISUAL
}

internal fun HomeQuickTileId.iconVector(): ImageVector = when (this) {
    HomeQuickTileId.PRESET -> Icons.Rounded.Tune
    HomeQuickTileId.SLIDING_TUNNEL -> Icons.Rounded.Layers
    HomeQuickTileId.BYPASS_METHOD -> Icons.Rounded.Shield
    HomeQuickTileId.SMART_DNS -> Icons.Rounded.Dns
    HomeQuickTileId.STALL_WATCHDOG -> Icons.Rounded.Speed
    HomeQuickTileId.MTU -> Icons.Rounded.SwapHoriz
    HomeQuickTileId.ROOT_STEALTH -> Icons.Rounded.AdminPanelSettings
    HomeQuickTileId.SMART_RF -> Icons.Rounded.Public
    HomeQuickTileId.AUTO_SWITCH_PRESET -> Icons.Rounded.AutoMode
    HomeQuickTileId.SPLIT_APPS -> Icons.Rounded.Apps
    HomeQuickTileId.HAPTICS -> Icons.Rounded.Vibration
    HomeQuickTileId.LOGS -> Icons.Rounded.Terminal
    HomeQuickTileId.BYPASS_REGION -> Icons.Rounded.PinDrop
    HomeQuickTileId.MANUAL_OVERRIDES -> Icons.Rounded.Lock
    HomeQuickTileId.AUTO_FAILOVER -> Icons.Rounded.AutoAwesome
    HomeQuickTileId.VPN_HOTSPOT -> Icons.Rounded.WifiTethering
    HomeQuickTileId.SERVER_ROUTING -> Icons.Rounded.Route
    HomeQuickTileId.KILL_SWITCH -> Icons.Rounded.Security
    HomeQuickTileId.KEEP_ALIVE -> Icons.Rounded.Hub
    HomeQuickTileId.SPEED_GRAPH -> Icons.AutoMirrored.Rounded.ShowChart
    HomeQuickTileId.ADBLOCK_DNS -> Icons.Rounded.Block
    HomeQuickTileId.AUTO_SERVER -> Icons.Rounded.AutoAwesome
    HomeQuickTileId.IPV6_TUNNEL -> Icons.Rounded.Public
    HomeQuickTileId.WEATHER_EFFECT -> Icons.Rounded.Cloud
    HomeQuickTileId.SOLAR_GLASS -> Icons.Rounded.WbTwilight
}

/**
 * Clean, modern Material 3 Home Quick-Tiles customizer sheet:
 * - Two crisp tabs: "Каталог" (categorized 1-tap toggle + search) and "Порядок" (reorder & remove).
 * - Uses [SafeBottomSheetDialog] so the Done button and list tail ALWAYS clear system navigation bars.
 */
@Composable
fun HomeCustomizeSheet(
    activeTiles: List<HomeQuickTileId>,
    isRootAvailable: Boolean,
    hapticEngine: HapticEngine?,
    onAddTile: (HomeQuickTileId) -> Unit,
    onRemoveTile: (HomeQuickTileId) -> Unit,
    onMoveTile: (HomeQuickTileId, Int) -> Unit,
    onResetDefaults: () -> Unit,
    onVerifyRootAccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Catalog, 1 = Order
    var selectedCategory by remember { mutableStateOf(QuickTileCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    val allEligibleTiles = remember(isRootAvailable) {
        HomeQuickTileId.entries.filter {
            it != HomeQuickTileId.WEATHER_EFFECT &&
                it != HomeQuickTileId.SOLAR_GLASS &&
                (!it.requiresRoot || isRootAvailable)
        }
    }
    val activeSet = remember(activeTiles) { activeTiles.toSet() }

    val localizedTileMeta = allEligibleTiles.associateWith { tile ->
        tile.localizedTitle().lowercase() to tile.localizedDescription().lowercase()
    }
    val filteredCatalog = remember(allEligibleTiles, selectedCategory, searchQuery, localizedTileMeta) {
        val q = searchQuery.trim().lowercase()
        allEligibleTiles.filter { tile ->
            val catOk = selectedCategory == QuickTileCategory.ALL || tile.category() == selectedCategory
            if (!catOk) return@filter false
            if (q.isEmpty()) return@filter true
            val (locTitle, locDesc) = localizedTileMeta[tile] ?: ("" to "")
            locTitle.contains(q) ||
                locDesc.contains(q) ||
                tile.title.lowercase().contains(q) ||
                tile.description.lowercase().contains(q)
        }
    }

    val hasSuBinary by produceState(initialValue = false, key1 = isRootAvailable) {
        value = if (isRootAvailable) {
            false
        } else {
            withContext(Dispatchers.IO) { RootShellManager.hasSuBinaryOnDevice() }
        }
    }

    SafeBottomSheetDialog(
        onDismiss = onDismiss,
        maxHeightFraction = 0.88f,
        containerTestTag = "home_customize_sheet",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Настройка главного экрана", "Customize Home"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = tr(
                            "Активно плиток: ${activeTiles.size} из ${allEligibleTiles.size}",
                            "Active tiles: ${activeTiles.size} of ${allEligibleTiles.size}",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        hapticEngine?.performSegmentTick(view)
                        onResetDefaults()
                    },
                    modifier = Modifier.testTag("quick_tiles_reset_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("Сброс", "Reset"))
                }
                IconButton(
                    onClick = {
                        hapticEngine?.performSegmentTick(view)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("quick_tiles_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = tr("Закрыть", "Close"),
                    )
                }
            }

            // Segmented mode switch: Catalog (1-tap add/remove) vs Order (move up/down)
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth(),
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = {
                        hapticEngine?.performSegmentTick(view)
                        selectedTab = 0
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("quick_tiles_tab_catalog"),
                ) {
                    Text(tr("Каталог", "Catalog"), maxLines = 1)
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = {
                        hapticEngine?.performSegmentTick(view)
                        selectedTab = 1
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("quick_tiles_tab_order"),
                ) {
                    Text(tr("Порядок (${activeTiles.size})", "Order (${activeTiles.size})"), maxLines = 1)
                }
            }

            if (selectedTab == 0) {
                // Search + Category chips
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = tr("Очистить", "Clear"))
                            }
                        }
                    },
                    placeholder = { Text(tr("Найти плитку…", "Find tile…")) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_tiles_search_input"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val categories = listOf(
                        QuickTileCategory.ALL to tr("Все", "All"),
                        QuickTileCategory.CONNECTION to tr("Связь", "Connect"),
                        QuickTileCategory.BYPASS_DNS to tr("Обход и DNS", "Bypass & DNS"),
                        QuickTileCategory.NETWORK to tr("Сеть", "Network"),
                        QuickTileCategory.VISUAL to tr("Вид", "Visual"),
                    )
                    categories.forEach { (cat, label) ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                hapticEngine?.performSegmentTick(view)
                                selectedCategory = cat
                            },
                            label = { Text(label, maxLines = 1) },
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredCatalog, key = { "cat_${it.name}" }) { tile ->
                        val isActive = tile in activeSet
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.70f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = if (isActive) {
                                BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                            } else {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isActive) {
                                        hapticEngine?.performSegmentTick(view)
                                        onRemoveTile(tile)
                                    } else {
                                        hapticEngine?.performConfirm(view)
                                        onAddTile(tile)
                                    }
                                }
                                .testTag(if (isActive) "quick_tile_remove_${tile.name}" else "quick_tile_add_${tile.name}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = tile.iconVector(),
                                            contentDescription = null,
                                            tint = if (isActive) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tile.localizedTitle(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tile.localizedDescription(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isActive) Icons.Rounded.Check else Icons.Rounded.Add,
                                            contentDescription = if (isActive) tr("Убрать", "Remove") else tr("Добавить", "Add"),
                                            tint = if (isActive) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (hasSuBinary) {
                        item(key = "restore_root_tile_card") {
                            RootRestoreTileBanner(onVerifyRootAccess = onVerifyRootAccess)
                        }
                    }
                }
            } else {
                // Reorder tab
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (activeTiles.isEmpty()) {
                        item(key = "empty_order") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = tr(
                                        "Нет активных плиток - выберите нужные на вкладке «Каталог».",
                                        "No active tiles yet - add them from the Catalog tab.",
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        itemsIndexed(activeTiles, key = { _, item -> "ord_${item.name}" }) { index, tile ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = tile.iconVector(),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tile.localizedTitle(),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "#${index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            hapticEngine?.performSegmentTick(view)
                                            onMoveTile(tile, -1)
                                        },
                                        enabled = index > 0,
                                        modifier = Modifier.testTag("quick_tile_up_${tile.name}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowUp,
                                            contentDescription = tr("Переместить выше", "Move up"),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            hapticEngine?.performSegmentTick(view)
                                            onMoveTile(tile, 1)
                                        },
                                        enabled = index < activeTiles.lastIndex,
                                        modifier = Modifier.testTag("quick_tile_down_${tile.name}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = tr("Переместить ниже", "Move down"),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            hapticEngine?.performDestructiveAction(view)
                                            onRemoveTile(tile)
                                        },
                                        modifier = Modifier.testTag("quick_tile_order_remove_${tile.name}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = tr("Убрать плитку", "Remove tile"),
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    hapticEngine?.performConfirm(view)
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("quick_tiles_done_button"),
            ) {
                Text(tr("Готово", "Done"))
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun RootRestoreTileBanner(
    onVerifyRootAccess: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AdminPanelSettings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Плитка Root скрыта", "Root tile is hidden"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = tr(
                        "Если вы выдали права su в Magisk/KernelSU - нажмите проверить.",
                        "If you granted su in Magisk/KernelSU, tap Verify.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                )
            }
            FilledTonalButton(
                onClick = onVerifyRootAccess,
                modifier = Modifier.testTag("quick_tiles_restore_root_button"),
            ) {
                Text(tr("Проверить", "Verify"))
            }
        }
    }
}
