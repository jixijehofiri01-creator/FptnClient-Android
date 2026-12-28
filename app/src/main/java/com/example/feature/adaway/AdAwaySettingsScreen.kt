package com.example.feature.adaway

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.SettingsSectionHeader
import com.example.core.ui.components.SettingsToggleRow
import com.example.core.ui.effects.GlassTier
import com.example.core.ui.effects.glassBorderStroke
import com.example.core.ui.effects.glassContainerColor
import com.example.core.ui.effects.glassSurfaceEffect
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.FilterChip
import com.example.core.ui.components.SafeBottomSheetDialog
import com.example.core.clipboard.ClipboardHelper
import com.example.domain.adaway.AdAwayBlockingMode
import com.example.domain.adaway.AdAwayDnsAction
import com.example.domain.adaway.AdAwayDnsQueryEntry
import com.example.domain.adaway.AdAwayDomainCategory
import com.example.domain.adaway.AdAwayDomainClassifier
import com.example.domain.adaway.AdAwayHostsSource
import com.example.domain.adaway.AdAwayListType
import com.example.domain.adaway.AdAwayTargetMode
import com.example.domain.adaway.AdAwayUiState
import com.example.domain.adaway.AdAwayUserRule
import com.example.vpn.adaway.AdAwayTunnelDnsFilter
import com.example.vpn.adaway.RootAdAwayManager
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DnsLogFilterMode {
    ALL,
    BLOCKED,
    ALLOWED,
    SUSPECTED_AD,
}

private enum class DnsLogSortMode {
    NEWEST,
    ALPHABETICAL,
    TOP_LEVEL_DOMAIN,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdAwaySettingsScreen(
    isRootAvailable: Boolean,
    isRootActionBusy: Boolean,
    hapticEngine: HapticEngine,
    onVerifyRootLive: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val state by RootAdAwayManager.uiState.collectAsStateWithLifecycle()
    val liveSessionBlocked by AdAwayTunnelDnsFilter.sessionBlockedCount.collectAsStateWithLifecycle()
    val liveDnsQueries by AdAwayTunnelDnsFilter.recentQueries.collectAsStateWithLifecycle()

    // 0 = Sources, 1 = Lists, 2 = DNS Log, 3 = Options
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedListFilter by remember { mutableStateOf(AdAwayListType.BLOCKED) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showAddRuleDialog by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    // DNS Log search, filter, sort, and action bottom-sheet state (AdAway native parity)
    var dnsSearchQuery by remember { mutableStateOf("") }
    var dnsFilterMode by remember { mutableStateOf(DnsLogFilterMode.ALL) }
    var dnsSortMode by remember { mutableStateOf(DnsLogSortMode.NEWEST) }
    var selectedDnsEntryForSheet by remember { mutableStateOf<AdAwayDnsQueryEntry?>(null) }
    var redirectDialogDomain by remember { mutableStateOf<String?>(null) }

    val filteredDnsQueries = remember(liveDnsQueries, dnsSearchQuery, dnsFilterMode, dnsSortMode) {
        val q = dnsSearchQuery.trim().lowercase()
        val filtered = liveDnsQueries.filter { entry ->
            val matchesQuery = q.isEmpty() || entry.domain.contains(q, ignoreCase = true)
            val matchesFilter = when (dnsFilterMode) {
                DnsLogFilterMode.ALL -> true
                DnsLogFilterMode.BLOCKED -> entry.action == AdAwayDnsAction.BLOCKED
                DnsLogFilterMode.ALLOWED -> entry.action == AdAwayDnsAction.ALLOWED
                DnsLogFilterMode.SUSPECTED_AD -> AdAwayDomainClassifier.isSuspicious(entry.domain)
            }
            matchesQuery && matchesFilter
        }
        when (dnsSortMode) {
            DnsLogSortMode.NEWEST -> filtered
            DnsLogSortMode.ALPHABETICAL -> filtered.sortedBy { it.domain.lowercase() }
            DnsLogSortMode.TOP_LEVEL_DOMAIN -> filtered.sortedWith(
                compareBy<AdAwayDnsQueryEntry> { AdAwayDomainClassifier.extractRootDomain(it.domain) }
                    .thenBy { it.domain.lowercase() },
            )
        }
    }

    LaunchedEffect(Unit) {
        RootAdAwayManager.initialize(context)
    }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars,
        topBar = {
            TopAppBar(
                title = { Text(tr("Блокировщик рекламы", "Ad-Blocker (AdAway)")) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("adaway_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !state.isBusy,
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            scope.launch { RootAdAwayManager.refreshSystemStatus(context) }
                        },
                        modifier = Modifier.testTag("adaway_refresh_status_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = tr("Обновить статус", "Refresh status"),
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
                .testTag("adaway_lazy_column"),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "adaway_hero_stage") {
                Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                    AdAwayHeroStage(
                        state = state,
                        sessionBlockedCount = liveSessionBlocked,
                        isRootAvailable = isRootAvailable,
                        isRootActionBusy = isRootActionBusy,
                        onSelectMode = { mode ->
                            hapticEngine.performSegmentTick(view)
                            scope.launch { RootAdAwayManager.updateBlockingMode(context, mode) }
                        },
                        onVerifyRootLive = {
                            hapticEngine.performConfirm(view)
                            onVerifyRootLive()
                        },
                        onSyncAndApply = {
                            hapticEngine.performConfirm(view)
                            scope.launch { RootAdAwayManager.syncAndApply(context) }
                        },
                        onDisable = {
                            hapticEngine.performDestructiveAction(view)
                            scope.launch { RootAdAwayManager.disableBlocking(context) }
                        },
                    )
                }
            }

            item(key = "adaway_section_tabs") {
                val tabs = listOf(
                    0 to tr("Источники", "Sources"),
                    1 to tr("Списки", "Lists"),
                    2 to tr("DNS-лог", "DNS log"),
                    3 to tr("Опции", "Options"),
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                ) {
                    tabs.forEachIndexed { index, (tabId, label) ->
                        SegmentedButton(
                            selected = selectedTab == tabId,
                            onClick = {
                                hapticEngine.performSegmentTick(view)
                                selectedTab = tabId
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                            icon = {},
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("adaway_tab_$tabId"),
                        ) {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    item(key = "adaway_sources_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SettingsSectionHeader(
                                title = tr(
                                    "Источники списков (${state.config.sources.count { it.enabled }}/${state.config.sources.size})",
                                    "Blocklist sources (${state.config.sources.count { it.enabled }}/${state.config.sources.size})",
                                ),
                            )
                            TextButton(
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    dialogError = null
                                    showAddSourceDialog = true
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("adaway_add_source_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("Добавить", "Add"))
                            }
                        }
                    }

                    item(key = "adaway_sources_list") {
                        Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                            SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 71) {
                                state.config.sources.forEachIndexed { index, source ->
                                    if (index > 0) SettingsDivider()
                                    AdAwaySourceRow(
                                        source = source,
                                        onToggle = { enabled ->
                                            hapticEngine.performToggle(view, enabled)
                                            scope.launch { RootAdAwayManager.toggleSource(context, source.id, enabled) }
                                        },
                                        onDelete = if (!source.isBuiltIn) {
                                            {
                                                hapticEngine.performDestructiveAction(view)
                                                scope.launch { RootAdAwayManager.removeSource(context, source.id) }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item(key = "adaway_rules_controls") {
                        Column(
                            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val listTypes = listOf(
                                AdAwayListType.BLOCKED to tr("Блок", "Blocked"),
                                AdAwayListType.ALLOWED to tr("Разрешить", "Allowed"),
                                AdAwayListType.REDIRECTED to tr("Редирект", "Redirect"),
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                listTypes.forEachIndexed { index, (type, label) ->
                                    val count = state.config.userRules.count { it.type == type }
                                    SegmentedButton(
                                        selected = selectedListFilter == type,
                                        onClick = {
                                            hapticEngine.performSegmentTick(view)
                                            selectedListFilter = type
                                        },
                                        shape = SegmentedButtonDefaults.itemShape(index = index, count = listTypes.size),
                                        icon = {},
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("adaway_list_filter_${type.name.lowercase()}"),
                                    ) {
                                        Text(
                                            text = if (count > 0) "$label ($count)" else label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    dialogError = null
                                    showAddRuleDialog = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("adaway_add_rule_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    when (selectedListFilter) {
                                        AdAwayListType.BLOCKED -> tr("Добавить домен в чёрный список", "Add blocked domain")
                                        AdAwayListType.ALLOWED -> tr("Добавить исключение (поддержка *)", "Add allow rule (supports *)")
                                        AdAwayListType.REDIRECTED -> tr("Добавить перенаправление на IP", "Add IPv4 redirect")
                                    },
                                )
                            }
                        }
                    }

                    val filteredRules = state.config.userRules.filter { it.type == selectedListFilter }
                    if (filteredRules.isEmpty()) {
                        item(key = "adaway_rules_empty") {
                            Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                                SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 72) {
                                    Text(
                                        text = tr(
                                            "Правил пока нет. Новые записи применяются в VPN-туннеле сразу без перезапуска.",
                                            "No rules yet. New entries take effect inside the VPN tunnel immediately.",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "adaway_rules_group") {
                            Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                                SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 72) {
                                    filteredRules.forEachIndexed { idx, rule ->
                                        if (idx > 0) SettingsDivider()
                                        AdAwayUserRuleRow(
                                            rule = rule,
                                            onToggle = { enabled ->
                                                hapticEngine.performToggle(view, enabled)
                                                scope.launch { RootAdAwayManager.toggleUserRule(context, rule.id, enabled) }
                                            },
                                            onDelete = {
                                                hapticEngine.performDestructiveAction(view)
                                                scope.launch { RootAdAwayManager.removeUserRule(context, rule.id) }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item(key = "adaway_dns_log_header") {
                        Column(
                            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SettingsSectionHeader(
                                    title = tr(
                                        "Живой DNS-журнал (${filteredDnsQueries.size}/${liveDnsQueries.size})",
                                        "Live DNS log (${filteredDnsQueries.size}/${liveDnsQueries.size})",
                                    ),
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            hapticEngine.performSegmentTick(view)
                                            val modes = DnsLogSortMode.entries
                                            dnsSortMode = modes[(modes.indexOf(dnsSortMode) + 1) % modes.size]
                                        },
                                        modifier = Modifier.testTag("adaway_dns_log_sort_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Sort,
                                            contentDescription = tr("Сортировка DNS-журнала", "Sort DNS log"),
                                        )
                                    }
                                    if (liveDnsQueries.isNotEmpty()) {
                                        TextButton(
                                            onClick = {
                                                hapticEngine.performDestructiveAction(view)
                                                RootAdAwayManager.clearDnsQueryLog()
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("adaway_clear_dns_log_button"),
                                        ) {
                                            Text(tr("Очистить", "Clear"))
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = dnsSearchQuery,
                                onValueChange = { dnsSearchQuery = it },
                                placeholder = {
                                    Text(tr("Поиск домена (doubleclick, yandex…)", "Search domain (doubleclick, ads…)"))
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    if (dnsSearchQuery.isNotEmpty()) {
                                        IconButton(onClick = { dnsSearchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = tr("Очистить поиск", "Clear search"))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("adaway_dns_log_search_input"),
                            )

                            val sortLabel = when (dnsSortMode) {
                                DnsLogSortMode.NEWEST -> tr("Сначала новые", "Newest first")
                                DnsLogSortMode.ALPHABETICAL -> tr("По алфавиту (А–Я)", "Alphabetical (A–Z)")
                                DnsLogSortMode.TOP_LEVEL_DOMAIN -> tr("По корню домена", "By root domain")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val filterItems = listOf(
                                    DnsLogFilterMode.ALL to tr("Все", "All"),
                                    DnsLogFilterMode.BLOCKED to tr("Заблокировано", "Blocked"),
                                    DnsLogFilterMode.ALLOWED to tr("Пропущено", "Allowed"),
                                    DnsLogFilterMode.SUSPECTED_AD to tr("Реклама?", "Ads/Trackers?"),
                                )
                                filterItems.forEach { (mode, label) ->
                                    FilterChip(
                                        selected = dnsFilterMode == mode,
                                        onClick = {
                                            hapticEngine.performSegmentTick(view)
                                            dnsFilterMode = mode
                                        },
                                        label = { Text(label) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("adaway_dns_filter_${mode.name.lowercase()}"),
                                    )
                                }
                            }
                            Text(
                                text = tr(
                                    "Сортировка: $sortLabel · Нажмите на домен для действий (блок, исключение *., редирект)",
                                    "Sort: $sortLabel · Tap any domain for actions (block, wildcard *., redirect)",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (liveDnsQueries.isEmpty()) {
                        item(key = "adaway_dns_log_empty") {
                            Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                                SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 75) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = tr(
                                                "Здесь появятся DNS-запросы из VPN-туннеля",
                                                "DNS requests from the VPN tunnel appear here",
                                            ),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = tr(
                                                "Подключитесь к VPN и откройте любой сайт или приложение — DNS- и TLS-запросы из туннеля (включая Root-режим) появятся здесь автоматически. Любой домен можно заблокировать, разрешить по маске *. или перенаправить.",
                                                "Connect to VPN and open any site or app — DNS and TLS requests from the tunnel (including Root mode) appear here automatically. Block, wildcard-allow *., or redirect any domain.",
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    } else if (filteredDnsQueries.isEmpty()) {
                        item(key = "adaway_dns_log_no_matches") {
                            Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                                SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 75) {
                                    Text(
                                        text = tr(
                                            "По текущему фильтру доменов не найдено",
                                            "No domains match the current filter",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(18.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredDnsQueries,
                            key = { _, entry -> entry.id },
                        ) { index, entry ->
                            Box(modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)) {
                                AdAwayDnsLogRow(
                                    entry = entry,
                                    showTopDivider = index > 0,
                                    onRowClick = {
                                        hapticEngine.performSegmentTick(view)
                                        selectedDnsEntryForSheet = entry
                                    },
                                    onQuickBlock = {
                                        hapticEngine.performConfirm(view)
                                        scope.launch { RootAdAwayManager.quickBlockDomainFromLog(context, entry.domain) }
                                    },
                                    onQuickAllow = {
                                        hapticEngine.performConfirm(view)
                                        scope.launch { RootAdAwayManager.quickAllowDomainFromLog(context, entry.domain) }
                                    },
                                )
                            }
                        }
                    }
                }

                3 -> {
                    item(key = "adaway_options_panel") {
                        Column(
                            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 73) {
                                SettingsToggleRow(
                                    title = tr("Журнал DNS-запросов", "DNS query log"),
                                    subtitle = tr(
                                        "Показывать домены из VPN-туннеля для быстрого добавления в списки",
                                        "Record queried domains in the tunnel for 1-tap block or allow",
                                    ),
                                    checked = state.config.enableDnsQueryLog,
                                    testTag = "adaway_dns_log_switch",
                                    onCheckedChange = { checked ->
                                        hapticEngine.performToggle(view, checked)
                                        scope.launch { RootAdAwayManager.updateSettings(context, enableDnsQueryLog = checked) }
                                    },
                                )
                                SettingsDivider()
                                SettingsToggleRow(
                                    title = tr("Блокировка IPv6 (::)", "Block IPv6 (::)"),
                                    subtitle = tr(
                                        "Отвечать :: для AAAA-запросов в VPN и записывать IPv6 в hosts",
                                        "Return :: for blocked AAAA lookups and emit IPv6 entries in hosts",
                                    ),
                                    checked = state.config.enableIpv6,
                                    testTag = "adaway_ipv6_switch",
                                    onCheckedChange = { checked ->
                                        hapticEngine.performToggle(view, checked)
                                        scope.launch { RootAdAwayManager.updateSettings(context, enableIpv6 = checked) }
                                    },
                                )
                                SettingsDivider()
                                Column(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = tr("IP-адрес для заблокированных доменов", "Blocked domain IPv4"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    val ips = listOf("0.0.0.0", "127.0.0.1")
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        ips.forEachIndexed { idx, ip ->
                                            SegmentedButton(
                                                selected = state.config.redirectionIpv4 == ip,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    scope.launch { RootAdAwayManager.updateSettings(context, redirectionIpv4 = ip) }
                                                },
                                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = ips.size),
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) {
                                                Text(ip, fontFamily = JetBrainsMonoFamily)
                                            }
                                        }
                                    }
                                }
                                SettingsDivider()
                                Column(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = tr("Целевой файл hosts (для Root)", "Target hosts path (Root)"),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    val targets = listOf(
                                        AdAwayTargetMode.AUTO to tr("Авто", "Auto"),
                                        AdAwayTargetMode.MAGISK_SYSTEMLESS to "Magisk/KSU",
                                        AdAwayTargetMode.SYSTEM_ETC_HOSTS to "/system",
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                        targets.forEachIndexed { idx, (mode, label) ->
                                            SegmentedButton(
                                                selected = state.config.targetMode == mode,
                                                onClick = {
                                                    hapticEngine.performSegmentTick(view)
                                                    scope.launch { RootAdAwayManager.updateSettings(context, targetMode = mode) }
                                                },
                                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = targets.size),
                                                icon = {},
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) {
                                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                                SettingsDivider()
                                Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                                    TextButton(
                                        onClick = {
                                            hapticEngine.performDestructiveAction(view)
                                            scope.launch { RootAdAwayManager.resetDefaultSources(context) }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(tr("Восстановить встроенные источники AdAway", "Restore default AdAway sources"))
                                    }
                                }
                            }

                            if (state.recentLogs.isNotEmpty()) {
                                SettingsSectionHeader(title = tr("События", "Activity"))
                                SettingsCardGroup(tier = GlassTier.CARD, variantSeed = 74) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        state.recentLogs.takeLast(8).forEach { line ->
                                            Text(
                                                text = line,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Open-Source Attribution Banner (AdAway/AdAway) with clickable GitHub & Official Site links
            item(key = "adaway_attribution_card") {
                val cs = MaterialTheme.colorScheme
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .testTag("adaway_attribution_card"),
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
                                color = cs.primaryContainer,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Code,
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr(
                                        "Реализовано на базе AdAway",
                                        "Built on open-source AdAway",
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                )
                                Text(
                                    text = "OPEN SOURCE • GPLv3+ • AdAway/AdAway",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            text = tr(
                                "Движок hosts-источников, списков исключений и перенаправлений, системного /system/etc/hosts и DNS-фильтрации внутри туннеля реализован на базе открытого проекта AdAway (AdAway/AdAway).",
                                "Hosts source parser, allow/redirect rule engine, systemless /system/etc/hosts integration, and in-tunnel DNS filtering built on open-source AdAway (AdAway/AdAway).",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/AdAway/AdAway")).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            },
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("adaway_github_link_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("GitHub", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    hapticEngine.performNavigationClick(view)
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://adaway.org")).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            },
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("adaway_website_link_button"),
                            ) {
                                Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("adaway.org", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            item(key = "adaway_bottom_spacer") {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }

    if (showAddSourceDialog) {
        var labelInput by remember { mutableStateOf("") }
        var urlInput by remember { mutableStateOf("https://") }
        var isAllow by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddSourceDialog = false },
            title = { Text(tr("Новый источник списков", "Add hosts source")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        label = { Text(tr("Название", "Label")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("URL (https://…)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(tr("Список исключений (Allowlist)", "Allowlist source"), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isAllow, onCheckedChange = { isAllow = it })
                    }
                    if (!dialogError.isNullOrBlank()) {
                        Text(dialogError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val res = RootAdAwayManager.addSource(context, labelInput, urlInput, isAllow)
                            if (res.isSuccess) {
                                showAddSourceDialog = false
                            } else {
                                dialogError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                ) {
                    Text(tr("Добавить", "Add"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddSourceDialog = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }

    if (showAddRuleDialog) {
        var hostInput by remember { mutableStateOf("") }
        var ipInput by remember { mutableStateOf("127.0.0.1") }
        AlertDialog(
            onDismissRequest = { showAddRuleDialog = false },
            title = {
                Text(
                    when (selectedListFilter) {
                        AdAwayListType.BLOCKED -> tr("Заблокировать домен", "Block domain")
                        AdAwayListType.ALLOWED -> tr("Разрешить домен", "Allow domain")
                        AdAwayListType.REDIRECTED -> tr("Перенаправить домен", "Redirect domain")
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = hostInput,
                        onValueChange = { hostInput = it },
                        label = {
                            Text(
                                if (selectedListFilter == AdAwayListType.ALLOWED) {
                                    tr("Домен или маска (*.example.com)", "Domain or wildcard (*.example.com)")
                                } else {
                                    tr("Домен (ads.example.com)", "Domain (ads.example.com)")
                                },
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (selectedListFilter == AdAwayListType.REDIRECTED) {
                        OutlinedTextField(
                            value = ipInput,
                            onValueChange = { ipInput = it },
                            label = { Text(tr("IPv4 адрес", "Target IPv4")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!dialogError.isNullOrBlank()) {
                        Text(dialogError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val res = RootAdAwayManager.addUserRule(
                                context = context,
                                rawHost = hostInput,
                                type = selectedListFilter,
                                redirection = ipInput,
                            )
                            if (res.isSuccess) {
                                showAddRuleDialog = false
                            } else {
                                dialogError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                ) {
                    Text(tr("Сохранить", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddRuleDialog = false }) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }

    // Native AdAway-style domain action bottom sheet on DNS Log row click (SafeBottomSheetDialog clears nav bar)
    selectedDnsEntryForSheet?.let { entry ->
        val wildcardPattern = remember(entry.domain) {
            AdAwayDomainClassifier.wildcardAllowPattern(entry.domain)
        }
        val category = remember(entry.domain) {
            AdAwayDomainClassifier.classify(entry.domain)
        }
        SafeBottomSheetDialog(
            onDismiss = { selectedDnsEntryForSheet = null },
            containerTestTag = "adaway_dns_action_sheet",
        ) { _ ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = entry.domain,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                    fontWeight = FontWeight.SemiBold,
                )
                val categoryHint = when (category) {
                    AdAwayDomainCategory.AD -> tr("Похоже на рекламный домен", "Looks like an ad network domain")
                    AdAwayDomainCategory.TRACKER -> tr("Похоже на трекер / аналитику", "Looks like a tracker / analytics domain")
                    AdAwayDomainCategory.TELEMETRY -> tr("Похоже на телеметрию", "Looks like a telemetry endpoint")
                    AdAwayDomainCategory.CLEAN -> tr("Обычный домен", "Standard domain")
                }
                Text(
                    text = categoryHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        hapticEngine.performConfirm(view)
                        val dom = entry.domain
                        selectedDnsEntryForSheet = null
                        scope.launch { RootAdAwayManager.quickBlockDomainFromLog(context, dom) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("adaway_sheet_block_button"),
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Заблокировать домен", "Block domain"))
                }
                OutlinedButton(
                    onClick = {
                        hapticEngine.performConfirm(view)
                        val dom = entry.domain
                        selectedDnsEntryForSheet = null
                        scope.launch { RootAdAwayManager.quickAllowDomainFromLog(context, dom) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("adaway_sheet_allow_button"),
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Разрешить точно (${entry.domain})", "Allow exact (${entry.domain})"))
                }
                if (wildcardPattern.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            hapticEngine.performConfirm(view)
                            val dom = entry.domain
                            selectedDnsEntryForSheet = null
                            scope.launch { RootAdAwayManager.quickAllowWildcardFromLog(context, dom) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("adaway_sheet_allow_wildcard_button"),
                    ) {
                        Icon(Icons.Rounded.GppGood, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Разрешить маску ($wildcardPattern)", "Allow wildcard ($wildcardPattern)"))
                    }
                }
                OutlinedButton(
                    onClick = {
                        hapticEngine.performNavigationClick(view)
                        val dom = entry.domain
                        selectedDnsEntryForSheet = null
                        dialogError = null
                        redirectDialogDomain = dom
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("adaway_sheet_redirect_button"),
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Перенаправить на IPv4…", "Redirect to IPv4…"))
                }
                TextButton(
                    onClick = {
                        hapticEngine.performConfirm(view)
                        ClipboardHelper.copyText(context, "AdAway Domain", entry.domain)
                        selectedDnsEntryForSheet = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("adaway_sheet_copy_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Скопировать домен", "Copy domain"))
                }
            }
        }
    }

    redirectDialogDomain?.let { targetDomain ->
        var ipInput by remember(targetDomain) { mutableStateOf("127.0.0.1") }
        AlertDialog(
            onDismissRequest = { redirectDialogDomain = null },
            title = { Text(tr("Перенаправить домен", "Redirect domain")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = targetDomain,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    )
                    OutlinedTextField(
                        value = ipInput,
                        onValueChange = { ipInput = it },
                        label = { Text(tr("Целевой IPv4", "Target IPv4")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!dialogError.isNullOrBlank()) {
                        Text(dialogError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val res = RootAdAwayManager.quickRedirectDomainFromLog(context, targetDomain, ipInput)
                            if (res.isSuccess) {
                                redirectDialogDomain = null
                            } else {
                                dialogError = res.exceptionOrNull()?.message
                            }
                        }
                    },
                ) {
                    Text(tr("Сохранить", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { redirectDialogDomain = null }) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdAwayHeroStage(
    state: AdAwayUiState,
    sessionBlockedCount: Long,
    isRootAvailable: Boolean,
    isRootActionBusy: Boolean,
    onSelectMode: (AdAwayBlockingMode) -> Unit,
    onVerifyRootLive: () -> Unit,
    onSyncAndApply: () -> Unit,
    onDisable: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.surface.luminance() < 0.45f
    val numFmt = remember { NumberFormat.getIntegerInstance() }
    val containerBase = if (state.isApplied) {
        cs.primaryContainer.copy(alpha = if (isDark) 0.28f else 0.44f)
    } else {
        cs.surfaceContainerLow
    }

    val activeEngineText = when {
        state.isVpnFilterActive && state.isRootHostsApplied -> tr(
            "Работает в VPN-туннеле и системном hosts",
            "Active in VPN tunnel and system hosts",
        )
        state.isVpnFilterActive -> tr(
            "Работает внутри VPN-туннеля без Root",
            "Active inside VPN tunnel without Root",
        )
        state.isRootHostsApplied -> tr(
            "Работает через системный hosts (${state.activeTargetPath})",
            "Active via system hosts (${state.activeTargetPath})",
        )
        else -> tr(
            "Фильтрует рекламу и трекеры без Root в VPN или через Root hosts",
            "Filters ads and trackers without Root in VPN or via Root hosts",
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .glassSurfaceEffect(cornerRadius = 28.dp, tier = GlassTier.HERO, variantSeed = 70),
        shape = MaterialTheme.shapes.large,
        border = glassBorderStroke(tier = GlassTier.HERO),
        colors = CardDefaults.cardColors(
            containerColor = glassContainerColor(containerBase, tier = GlassTier.HERO),
        ),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (state.isApplied) cs.primary.copy(alpha = 0.20f) else cs.surfaceContainerHigh,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.isApplied) Icons.Rounded.GppGood else Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = if (state.isApplied) cs.primary else cs.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (state.isApplied) {
                            tr("Защита от рекламы активна", "Ad protection active")
                        } else {
                            tr("Блокировка рекламы выключена", "Ad protection paused")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = activeEngineText,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Clean unboxed tabular-numeral metrics bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeroMetricItem(
                    value = numFmt.format(state.blockedHostsCount),
                    label = tr("В базе", "Rules"),
                    modifier = Modifier.weight(1f),
                )
                VerticalDivider(
                    modifier = Modifier.height(30.dp),
                    color = cs.outlineVariant.copy(alpha = 0.45f),
                )
                HeroMetricItem(
                    value = numFmt.format(sessionBlockedCount),
                    label = tr("Отбито в VPN", "Blocked live"),
                    modifier = Modifier.weight(1f),
                )
                VerticalDivider(
                    modifier = Modifier.height(30.dp),
                    color = cs.outlineVariant.copy(alpha = 0.45f),
                )
                HeroMetricItem(
                    value = numFmt.format(state.config.userRules.count { it.enabled }),
                    label = tr("Свои правила", "Custom"),
                    modifier = Modifier.weight(1f),
                )
            }

            // Unified engine selector: Auto / VPN (No Root) / Root hosts
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val modes = listOf(
                    AdAwayBlockingMode.AUTO to tr("Авто", "Auto"),
                    AdAwayBlockingMode.VPN_TUNNEL to tr("VPN", "VPN"),
                    AdAwayBlockingMode.ROOT_HOSTS to tr("Root", "Root"),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { idx, (mode, label) ->
                        SegmentedButton(
                            selected = state.config.blockingMode == mode,
                            onClick = { onSelectMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("adaway_mode_${mode.name.lowercase()}"),
                        ) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text(
                    text = when (state.config.blockingMode) {
                        AdAwayBlockingMode.AUTO -> tr(
                            "Авто: блокирует в VPN без Root и дополнительно обновляет системный hosts при наличии Root.",
                            "Auto: blocks inside VPN without Root and also updates system hosts when Root is available.",
                        )
                        AdAwayBlockingMode.VPN_TUNNEL -> tr(
                            "VPN: работает на любом устройстве без Root прямо внутри туннеля FPTN с живым DNS-журналом.",
                            "VPN: works on any device without Root directly inside the FPTN tunnel with live DNS logging.",
                        )
                        AdAwayBlockingMode.ROOT_HOSTS -> tr(
                            "Root: применяет системный hosts (Magisk / KernelSU / bind-mount) со сбросом DNS-кэша и ведёт живой DNS-журнал внутри VPN.",
                            "Root: applies system hosts (Magisk / KernelSU / bind-mount) with DNS cache flush and keeps live VPN DNS logging active.",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }

            if (state.isBusy) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    state.progressText?.let {
                        Text(text = it, style = MaterialTheme.typography.labelMedium, color = cs.primary)
                    }
                }
            }

            state.errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.errorContainer.copy(alpha = if (isDark) 0.42f else 0.72f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = cs.error, modifier = Modifier.size(18.dp))
                        Text(text = err, style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer)
                    }
                }
            }

            state.statusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.secondaryContainer.copy(alpha = if (isDark) 0.36f else 0.64f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                        Text(text = msg, style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer)
                    }
                }
            }

            // Prompt for Root ONLY when the user explicitly selects Root-only mode without Root granted
            if (state.config.blockingMode == AdAwayBlockingMode.ROOT_HOSTS && !isRootAvailable) {
                OutlinedButton(
                    enabled = !isRootActionBusy,
                    onClick = onVerifyRootLive,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("adaway_check_root_button"),
                ) {
                    if (isRootActionBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Проверить Root-права", "Verify Root access"))
                }
            }

            // Single primary CTA + quiet secondary action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    enabled = !state.isBusy,
                    onClick = onSyncAndApply,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("adaway_sync_apply_button"),
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.isApplied) {
                            tr("Обновить списки", "Update lists")
                        } else {
                            tr("Включить и обновить", "Enable and update")
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (state.isApplied) {
                    TextButton(
                        enabled = !state.isBusy,
                        onClick = onDisable,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("adaway_revert_button"),
                    ) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("Выкл.", "Off"))
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricItem(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AdAwaySourceRow(
    source: AdAwayHostsSource,
    onToggle: (Boolean) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = cs.primaryContainer,
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (source.isAllowSource) Icons.Rounded.VerifiedUser else Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = source.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    if (source.entryCount > 0) append("${source.entryCount} доменов · ")
                    append(source.url.substringAfter("://"))
                },
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            source.lastError?.let { err ->
                Text(text = err, style = MaterialTheme.typography.labelSmall, color = cs.error)
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = tr("Удалить источник", "Delete source"),
                    tint = cs.onSurfaceVariant,
                )
            }
        }
        Switch(checked = source.enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun AdAwayUserRuleRow(
    rule: AdAwayUserRule,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = when (rule.type) {
                AdAwayListType.BLOCKED -> Icons.Rounded.Block
                AdAwayListType.ALLOWED -> Icons.Rounded.VerifiedUser
                AdAwayListType.REDIRECTED -> Icons.Rounded.SwapHoriz
            },
            contentDescription = null,
            tint = when (rule.type) {
                AdAwayListType.BLOCKED -> cs.error
                AdAwayListType.ALLOWED -> cs.primary
                AdAwayListType.REDIRECTED -> cs.tertiary
            },
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rule.host,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (rule.type == AdAwayListType.REDIRECTED && rule.redirection.isNotBlank()) {
                Text(
                    text = "→ ${rule.redirection}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = cs.onSurfaceVariant,
                )
            }
        }
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = tr("Удалить правило", "Delete rule"),
                tint = cs.onSurfaceVariant,
            )
        }
    }
}

private val dnsLogTimeFormatter: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
}

@Composable
private fun AdAwayDnsLogRow(
    entry: AdAwayDnsQueryEntry,
    showTopDivider: Boolean,
    onRowClick: () -> Unit,
    onQuickBlock: () -> Unit,
    onQuickAllow: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val timeLabel = remember(entry.timestampMillis) {
        (dnsLogTimeFormatter.get() ?: SimpleDateFormat("HH:mm:ss", Locale.ROOT))
            .format(Date(entry.timestampMillis))
    }
    val category = remember(entry.domain) {
        AdAwayDomainClassifier.classify(entry.domain)
    }
    val typeLabel = when (entry.qType) {
        1 -> "A"
        28 -> "AAAA"
        65 -> "HTTPS"
        AdAwayTunnelDnsFilter.QTYPE_TLS_SNI -> "TLS"
        else -> "T${entry.qType}"
    }
    val statusColor = when (entry.action) {
        AdAwayDnsAction.BLOCKED -> cs.error
        AdAwayDnsAction.REDIRECTED -> cs.tertiary
        AdAwayDnsAction.ALLOWED -> cs.primary
    }
    val statusText = when (entry.action) {
        AdAwayDnsAction.BLOCKED -> tr("Заблокирован", "Blocked")
        AdAwayDnsAction.REDIRECTED -> tr("Редирект → ${entry.resolvedTo}", "Redirect → ${entry.resolvedTo}")
        AdAwayDnsAction.ALLOWED -> tr("Пропущен", "Allowed")
    }
    val badgeText = when (category) {
        AdAwayDomainCategory.AD -> tr("Реклама", "Ad")
        AdAwayDomainCategory.TRACKER -> tr("Трекер", "Tracker")
        AdAwayDomainCategory.TELEMETRY -> tr("Телеметрия", "Telemetry")
        AdAwayDomainCategory.CLEAN -> null
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            SettingsDivider()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onRowClick)
                .padding(horizontal = 4.dp, vertical = 10.dp)
                .testTag("adaway_dns_log_row_${entry.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.16f),
                modifier = Modifier.size(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = statusColor,
                    modifier = Modifier.padding(2.dp),
                ) {}
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.domain,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = if (entry.action == AdAwayDnsAction.BLOCKED) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (badgeText != null) {
                        val badgeContainer = if (category == AdAwayDomainCategory.AD) {
                            cs.errorContainer
                        } else {
                            cs.tertiaryContainer
                        }
                        val badgeContent = if (category == AdAwayDomainCategory.AD) {
                            cs.onErrorContainer
                        } else {
                            cs.onTertiaryContainer
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeContainer,
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeContent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
                Text(
                    text = "$timeLabel · $typeLabel · $statusText",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.action != AdAwayDnsAction.BLOCKED) {
                IconButton(
                    onClick = onQuickBlock,
                    modifier = Modifier.testTag("adaway_log_block_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = tr("Заблокировать ${entry.domain}", "Block ${entry.domain}"),
                        tint = cs.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (entry.action != AdAwayDnsAction.ALLOWED) {
                IconButton(
                    onClick = onQuickAllow,
                    modifier = Modifier.testTag("adaway_log_allow_${entry.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = tr("Разрешить ${entry.domain}", "Allow ${entry.domain}"),
                        tint = cs.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
