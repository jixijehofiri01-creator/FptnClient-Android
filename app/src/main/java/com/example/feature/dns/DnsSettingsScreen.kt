package com.example.feature.dns

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.DnsCategory
import com.example.domain.model.DnsMode
import com.example.domain.model.ManualOverrideKey
import com.example.domain.model.SavedDnsEntry
import com.example.domain.model.VpnSettings
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedBannerTone
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedCard
import com.example.core.ui.components.UnifiedInfoBanner
import com.example.core.ui.localization.localizedDescription
import com.example.core.ui.localization.localizedSubtitle
import com.example.core.ui.localization.localizedTitle
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.feature.home.PingBadge
import com.example.feature.onboarding.tourAnchor
import com.example.feature.shared.FptnUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DnsSettingsScreen(
    uiState: FptnUiState,
    hapticEngine: HapticEngine,
    onSelectDnsMode: (DnsMode) -> Unit,
    onSelectDnsEntry: (SavedDnsEntry) -> Unit,
    onAddCustomDnsEntry: (title: String, urlOrHost: String) -> Unit,
    onDeleteDnsEntry: (String) -> Unit,
    onRestoreDefaultDns: () -> Unit,
    onPingSmartDns: (autoPickFastest: Boolean) -> Unit,
    onSaveIpv4Dns: (primary: String, secondary: String) -> Unit,
    onResetDnsOverride: () -> Unit = {},
    onDismissHint: (String) -> Unit = {},
    onSkipAllHints: () -> Unit = {},
    onNavigateBack: () -> Unit,
) {
    val view = LocalView.current
    val settings = uiState.settings

    var selectedCategory by remember { mutableStateOf<DnsCategory?>(null) }
    var showAddForm by remember { mutableStateOf(false) }
    var newDnsTitle by remember { mutableStateOf("") }
    var newDnsUrl by remember { mutableStateOf("") }

    var dnsPrimaryInput by remember(settings.dnsPrimary) { mutableStateOf(settings.dnsPrimary) }
    var dnsSecondaryInput by remember(settings.dnsSecondary) { mutableStateOf(settings.dnsSecondary) }

    val visibleEntries = remember(settings.savedDnsEntries, selectedCategory) {
        if (selectedCategory == null) {
            settings.savedDnsEntries
        } else {
            settings.savedDnsEntries.filter { it.category == selectedCategory }
        }
    }

    val groupedEntries = remember(visibleEntries) {
        DnsCategory.entries.mapNotNull { cat ->
            val list = visibleEntries.filter { it.category == cat }
            if (list.isEmpty()) null else cat to list
        }
    }

    val missingDefaultsCount = remember(settings.savedDnsEntries) {
        val urls = settings.savedDnsEntries.map { it.urlOrHost.lowercase() }.toSet()
        VpnSettings.DEFAULT_DNS_ENTRIES.count { it.urlOrHost.lowercase() !in urls }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_dns_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("dns_back_button"),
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = 20.dp)
                .testTag("dns_lazy_list"),
            contentPadding = PaddingValues(top = 4.dp, bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }

            item(key = "dns_hint_banner") {
                com.example.core.ui.components.DismissibleHintBanner(
                    hintId = "dns_intro",
                    title = tr("Зачем нужен свой DNS?", "What is custom DNS for?"),
                    body = tr(
                        "DNS переводит названия сайтов в IP-адреса. В каталоге 29 проверенных DoH/IPv4 серверов: выберите AdGuard для блокировки рекламы или оставьте «Авто» для максимальной совместимости.",
                        "DNS translates site names into IPs. Pick from 29 curated DoH/IPv4 resolvers (e.g. AdGuard for ad blocking) or keep Auto for best compatibility.",
                    ),
                    recommendationBadge = tr("Можно настроить под себя", "Safe to customize"),
                    settings = uiState.settings,
                    hapticEngine = hapticEngine,
                    onDismissHint = onDismissHint,
                    onSkipAllHints = onSkipAllHints,
                    modifier = Modifier.widthIn(max = 600.dp),
                )
            }

            // Live Active DNS Status Summary Card
            item(key = "dns_active_status_card") {
                val activeEndpoint = when (settings.dnsMode) {
                    DnsMode.AUTO_VPN -> tr("Серверный DNS FPTN (авто)", "FPTN Server DNS (Auto)")
                    DnsMode.SMART_DNS_DOH -> settings.customDnsUrl.ifBlank { "https://dns.google/dns-query" }
                    DnsMode.ADBLOCK_DNS -> "AdGuard DNS • 94.140.14.14 / 94.140.15.15"
                    DnsMode.CUSTOM_IPV4 -> "${settings.dnsPrimary.ifBlank { "1.1.1.1" }} / ${settings.dnsSecondary.ifBlank { "8.8.8.8" }}"
                }
                val activeBadge = when (settings.dnsMode) {
                    DnsMode.AUTO_VPN -> tr("Авто", "Auto")
                    DnsMode.SMART_DNS_DOH -> tr("DoH шифрование", "Encrypted DoH")
                    DnsMode.ADBLOCK_DNS -> tr("Блок рекламы", "AdBlock")
                    DnsMode.CUSTOM_IPV4 -> "IPv4"
                }
                UnifiedInfoBanner(
                    icon = if (settings.dnsMode == DnsMode.ADBLOCK_DNS) Icons.Rounded.Shield else Icons.Rounded.Dns,
                    title = settings.dnsMode.localizedTitle(),
                    subtitle = tr("Активный DNS", "Active DNS"),
                    monoDetail = activeEndpoint,
                    badge = activeBadge,
                    tone = UnifiedBannerTone.INFO,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .testTag("dns_active_status_card"),
                )
            }

            // Section 1: Mutually-exclusive DNS mode selector (eliminates Smart DNS + AdBlock conflict!)
            item {
                Column(
                    modifier = Modifier.widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tr("Режим DNS внутри VPN", "In-tunnel DNS mode"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = tr(
                            "Одновременно активен только один режим - никаких конфликтов между своим DNS, блокировкой рекламы и ручным IPv4.",
                            "Only one mode is active at a time - avoiding conflicts between custom DNS, ad blocking, and manual IPv4.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SettingsCardGroup(modifier = Modifier.tourAnchor("dns_mode_card")) {
                        DnsMode.entries.forEachIndexed { idx, mode ->
                            val selected = settings.dnsMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dns_mode_${mode.name}")
                                    .clickable {
                                        hapticEngine.performToggle(view, enabled = true)
                                        onSelectDnsMode(mode)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        hapticEngine.performToggle(view, enabled = true)
                                        onSelectDnsMode(mode)
                                    },
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = mode.localizedTitle(),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    Text(
                                        text = mode.localizedSubtitle(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (idx < DnsMode.entries.lastIndex) SettingsDivider()
                        }
                    }
                }
            }

            if (ManualOverrideKey.DNS in settings.manualOverrides) {
                item {
                    UnifiedCard(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.56f),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .testTag("dns_forced_banner"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("DNS зафиксирован вручную", "DNS manually locked"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                                Text(
                                    text = tr(
                                        "Пресеты и переподключения его не сбросят",
                                        "Network presets and reconnects will not override it",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                                )
                            }
                            UnifiedActionButton(
                                label = tr("Авто", "Auto"),
                                icon = Icons.Rounded.LockOpen,
                                style = UnifiedButtonStyle.TONAL,
                                testTag = "dns_reset_override_button",
                                onClick = {
                                    hapticEngine.performToggle(view, enabled = false)
                                    onResetDnsOverride()
                                },
                            )
                        }
                    }
                }
            }

            // Section 2A: Smart DNS Catalog (only when SMART_DNS_DOH is selected)
            if (settings.dnsMode == DnsMode.SMART_DNS_DOH) {
                item {
                    UnifiedCard(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .tourAnchor("dns_catalog_card"),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("Как выбрать свой DNS?", "How to pick a custom DNS?"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = tr(
                                "Специальные DoH-резолверы внутри туннеля для стабильного доступа к зарубежным сервисам и ресурсам без потери скорости на обычных сайтах. Международные адреса (без .ru) реже попадают под локальные сбои маршрутизации.",
                                "Specialized DoH resolvers inside the tunnel for reliable access to international services without slowing down regular traffic. Non-.ru endpoints are less affected by local routing issues.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            UnifiedActionButton(
                                label = if (uiState.isPingingDns) tr("Проверка…", "Testing…") else tr("Найти быстрейший", "Find fastest"),
                                icon = Icons.Rounded.Bolt,
                                style = UnifiedButtonStyle.PRIMARY,
                                loading = uiState.isPingingDns,
                                testTag = "dns_find_fastest_button",
                                onClick = {
                                    hapticEngine.performSuccess(view)
                                    onPingSmartDns(true)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            UnifiedActionButton(
                                label = tr("Свой", "Add"),
                                icon = Icons.Rounded.Add,
                                style = UnifiedButtonStyle.TONAL,
                                testTag = "dns_toggle_add_form_button",
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    showAddForm = !showAddForm
                                },
                            )
                        }
                    }
                }

                // Inline Add Custom DNS Form
                item {
                    AnimatedVisibility(visible = showAddForm) {
                        UnifiedCard(
                            modifier = Modifier.widthIn(max = 600.dp),
                        ) {
                            Text(
                                text = tr(
                                    "Добавить свой DNS (DoH / DoT / IPv4)",
                                    "Add custom DNS (DoH / DoT / IPv4)",
                                ),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            OutlinedTextField(
                                value = newDnsTitle,
                                onValueChange = { newDnsTitle = it },
                                label = { Text(tr("Название (необязательно)", "Name (optional)")) },
                                placeholder = { Text(tr("Мой DNS", "My DNS")) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dns_custom_title_input"),
                            )
                            OutlinedTextField(
                                value = newDnsUrl,
                                onValueChange = { newDnsUrl = it },
                                label = { Text(tr("DoH URL, DoT домен или IPv4", "DoH URL, DoT host, or IPv4")) },
                                placeholder = { Text("https://magicinfo.art/dns-query") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("dns_custom_url_input"),
                            )
                            UnifiedActionButton(
                                label = tr("Сохранить и выбрать", "Save & select"),
                                style = UnifiedButtonStyle.PRIMARY,
                                enabled = newDnsUrl.isNotBlank(),
                                testTag = "dns_custom_add_submit",
                                onClick = {
                                    hapticEngine.performSuccess(view)
                                    onAddCustomDnsEntry(newDnsTitle, newDnsUrl)
                                    newDnsTitle = ""
                                    newDnsUrl = ""
                                    showAddForm = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Category filter chips
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                selectedCategory = null
                            },
                            label = { Text(tr("Все (${settings.savedDnsEntries.size})", "All (${settings.savedDnsEntries.size})")) },
                            modifier = Modifier.testTag("dns_cat_all"),
                        )
                        DnsCategory.entries.forEach { cat ->
                            val count = settings.savedDnsEntries.count { it.category == cat }
                            if (count > 0) {
                                val shortLabel = when (cat) {
                                    DnsCategory.INTERNATIONAL_SMART -> tr("Международные ($count)", "Global ($count)")
                                    DnsCategory.RU_ZONE_SMART -> tr("Зона .ru ($count)", ".ru zone ($count)")
                                    DnsCategory.PUBLIC_RESERVE -> tr("Базовые ($count)", "Public ($count)")
                                    DnsCategory.CUSTOM -> tr("Свои ($count)", "Custom ($count)")
                                }
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = {
                                        hapticEngine.performNavigationClick(view)
                                        selectedCategory = cat
                                    },
                                    label = { Text(shortLabel) },
                                    modifier = Modifier.testTag("dns_cat_${cat.name}"),
                                )
                            }
                        }
                    }
                }

                // Grouped Smart DNS cards
                groupedEntries.forEach { (category, entries) ->
                    item(key = "header_${category.name}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 600.dp)
                                .padding(top = 4.dp),
                        ) {
                            Text(
                                text = category.localizedTitle(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = category.localizedDescription(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    items(entries, key = { it.id }) { entry ->
                        val isSelected = settings.customDnsUrl.equals(entry.urlOrHost, ignoreCase = true)
                        val rtt = uiState.dnsPingResults[entry.id]
                        UnifiedCard(
                            selected = isSelected,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            onClick = {
                                hapticEngine.performToggle(view, enabled = true)
                                onSelectDnsEntry(entry)
                            },
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .testTag("dns_entry_${entry.id}"),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Dns,
                                        contentDescription = null,
                                        tint = if (isSelected) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.localizedTitle(),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = entry.urlOrHost,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val localizedSub = entry.localizedSubtitle()
                                    if (localizedSub.isNotBlank()) {
                                        Text(
                                            text = localizedSub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (rtt != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    PingBadge(pingMs = rtt)
                                }

                                IconButton(
                                    onClick = {
                                        hapticEngine.performDestructiveAction(view)
                                        onDeleteDnsEntry(entry.id)
                                    },
                                    modifier = Modifier.testTag("dns_delete_${entry.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = tr("Удалить DNS", "Delete DNS"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (missingDefaultsCount > 0) {
                    item {
                        UnifiedActionButton(
                            label = tr(
                                "Восстановить список DNS (+$missingDefaultsCount)",
                                "Restore built-in DNS list (+$missingDefaultsCount)",
                            ),
                            icon = Icons.Rounded.Restore,
                            style = UnifiedButtonStyle.OUTLINED,
                            testTag = "dns_restore_defaults_button",
                            onClick = {
                                hapticEngine.performSuccess(view)
                                onRestoreDefaultDns()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 600.dp),
                        )
                    }
                }
            }

            // Section 2B: Manual IPv4 DNS (only when CUSTOM_IPV4 is selected - never conflicting with DoH)
            if (settings.dnsMode == DnsMode.CUSTOM_IPV4) {
                item {
                    UnifiedCard(
                        contentPadding = PaddingValues(18.dp),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .tourAnchor("dns_catalog_card"),
                    ) {
                        Text(
                            text = tr("Классический IPv4 DNS", "Classic IPv4 DNS"),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = tr(
                                "Передаётся напрямую в системный TUN-интерфейс (без локального DoH-прокси).",
                                "Passed directly to the TUN interface (without local DoH proxy).",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                Triple("Cloudflare", "1.1.1.1", "1.0.0.1"),
                                Triple("Google", "8.8.8.8", "8.8.4.4"),
                                Triple("Quad9", "9.9.9.9", "149.112.112.112"),
                                Triple("AdGuard", "94.140.14.14", "94.140.15.15"),
                            ).forEach { (label, primary, secondary) ->
                                val isCurrent = dnsPrimaryInput.trim() == primary
                                FilterChip(
                                    selected = isCurrent,
                                    onClick = {
                                        hapticEngine.performSegmentTick(view)
                                        dnsPrimaryInput = primary
                                        dnsSecondaryInput = secondary
                                        onSaveIpv4Dns(primary, secondary)
                                    },
                                    label = {
                                        Text(
                                            text = "$label ($primary)",
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = dnsPrimaryInput,
                            onValueChange = { dnsPrimaryInput = it },
                            label = { Text(tr("Основной IPv4 DNS", "Primary IPv4 DNS")) },
                            placeholder = { Text("1.1.1.1") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dns_ipv4_primary_input"),
                        )
                        OutlinedTextField(
                            value = dnsSecondaryInput,
                            onValueChange = { dnsSecondaryInput = it },
                            label = { Text(tr("Резервный IPv4 DNS", "Secondary IPv4 DNS")) },
                            placeholder = { Text("8.8.8.8") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dns_ipv4_secondary_input"),
                        )
                        UnifiedActionButton(
                            label = tr("Сохранить IPv4 DNS", "Save IPv4 DNS"),
                            style = UnifiedButtonStyle.PRIMARY,
                            testTag = "dns_ipv4_save_button",
                            onClick = {
                                hapticEngine.performSuccess(view)
                                onSaveIpv4Dns(dnsPrimaryInput, dnsSecondaryInput)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Section 2C: Anchor fallback when AUTO_VPN or ADBLOCK_DNS is active so tutorial step highlights clearly
            if (settings.dnsMode == DnsMode.AUTO_VPN || settings.dnsMode == DnsMode.ADBLOCK_DNS) {
                item {
                    UnifiedInfoBanner(
                        icon = Icons.Rounded.Bolt,
                        title = tr(
                            "Хотите выбрать сервер из каталога (${settings.savedDnsEntries.size} DoH) или замерить пинг?",
                            "Want to pick from ${settings.savedDnsEntries.size} DoH resolvers or test latency?",
                        ),
                        subtitle = tr(
                            "Переключите режим на «Свой DNS (DoH)» - откроется полный каталог с поиском самого быстрого сервера.",
                            "Switch to Custom DNS (DoH) to browse the full catalog and benchmark the fastest resolver.",
                        ),
                        actionLabel = tr("Открыть каталог DoH DNS", "Open DoH DNS catalog"),
                        onAction = {
                            hapticEngine.performSegmentTick(view)
                            onSelectDnsMode(DnsMode.SMART_DNS_DOH)
                        },
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .tourAnchor("dns_catalog_card"),
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(64.dp)) }
        }
    }
}
