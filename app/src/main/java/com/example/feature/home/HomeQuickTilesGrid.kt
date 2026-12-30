package com.example.feature.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SafeBottomSheetDialog
import com.example.core.ui.components.StandardSelectionTick
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.core.ui.theme.expressiveBounce
import com.example.core.ui.theme.rememberExpressiveInteractionSource
import com.example.domain.model.BypassMethod
import com.example.domain.model.BypassRegion
import com.example.domain.model.DnsMode
import com.example.domain.model.HomeQuickTileId
import com.example.domain.model.SavedDnsEntry
import com.example.domain.model.SlidingTunnelMode
import com.example.domain.model.VpnSettings
import com.example.domain.model.WeatherEffectMode

internal val QUICK_TILE_HEIGHT = 104.dp
internal val QUICK_TILE_GAP = 10.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeQuickSettingsGrid(
    settings: VpnSettings,
    isRootAvailable: Boolean,
    isVpnActive: Boolean,
    onSelectSlidingTunnel: (SlidingTunnelMode) -> Unit,
    onSelectBypassMethod: (BypassMethod) -> Unit,
    onApplyPreset: (String) -> Unit,
    onSelectDnsMode: (DnsMode) -> Unit,
    onSelectDnsEntry: (SavedDnsEntry) -> Unit = {},
    onSelectBypassRegion: (BypassRegion) -> Unit = {},
    onToggleAutoFailover: (Boolean) -> Unit = {},
    onCycleDnsMode: () -> Unit = {},
    onToggleRootMode: (Boolean) -> Unit,
    onToggleStallWatchdog: (Boolean) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onToggleSmartRf: (Boolean) -> Unit,
    onToggleAutoSwitchPreset: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onAddQuickTile: (HomeQuickTileId) -> Unit,
    onRemoveQuickTile: (HomeQuickTileId) -> Unit,
    onMoveQuickTile: (HomeQuickTileId, Int) -> Unit,
    onReorderQuickTiles: (List<HomeQuickTileId>) -> Unit = {},
    hapticEngine: HapticEngine? = null,
    onResetQuickTiles: () -> Unit,
    onVerifyRootAccess: () -> Unit = {},
    onLockedAttempt: () -> Unit,
    onOpenPresetsSettings: () -> Unit,
    onOpenBypassSettings: () -> Unit,
    onOpenDnsSettings: () -> Unit,
    onOpenTunnelingSettings: () -> Unit,
    onOpenManualOverrides: () -> Unit = {},
    onOpenLogs: () -> Unit,
    onOpenHotspotSettings: () -> Unit = {},
    onOpenServerRoutingSettings: () -> Unit = {},
    onOpenRootSettings: () -> Unit = {},
    onOpenAppearanceSettings: () -> Unit = {},
    onOpenAdditionalSettings: () -> Unit = {},
    onToggleHotspotSharing: () -> Unit = {},
    onToggleHotspotTtl: (Boolean) -> Unit = {},
    onToggleWifiRepeater: () -> Unit = {},
    onToggleKillSwitch: (Boolean) -> Unit = {},
    onToggleKeepAlive: (Boolean) -> Unit = {},
    onToggleSpeedGraph: (Boolean) -> Unit = {},
    onSelectAutoServerQuick: () -> Unit = {},
    onToggleIpv6: (Boolean) -> Unit = {},
    onSelectWeatherMode: (WeatherEffectMode) -> Unit = {},
    onToggleSolarGlass: (Boolean) -> Unit = {},
) {
    val view = LocalView.current
    val density = LocalDensity.current
    var showCustomizer by remember { mutableStateOf(false) }
    var isReorderMode by remember { mutableStateOf(false) }
    var selectedSwapTileId by remember { mutableStateOf<HomeQuickTileId?>(null) }

    val visibleTiles = remember(settings.homeQuickTiles, isRootAvailable) {
        settings.homeQuickTiles
            .distinct()
            .filter { tile -> !tile.requiresRoot || isRootAvailable }
    }

    // Flat 2D drag-and-drop state: single container, uniform 104dp tile geometry, zero layout jitter.
    var liveTiles by remember { mutableStateOf(visibleTiles) }
    var draggedTileId by remember { mutableStateOf<HomeQuickTileId?>(null) }
    var dragTopLeftPx by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(visibleTiles) {
        if (draggedTileId == null) {
            liveTiles = visibleTiles
        }
        if (selectedSwapTileId != null && selectedSwapTileId !in visibleTiles) {
            selectedSwapTileId = null
        }
    }

    LaunchedEffect(isReorderMode) {
        if (!isReorderMode) {
            selectedSwapTileId = null
            draggedTileId = null
            dragTopLeftPx = Offset.Zero
        }
    }

    val latestLiveTiles by rememberUpdatedState(liveTiles)
    val latestOnReorder by rememberUpdatedState(onReorderQuickTiles)
    val latestVisibleTiles by rememberUpdatedState(visibleTiles)
    val latestAllTiles by rememberUpdatedState(settings.homeQuickTiles)
    val latestIsRoot by rememberUpdatedState(isRootAvailable)
    val latestIsReorderMode by rememberUpdatedState(isReorderMode)

    fun commitOrder(nextOrder: List<HomeQuickTileId>) {
        if (nextOrder != latestVisibleTiles) {
            val hiddenRootTiles = latestAllTiles.filter { it.requiresRoot && !latestIsRoot }
            latestOnReorder(nextOrder + hiddenRootTiles)
        }
    }

    fun moveTileIndex(fromIdx: Int, toIdx: Int) {
        val current = latestLiveTiles
        if (fromIdx !in current.indices || toIdx !in current.indices || fromIdx == toIdx) return
        val mutable = current.toMutableList()
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        liveTiles = mutable
        hapticEngine?.performSliderStep(view)
    }

    val availableToAddCount = remember(liveTiles, isRootAvailable) {
        HomeQuickTileId.entries.count { tile ->
            (!tile.requiresRoot || isRootAvailable) && tile !in liveTiles
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_quick_settings"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Быстрые настройки", "Quick controls"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isReorderMode || draggedTileId != null) {
                    Text(
                        text = if (selectedSwapTileId != null) {
                            tr("Нажмите на вторую плитку для обмена", "Tap another tile to swap")
                        } else {
                            tr("Перетаскивайте плитки или нажмите на 2 для обмена", "Drag tiles smoothly or tap 2 to swap")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (liveTiles.size > 1) {
                TextButton(
                    onClick = {
                        hapticEngine?.performSegmentTick(view)
                        isReorderMode = !isReorderMode
                    },
                    modifier = Modifier.testTag("home_quick_settings_edit_order_button"),
                ) {
                    Icon(
                        imageVector = if (isReorderMode) Icons.Rounded.Check else Icons.Rounded.OpenWith,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (isReorderMode) tr("Готово", "Done") else tr("Двигать", "Move"),
                        maxLines = 1,
                    )
                }
            }
            TextButton(
                onClick = {
                    isReorderMode = false
                    showCustomizer = true
                },
                modifier = Modifier.testTag("home_quick_settings_customize_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(tr("Настроить", "Customize"), maxLines = 1)
            }
        }

        if (liveTiles.isEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_quick_settings_empty_card")
                    .clickable { showCustomizer = true },
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Нет активных модулей", "No active quick tiles"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = tr("Нажмите, чтобы добавить нужные быстрые настройки", "Tap to add quick controls to the home screen"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            // Flat uniform-height 2-column grid with exact arithmetic slot positions.
            // Sibling tiles glide on GPU via graphicsLayer without relayout or overlap,
            // and long-press enters reorder mode without cancelling the active drag.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val maxWidthPx = with(density) { maxWidth.toPx() }
                val gapPx = with(density) { QUICK_TILE_GAP.toPx() }
                val tileHeightPx = with(density) { QUICK_TILE_HEIGHT.toPx() }
                val tileWidthPx = kotlin.math.floor(((maxWidthPx - gapPx) / 2f).coerceAtLeast(1f))
                val tileWidthDp = with(density) { tileWidthPx.toDp() }
                val col1X = kotlin.math.floor(maxWidthPx - tileWidthPx).coerceAtLeast(tileWidthPx)
                val colStridePx = col1X
                val rowStridePx = tileHeightPx + gapPx
                val removeCornerExclusionPx = with(density) { 48.dp.toPx() }

                val showAddSlot = !isReorderMode && availableToAddCount > 0 && (liveTiles.size % 2 == 1)
                val totalSlots = liveTiles.size + if (showAddSlot) 1 else 0
                val rowCount = ((totalSlots + 1) / 2).coerceAtLeast(1)
                val gridHeightDp = QUICK_TILE_HEIGHT * rowCount + QUICK_TILE_GAP * (rowCount - 1)

                fun slotX(idx: Int): Float = if (idx % 2 == 0) 0f else col1X
                fun slotY(idx: Int): Float = (idx / 2) * rowStridePx

                fun hitTestSlot(pos: Offset, count: Int): Int {
                    if (pos.x < 0f || pos.y < 0f) return -1
                    val col = when {
                        pos.x <= tileWidthPx -> 0
                        pos.x >= colStridePx && pos.x <= colStridePx + tileWidthPx -> 1
                        else -> return -1
                    }
                    val row = (pos.y / rowStridePx).toInt()
                    val localY = pos.y - row * rowStridePx
                    if (localY < 0f || localY > tileHeightPx) return -1
                    val idx = row * 2 + col
                    return if (idx in 0 until count) idx else -1
                }

                fun isInsideRemoveCorner(pos: Offset, slotIdx: Int): Boolean {
                    val localX = pos.x - slotX(slotIdx)
                    val localY = pos.y - slotY(slotIdx)
                    return localX >= (tileWidthPx - removeCornerExclusionPx) &&
                        localY <= removeCornerExclusionPx
                }

                fun findSwapTarget(center: Offset, fromIdx: Int, count: Int): Int {
                    val padX = tileWidthPx * 0.14f
                    val padY = tileHeightPx * 0.14f
                    for (idx in 0 until count) {
                        if (idx == fromIdx) continue
                        val left = slotX(idx)
                        val top = slotY(idx)
                        if (center.x in (left + padX)..(left + tileWidthPx - padX) &&
                            center.y in (top + padY)..(top + tileHeightPx - padY)
                        ) {
                            return idx
                        }
                    }
                    return -1
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(gridHeightDp)
                        .pointerInput(colStridePx, rowStridePx, tileWidthPx, tileHeightPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val snapshot = latestLiveTiles
                                val hitIdx = hitTestSlot(down.position, snapshot.size)
                                if (hitIdx !in snapshot.indices || snapshot.size <= 1) return@awaitEachGesture

                                val reorderActive = latestIsReorderMode
                                if (reorderActive && isInsideRemoveCorner(down.position, hitIdx)) {
                                    // Let the top-right remove (X) button handle taps
                                    return@awaitEachGesture
                                }

                                val activeChange = if (reorderActive) {
                                    awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                        change.consume()
                                    }
                                } else {
                                    awaitLongPressOrCancellation(down.id)
                                } ?: return@awaitEachGesture

                                val liveNow = latestLiveTiles
                                val startIdx = hitTestSlot(down.position, liveNow.size)
                                if (startIdx !in liveNow.indices) return@awaitEachGesture

                                val targetTile = liveNow[startIdx]
                                val grabOffset = Offset(
                                    x = down.position.x - slotX(startIdx),
                                    y = down.position.y - slotY(startIdx),
                                )
                                if (!latestIsReorderMode) {
                                    isReorderMode = true
                                }
                                selectedSwapTileId = null
                                draggedTileId = targetTile
                                dragTopLeftPx = Offset(
                                    x = activeChange.position.x - grabOffset.x,
                                    y = activeChange.position.y - grabOffset.y,
                                )
                                hapticEngine?.performConfirm(view)

                                try {
                                    drag(activeChange.id) { change ->
                                        val delta = change.positionChange()
                                        if (delta != Offset.Zero) {
                                            change.consume()
                                        }
                                        val maxDragX = colStridePx + tileWidthPx * 0.12f
                                        val maxDragY = (rowCount * rowStridePx - tileHeightPx + tileHeightPx * 0.18f).coerceAtLeast(0f)
                                        val nextTopLeft = Offset(
                                            x = (change.position.x - grabOffset.x).coerceIn(-tileWidthPx * 0.12f, maxDragX),
                                            y = (change.position.y - grabOffset.y).coerceIn(-tileHeightPx * 0.14f, maxDragY),
                                        )
                                        dragTopLeftPx = nextTopLeft
                                        val center = Offset(
                                            x = nextTopLeft.x + tileWidthPx * 0.5f,
                                            y = nextTopLeft.y + tileHeightPx * 0.5f,
                                        )
                                        val currentList = latestLiveTiles
                                        val fromIdx = currentList.indexOf(targetTile)
                                        if (fromIdx >= 0) {
                                            val toIdx = findSwapTarget(center, fromIdx, currentList.size)
                                            if (toIdx >= 0) {
                                                moveTileIndex(fromIdx, toIdx)
                                            }
                                        }
                                    }
                                } finally {
                                    val committed = latestLiveTiles
                                    draggedTileId = null
                                    dragTopLeftPx = Offset.Zero
                                    commitOrder(committed)
                                }
                            }
                        },
                ) {
                    liveTiles.forEachIndexed { slotIndex, tileId ->
                        key(tileId) {
                            val isBeingDragged = draggedTileId == tileId
                            val targetX = slotX(slotIndex)
                            val targetY = slotY(slotIndex)
                            val animX by animateFloatAsState(
                                targetValue = targetX,
                                animationSpec = spring(
                                    dampingRatio = 0.86f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                label = "quick_tile_x_${tileId.name}",
                            )
                            val animY by animateFloatAsState(
                                targetValue = targetY,
                                animationSpec = spring(
                                    dampingRatio = 0.86f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                label = "quick_tile_y_${tileId.name}",
                            )
                            val dragScale by animateFloatAsState(
                                targetValue = if (isBeingDragged) 1.035f else 1f,
                                animationSpec = spring(
                                    dampingRatio = 0.82f,
                                    stiffness = Spring.StiffnessMedium,
                                ),
                                label = "quick_tile_scale_${tileId.name}",
                            )

                            val isTileLocked = isVpnActive && !tileId.liveEditableWhenConnected
                            val showLiveBadge = isVpnActive && tileId.liveEditableWhenConnected

                            val useSmoothReorderAnim = isReorderMode || draggedTileId != null
                            Box(
                                modifier = Modifier
                                    .width(tileWidthDp)
                                    .height(QUICK_TILE_HEIGHT)
                                    .zIndex(if (isBeingDragged) 20f else 0f)
                                    .graphicsLayer {
                                        translationX = when {
                                            isBeingDragged -> dragTopLeftPx.x
                                            useSmoothReorderAnim -> animX
                                            else -> targetX
                                        }
                                        translationY = when {
                                            isBeingDragged -> dragTopLeftPx.y
                                            useSmoothReorderAnim -> animY
                                            else -> targetY
                                        }
                                        scaleX = dragScale
                                        scaleY = dragScale
                                        shadowElevation = if (isBeingDragged) 20f else 0f
                                    },
                            ) {
                                if (isReorderMode) {
                                    val isSelectedForSwap = selectedSwapTileId == tileId || isBeingDragged
                                    EditableQuickTileCard(
                                        tileId = tileId,
                                        positionNumber = slotIndex + 1,
                                        isSelected = isSelectedForSwap,
                                        showRemoveButton = !isBeingDragged,
                                        onTap = {
                                            if (draggedTileId != null) return@EditableQuickTileCard
                                            val prev = selectedSwapTileId
                                            if (prev == null) {
                                                hapticEngine?.performSegmentTick(view)
                                                selectedSwapTileId = tileId
                                            } else if (prev == tileId) {
                                                hapticEngine?.performSegmentTick(view)
                                                selectedSwapTileId = null
                                            } else {
                                                val fromIdx = liveTiles.indexOf(prev)
                                                val toIdx = liveTiles.indexOf(tileId)
                                                if (fromIdx >= 0 && toIdx >= 0) {
                                                    val mutable = liveTiles.toMutableList()
                                                    mutable[fromIdx] = tileId
                                                    mutable[toIdx] = prev
                                                    liveTiles = mutable
                                                    commitOrder(mutable)
                                                    hapticEngine?.performConfirm(view)
                                                }
                                                selectedSwapTileId = null
                                            }
                                        },
                                        onRemove = {
                                            hapticEngine?.performDestructiveAction(view)
                                            selectedSwapTileId = null
                                            onRemoveQuickTile(tileId)
                                        },
                                    )
                                } else {
                                    RenderQuickTile(
                                        tileId = tileId,
                                        settings = settings,
                                        isRootAvailable = isRootAvailable,
                                        isLocked = isTileLocked,
                                        showLiveBadge = showLiveBadge,
                                        onLockedAttempt = onLockedAttempt,
                                        onSelectSlidingTunnel = onSelectSlidingTunnel,
                                        onSelectBypassMethod = onSelectBypassMethod,
                                        onApplyPreset = onApplyPreset,
                                        onSelectDnsMode = onSelectDnsMode,
                                        onSelectDnsEntry = onSelectDnsEntry,
                                        onSelectBypassRegion = onSelectBypassRegion,
                                        onToggleAutoFailover = onToggleAutoFailover,
                                        onToggleRootMode = onToggleRootMode,
                                        onToggleStallWatchdog = onToggleStallWatchdog,
                                        onSelectMtu = onSelectMtu,
                                        onToggleSmartRf = onToggleSmartRf,
                                        onToggleAutoSwitchPreset = onToggleAutoSwitchPreset,
                                        onToggleHaptics = onToggleHaptics,
                                        onOpenPresetsSettings = onOpenPresetsSettings,
                                        onOpenBypassSettings = onOpenBypassSettings,
                                        onOpenDnsSettings = onOpenDnsSettings,
                                        onOpenTunnelingSettings = onOpenTunnelingSettings,
                                        onOpenManualOverrides = onOpenManualOverrides,
                                        onOpenLogs = onOpenLogs,
                                        onOpenHotspotSettings = onOpenHotspotSettings,
                                        onOpenServerRoutingSettings = onOpenServerRoutingSettings,
                                        onOpenRootSettings = onOpenRootSettings,
                                        onOpenAppearanceSettings = onOpenAppearanceSettings,
                                        onOpenAdditionalSettings = onOpenAdditionalSettings,
                                        onToggleHotspotSharing = onToggleHotspotSharing,
                                        onToggleHotspotTtl = onToggleHotspotTtl,
                                        onToggleWifiRepeater = onToggleWifiRepeater,
                                        onToggleKillSwitch = onToggleKillSwitch,
                                        onToggleKeepAlive = onToggleKeepAlive,
                                        onToggleSpeedGraph = onToggleSpeedGraph,
                                        onSelectAutoServerQuick = onSelectAutoServerQuick,
                                        onToggleIpv6 = onToggleIpv6,
                                        onSelectWeatherMode = onSelectWeatherMode,
                                        onToggleSolarGlass = onToggleSolarGlass,
                                    )
                                }
                            }
                        }
                    }

                    if (showAddSlot) {
                        val addIdx = liveTiles.size
                        Box(
                            modifier = Modifier
                                .width(tileWidthDp)
                                .height(QUICK_TILE_HEIGHT)
                                .graphicsLayer {
                                    translationX = slotX(addIdx)
                                    translationY = slotY(addIdx)
                                },
                        ) {
                            QuickAddPlaceholderTile(
                                availableCount = availableToAddCount,
                                onClick = {
                                    isReorderMode = false
                                    showCustomizer = true
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            if (!isReorderMode && availableToAddCount > 0 && (liveTiles.size % 2 == 0)) {
                QuickAddPlaceholderBanner(
                    availableCount = availableToAddCount,
                    onClick = {
                        isReorderMode = false
                        showCustomizer = true
                    },
                )
            }
        }
    }

    if (showCustomizer) {
        HomeCustomizeSheet(
            activeTiles = visibleTiles,
            isRootAvailable = isRootAvailable,
            hapticEngine = hapticEngine,
            onAddTile = onAddQuickTile,
            onRemoveTile = onRemoveQuickTile,
            onMoveTile = onMoveQuickTile,
            onResetDefaults = onResetQuickTiles,
            onVerifyRootAccess = onVerifyRootAccess,
            onDismiss = { showCustomizer = false },
        )
    }
}

/**
 * Uniform-height, collision-free tile card used exclusively during Edit/Reorder mode so the
 * remove (X) button and drag handle sit in a dedicated header row with zero overlap.
 */
@Composable
private fun EditableQuickTileCard(
    tileId: HomeQuickTileId,
    positionNumber: Int,
    isSelected: Boolean,
    onTap: () -> Unit,
    onRemove: () -> Unit,
    showRemoveButton: Boolean = true,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(if (isSelected) 1.8.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onTap)
            .testTag("home_quick_tile_edit_${tileId.name}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = null,
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "#$positionNumber",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                if (showRemoveButton) {
                    Box(
                        modifier = Modifier.height(34.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.testTag("home_quick_tile_remove_inline_${tileId.name}"),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = tr("Убрать плитку", "Remove tile"),
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = tileId.localizedTitle(),
                style = MaterialTheme.typography.titleSmall,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal data class QuickSheetOption(
    val key: String,
    val title: String,
    val subtitle: String? = null,
    val monospaceSubtitle: Boolean = false,
    val selected: Boolean = false,
    val badge: String? = null,
    val testTag: String? = null,
    val onClick: () -> Unit,
)

/**
 * Full-screen bottom-anchored modal picker sheet immune to bottom NavigationBar, system gesture bar,
 * and floating button overlap across screen sizes and scroll positions.
 */
@Composable
internal fun QuickOptionPickerDialog(
    title: String,
    subtitle: String? = null,
    options: List<QuickSheetOption>,
    secondarySectionTitle: String? = null,
    secondaryOptions: List<QuickSheetOption> = emptyList(),
    enableSearch: Boolean = false,
    footerActionLabel: String? = null,
    footerActionTestTag: String? = null,
    onFooterAction: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val q = searchQuery.trim().lowercase()
    val filteredPrimary = remember(options, q) {
        if (q.isEmpty()) options else options.filter {
            it.title.lowercase().contains(q) || (it.subtitle?.lowercase()?.contains(q) == true)
        }
    }
    val filteredSecondary = remember(secondaryOptions, q) {
        if (q.isEmpty()) secondaryOptions else secondaryOptions.filter {
            it.title.lowercase().contains(q) || (it.subtitle?.lowercase()?.contains(q) == true)
        }
    }

    SafeBottomSheetDialog(
        onDismiss = onDismiss,
        maxHeightFraction = 0.85f,
        containerTestTag = "quick_option_picker_sheet",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("quick_picker_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_cd),
                    )
                }
            }

            if (enableSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(tr("Поиск…", "Search…")) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_picker_search_input"),
                )
            }

            // weight(1f, fill = false) guarantees header and pinned footer remain visible above navigation bars.
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filteredPrimary, key = { it.key }) { item ->
                    QuickOptionRowCard(
                        item = item,
                        onClick = {
                            onDismiss()
                            item.onClick()
                        },
                    )
                }

                if (!secondarySectionTitle.isNullOrBlank() && filteredSecondary.isNotEmpty()) {
                    item(key = "secondary_header") {
                        Column {
                            Spacer(modifier = Modifier.height(4.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = secondarySectionTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    items(filteredSecondary, key = { it.key }) { item ->
                        QuickOptionRowCard(
                            item = item,
                            onClick = {
                                onDismiss()
                                item.onClick()
                            },
                        )
                    }
                }
            }

            if (!footerActionLabel.isNullOrBlank() && onFooterAction != null) {
                Spacer(modifier = Modifier.height(2.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onFooterAction()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .heightIn(min = 50.dp)
                        .let { m -> if (footerActionTestTag != null) m.testTag(footerActionTestTag) else m },
                ) {
                    Text(
                        text = footerActionLabel,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun QuickOptionRowCard(
    item: QuickSheetOption,
    onClick: () -> Unit,
) {
    val rowInteraction = rememberExpressiveInteractionSource()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (item.selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (item.selected) {
            BorderStroke(1.3.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.60f))
        } else {
            BorderStroke(0.85.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .expressiveBounce(rowInteraction, pressedScale = 0.985f)
            .let { m -> if (item.testTag != null) m.testTag(item.testTag) else m }
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StandardSelectionTick(
                selected = item.selected,
                contentDescription = if (item.selected) tr("Выбрано", "Selected") else null,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (item.selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!item.badge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (item.selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                        ) {
                            Text(
                                text = item.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        style = if (item.monospaceSubtitle) {
                            MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                        } else {
                            MaterialTheme.typography.labelSmall
                        },
                        color = if (item.selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
