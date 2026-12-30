package com.example.feature.root

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.localization.localizedShortTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.domain.root.SafeRootRulePlanner
import com.example.feature.onboarding.tourAnchor
import com.example.feature.shared.FptnUiState
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RootSettingsScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    onVerifyRootLive: () -> Unit,
    onToggleRootMode: (Boolean) -> Unit,
    onToggleAdaptiveBoost: (Boolean) -> Unit,
    onToggleSecondaryVpnChaining: (Boolean) -> Unit,
    onToggleDnsRedirect: (Boolean) -> Unit,
    onToggleGlobalTtl: (Boolean) -> Unit,
    onUpdateGlobalTtlValue: (Int) -> Unit,
    onUpdateTunInterfaceName: (String) -> Unit,
    onOpenHotspot: () -> Unit,
    onOpenAdAway: () -> Unit = {},
    onCleanupRulesNow: () -> Unit,
    onDismissHint: (String) -> Unit = {},
    onSkipAllHints: () -> Unit = {},
    onNavigateBack: () -> Unit,
) {
    val view = LocalView.current
    val currentTunName = SafeRootRulePlanner.sanitizeTunName(uiState.settings.rootTunInterfaceName)
    var customTunInput by remember(currentTunName) { mutableStateOf(currentTunName) }
    val isPersistentAlive by RootShellManager.isPersistentSessionAlive.collectAsStateWithLifecycle()
    var detectedSecondaryVpns by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(uiState.isRootAvailable, uiState.areRootRulesActive, currentTunName) {
        if (uiState.isRootAvailable) {
            detectedSecondaryVpns = withContext(Dispatchers.IO) {
                RootShellManager.detectSecondaryVpnInterfacesNow(currentTunName)
            }
        } else {
            detectedSecondaryVpns = emptyList()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_root_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("root_back_button"),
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Persistent Root session & chaining status card (strict M3 contrast pairing)
                val rootReady = isPersistentAlive || uiState.isRootAvailable
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    border = if (rootReady) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f))
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f))
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (rootReady) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (rootReady) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier.size(40.dp),
                            ) {
                                androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Security,
                                        contentDescription = null,
                                        tint = if (rootReady) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isPersistentAlive -> tr("Root активен", "Root active")
                                        uiState.isRootAvailable -> tr("Root-доступ выдан", "Root access granted")
                                        else -> tr("Root-доступ не получен", "Root access not granted")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (rootReady) {
                                        tr(
                                            "Права su подтверждены",
                                            "su access verified",
                                        )
                                    } else {
                                        uiState.rootProbeDetail.ifBlank {
                                            tr("Выдайте права su в Magisk, KernelSU или APatch", "Grant su access in Magisk, KernelSU, or APatch")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        val chainStatus = if (detectedSecondaryVpns.isNotEmpty()) {
                            tr(
                                "Второй VPN: ${detectedSecondaryVpns.joinToString(", ")}",
                                "Secondary VPN: ${detectedSecondaryVpns.joinToString(", ")}",
                            )
                        } else {
                            tr(
                                "Интерфейс: $currentTunName • Таблицы: ${SafeRootRulePlanner.ROUTING_TABLE_ID} / ${SafeRootRulePlanner.PHYSICAL_BYPASS_TABLE_ID}",
                                "Interface: $currentTunName • Tables: ${SafeRootRulePlanner.ROUTING_TABLE_ID} / ${SafeRootRulePlanner.PHYSICAL_BYPASS_TABLE_ID}",
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = chainStatus,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                        if (!rootReady) {
                            Button(
                                enabled = !uiState.isRootActionBusy,
                                onClick = {
                                    if (!uiState.isRootActionBusy) {
                                        hapticEngine.performConfirm(view)
                                        onVerifyRootLive()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("root_verify_now_button"),
                            ) {
                                if (uiState.isRootActionBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(Icons.Rounded.Security, contentDescription = null)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (uiState.isRootActionBusy) {
                                        tr("Запрос прав Root…", "Requesting Root access…")
                                    } else {
                                        tr("Запросить права Root", "Request Root access")
                                    },
                                )
                            }
                        } else {
                            FilledTonalButton(
                                enabled = !uiState.isRootActionBusy,
                                onClick = {
                                    if (!uiState.isRootActionBusy) {
                                        hapticEngine.performSegmentTick(view)
                                        onVerifyRootLive()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("root_verify_now_button"),
                            ) {
                                if (uiState.isRootActionBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(Icons.Rounded.Security, contentDescription = null)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (uiState.isRootActionBusy) {
                                        tr("Проверка прав Root…", "Checking Root access…")
                                    } else {
                                        tr("Проверить права Root", "Verify Root access")
                                    },
                                )
                            }
                        }
                    }
                }

                // Core Root toggles
                SettingsCardGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tourAnchor("root_stealth_card")
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Root-режим", "Root mode"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "Туннель через ядерный интерфейс $currentTunName без системного VPN-профиля",
                                    "Tunnel via kernel interface $currentTunName without Android VpnService",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = uiState.settings.useRootMode,
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleRootMode(it)
                            },
                            modifier = Modifier.testTag("root_mode_switch"),
                        )
                    }

                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tourAnchor("root_chaining_card")
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "Цепочка VPN поверх Root",
                                    "Chain another VPN over Root",
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "Совместная работа с WireGuard, v2rayNG, Hiddify, Clash и другими VPN",
                                    "Run WireGuard, v2rayNG, Hiddify, Clash, or other VPNs alongside FPTN",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = uiState.settings.allowSecondaryVpnChaining,
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleSecondaryVpnChaining(it)
                            },
                            modifier = Modifier.testTag("root_vpn_chaining_switch"),
                        )
                    }

                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "DNS-перенаправление (iptables)",
                                    "DNS redirection (iptables)",
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tr(
                                    "Направляет системные DNS-запросы (порт 53) в DNS туннеля",
                                    "Routes system port-53 DNS queries through tunnel DNS",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = uiState.settings.rootDnsRedirectEnabled,
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleDnsRedirect(it)
                            },
                            modifier = Modifier.testTag("root_dns_redirect_switch"),
                        )
                    }

                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "Ускорение интерфейса TUN",
                                    "TUN interface boost",
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val boostTierLabel = uiState.rootBoostTier.localizedShortTitle()
                            val boostStatus = if (uiState.settings.rootAdaptiveBoostEnabled) {
                                tr("Режим: $boostTierLabel. ", "Tier: $boostTierLabel. ")
                            } else {
                                ""
                            }
                            Text(
                                text = boostStatus + tr(
                                    "Повышает приоритет и буфер $currentTunName с контролем нагрузки",
                                    "Raises $currentTunName worker priority and queue with load control",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = uiState.settings.rootAdaptiveBoostEnabled,
                            onCheckedChange = {
                                hapticEngine.performToggle(view, it)
                                onToggleAdaptiveBoost(it)
                            },
                            modifier = Modifier.testTag("root_adaptive_boost_switch"),
                        )
                    }
                }

                // Global Root TTL / Hop Limit management card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Управление TTL (IPv4 / IPv6)", "TTL Management (IPv4 / IPv6)"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = tr(
                                        "Фиксирует исходящий TTL/HL через iptables mangle для обхода ограничений тарифа и раздачи.",
                                        "Fixes outbound TTL/Hop Limit via iptables mangle to bypass carrier tethering limits.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = uiState.settings.rootGlobalTtlEnabled,
                                onCheckedChange = {
                                    hapticEngine.performToggle(view, it)
                                    onToggleGlobalTtl(it)
                                },
                                modifier = Modifier.testTag("root_global_ttl_switch"),
                            )
                        }

                        if (uiState.settings.rootGlobalTtlEnabled) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(64, 65, 128).forEach { ttl ->
                                    val selected = uiState.settings.rootGlobalTtlValue == ttl
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            hapticEngine.performSegmentTick(view)
                                            onUpdateGlobalTtlValue(ttl)
                                        },
                                        label = {
                                            Text(
                                                text = "TTL $ttl",
                                                fontFamily = JetBrainsMonoFamily,
                                            )
                                        },
                                        modifier = Modifier.testTag("root_ttl_preset_$ttl"),
                                    )
                                }
                            }
                        }
                    }
                }

                // Direct shortcut to Root VPN Hotspot
                FilledTonalButton(
                    onClick = {
                        hapticEngine.performNavigationClick(view)
                        onOpenHotspot()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("root_open_hotspot_button"),
                ) {
                    Icon(Icons.Rounded.WifiTethering, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(tr("Раздача VPN по Wi-Fi и USB", "VPN Hotspot (Wi-Fi & USB)"))
                }

                // Direct shortcut to unified AdAway Ad-Blocker (VPN + Root hosts)
                FilledTonalButton(
                    onClick = {
                        hapticEngine.performNavigationClick(view)
                        onOpenAdAway()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("root_open_adaway_button"),
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(tr("Блокировщик рекламы (AdAway)", "Ad-Blocker (AdAway)"))
                }

                // Custom kernel TUN interface name selector (neutral presets)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.SettingsEthernet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = tr("Интерфейс TUN", "TUN interface"),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = tr(
                                "Имя виртуального сетевого интерфейса (2–12 символов)",
                                "Virtual network interface name (2–12 chars)",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SafeRootRulePlanner.PRESET_TUN_NAMES.forEach { presetName ->
                                val selected = currentTunName == presetName
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        customTunInput = presetName
                                        onUpdateTunInterfaceName(presetName)
                                    },
                                    label = {
                                        Text(
                                            text = presetName,
                                            fontFamily = JetBrainsMonoFamily,
                                        )
                                    },
                                    modifier = Modifier.testTag("root_tun_preset_$presetName"),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customTunInput,
                                onValueChange = { customTunInput = it.lowercase().take(12) },
                                label = { Text(tr("Своё имя (например, eth_local0)", "Custom name (e.g. eth_local0)")) },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("root_tun_custom_input"),
                            )
                            FilledTonalButton(
                                onClick = {
                                    hapticEngine.performConfirm(view)
                                    val sanitized = SafeRootRulePlanner.sanitizeTunName(customTunInput)
                                    customTunInput = sanitized
                                    onUpdateTunInterfaceName(sanitized)
                                },
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("root_tun_save_button"),
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = tr("Сохранить", "Save"))
                            }
                        }
                    }
                }

                // Chain status & rules cleanup
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val statusText = if (uiState.areRootRulesActive) {
                            tr("Активны ($currentTunName)", "Active ($currentTunName)")
                        } else {
                            tr("Не установлены", "Not installed")
                        }
                        Text(
                            text = tr("Правила iptables: $statusText", "iptables rules: $statusText"),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                            color = if (uiState.areRootRulesActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )

                        FilledTonalButton(
                            enabled = !uiState.isRootActionBusy,
                            onClick = {
                                if (!uiState.isRootActionBusy) {
                                    hapticEngine.performDestructiveAction(view)
                                    onCleanupRulesNow()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("root_cleanup_now_button"),
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (uiState.isRootActionBusy) {
                                    tr("Очистка…", "Cleaning up…")
                                } else {
                                    tr("Сбросить правила iptables", "Reset iptables rules")
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(96.dp))
            }
        }
    }
}
