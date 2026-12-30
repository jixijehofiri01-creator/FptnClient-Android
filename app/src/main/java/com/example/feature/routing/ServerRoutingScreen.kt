package com.example.feature.routing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.haptics.HapticEngine
import com.example.core.ui.components.CachedAppIcon
import com.example.core.ui.components.SettingsCardGroup
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.core.ui.components.SafeCenteredModalDialog
import com.example.domain.model.BypassRegion
import com.example.domain.model.FptnServer
import com.example.domain.model.RuleCustomDnsMode
import com.example.domain.model.SavedDnsEntry
import com.example.domain.routing.SmartRfRouter
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.SecondaryTunnelState
import com.example.domain.model.SecondaryTunnelStatus
import com.example.domain.model.ServerRoutingRule
import com.example.domain.routing.DomainEcosystemRegistry
import com.example.domain.routing.MultiServerDecisionReason
import com.example.domain.routing.MultiServerRoutingEngine
import com.example.feature.onboarding.tourAnchor
import com.example.feature.shared.FptnUiState
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServerRoutingScreen(
    uiState: FptnUiState,
    secondaryTunnelStatusesFlow: StateFlow<List<SecondaryTunnelStatus>>,
    hapticEngine: HapticEngine,
    onLoadApps: () -> Unit,
    onSaveRule: (ServerRoutingRule) -> Unit,
    onToggleRuleEnabled: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onAddGlobalExclusion: (String) -> Unit,
    onRemoveGlobalExclusion: (String) -> Unit,
    onDismissHint: (String) -> Unit = {},
    onSkipAllHints: () -> Unit = {},
    onNavigateBack: () -> Unit,
) {
    val view = LocalView.current
    val isRu = LocalIsRussian.current
    val secondaryStatuses by secondaryTunnelStatusesFlow.collectAsStateWithLifecycle()

    val rules = uiState.settings.serverRoutingRules
    val globalExclusions = uiState.settings.serverRoutingGlobalExcludedDomains
    val servers = uiState.enabledServers
    val serversById = remember(servers) { servers.associateBy { it.id } }

    var editingRule by remember { mutableStateOf<ServerRoutingRule?>(null) }
    var isEditorOpen by remember { mutableStateOf(false) }
    var globalExclInput by remember { mutableStateOf("") }
    var testerDomainInput by remember { mutableStateOf("") }
    var testerSelectedApp by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        onLoadApps()
    }

    val pinnedAppsForTester = remember(rules, uiState.installedApps) {
        val allPinned = rules.flatMap { it.appPackages }.toSet()
        uiState.installedApps.filter { it.packageName in allPinned }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = tr(isRu, "Маршрутизация по серверам", "Per-Server Routing"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("server_routing_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_cd),
                        )
                    }
                },
                actions = {
                    FilledTonalIconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            editingRule = null
                            isEditorOpen = true
                        },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("server_routing_top_add_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = tr(isRu, "Добавить правило", "Add rule"),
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
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "server_routing_hint") {
                com.example.core.ui.components.DismissibleHintBanner(
                    hintId = "server_routing_intro",
                    title = tr("Маршрутизация и свой DNS на правило", "Per-Server Routing & Custom DNS"),
                    body = tr(
                        "Направляйте нужные сайты или приложения на другой сервер FPTN и при желании задавайте им отдельный DNS (IPv4 или DoH). Запрещённые в РФ домены из защиты добавить сюда нельзя.",
                        "Route specific domains or apps through a second FPTN server with optional per-rule IPv4 or DoH DNS.",
                    ),
                    recommendationBadge = tr("Для опытных", "Advanced users"),
                    settings = uiState.settings,
                    hapticEngine = hapticEngine,
                    onDismissHint = onDismissHint,
                    onSkipAllHints = onSkipAllHints,
                    modifier = Modifier.widthIn(max = 600.dp),
                )
            }

            // Overview + Live Secondary Tunnels status card
            item(key = "server_routing_overview") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .tourAnchor("server_routing_header_card"),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr(
                                        isRu,
                                        "Несколько серверов одновременно",
                                        "Multiple servers simultaneously",
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = tr(
                                        isRu,
                                        "Работает и без Root, и с Root. Весь трафик идёт через выбранный основной сервер (${uiState.activeServer?.cleanName ?: "не выбран"}), а заданные домены и приложения принудительно направляются через указанные вами серверы.",
                                        "Works both without Root and with Root. Default traffic uses your main server (${uiState.activeServer?.cleanName ?: "none"}), while selected domains and apps are forced through dedicated servers.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (secondaryStatuses.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            Text(
                                text = tr(isRu, "Активные доп. каналы", "Live secondary tunnels"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                secondaryStatuses.forEach { st ->
                                    SecondaryTunnelStatusPill(status = st, isRu = isRu)
                                }
                            }
                        }
                    }
                }
            }

            // Section header + Add Rule CTA
            item(key = "server_routing_rules_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(isRu, "Правила серверов (${rules.size})", "Server rules (${rules.size})"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FilledTonalButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            editingRule = null
                            isEditorOpen = true
                        },
                        enabled = servers.isNotEmpty(),
                        modifier = Modifier
                            .tourAnchor("server_routing_add_card")
                            .testTag("server_routing_add_rule_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr(isRu, "Добавить", "Add rule"))
                    }
                }
            }

            if (rules.isEmpty()) {
                item(key = "server_routing_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp),
                    ) {
                        SettingsCardGroup {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                            Text(
                                text = tr(isRu, "Пока нет правил по серверам", "No per-server rules yet"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = tr(
                                    isRu,
                                    "• Введите корневой домен (например, google.com, github.com, discord.com) - подтянутся все поддомены и связанные сервисы.\n• Введите конкретный поддомен (например, maps.google.com) - правило затронет ТОЛЬКО его и его дочерние ветки, без соседних сервисов.\n• Добавьте исключения (например, drive.google.com), чтобы вернуть отдельный сервис на основной сервер или перенаправить его отдельным правилом на третий сервер.\n• Выбирайте установленные приложения, чтобы принудительно вести их через нужный сервер.",
                                    "• Enter a root domain (e.g. google.com, github.com, discord.com) to cover all subdomains and related services.\n• Enter a specific subdomain (e.g. maps.google.com) to match ONLY that branch without touching sibling services.\n• Add exclusions (e.g. drive.google.com) to send specific services back to the main server, or create a dedicated rule for a third server.\n• Pin any installed Android app to a dedicated server.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (servers.isEmpty()) {
                                Text(
                                    text = tr(
                                        isRu,
                                        "Сначала добавьте токен FPTN, чтобы появились серверы для выбора.",
                                        "Add an FPTN token first so servers are available to choose from.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    }
                }
            } else {
                items(items = rules, key = { it.id }) { rule ->
                    val server = serversById[rule.targetServerId]
                    val liveStatus = secondaryStatuses.firstOrNull { it.serverId == rule.targetServerId }
                    ServerRoutingRuleCard(
                        rule = rule,
                        server = server,
                        liveStatus = liveStatus,
                        isRu = isRu,
                        onToggleEnabled = { enabled ->
                            hapticEngine.performToggle(view, enabled)
                            onToggleRuleEnabled(rule.id, enabled)
                        },
                        onEdit = {
                            hapticEngine.performNavigationClick(view)
                            editingRule = rule
                            isEditorOpen = true
                        },
                        onDelete = {
                            hapticEngine.performSegmentTick(view)
                            onDeleteRule(rule.id)
                        },
                    )
                }
            }

            // Global Exclusions: Always Main VPN Server
            item(key = "server_routing_global_exclusions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tr(isRu, "Глобальные исключения (всегда основной сервер)", "Global exclusions (always main server)"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = tr(
                                    isRu,
                                    "Домены из этого списка и их поддомены ВСЕГДА идут через текущий выбранный основной VPN-сервер, игнорируя любые правила серверов выше.",
                                    "Domains in this list and their subdomains ALWAYS use the currently selected main VPN server, overriding every rule above.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = globalExclInput,
                                    onValueChange = { globalExclInput = it },
                                    singleLine = true,
                                    label = { Text(tr(isRu, "Домен (напр. photos.google.com)", "Domain (e.g. photos.google.com)")) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("global_exclusion_input"),
                                )
                                FilledTonalIconButton(
                                    onClick = {
                                        val raw = globalExclInput.trim()
                                        if (raw.isNotEmpty()) {
                                            hapticEngine.performSegmentTick(view)
                                            raw.split(',', ';', ' ', '\n')
                                                .map { it.trim() }
                                                .filter { it.isNotEmpty() }
                                                .forEach { onAddGlobalExclusion(it) }
                                            globalExclInput = ""
                                        }
                                    },
                                    modifier = Modifier.testTag("global_exclusion_add_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = tr(isRu, "Добавить исключение", "Add exclusion"),
                                    )
                                }
                            }
                            if (globalExclusions.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    globalExclusions.sorted().forEach { domain ->
                                        InputChip(
                                            selected = false,
                                            onClick = {
                                                hapticEngine.performSegmentTick(view)
                                                onRemoveGlobalExclusion(domain)
                                            },
                                            label = { Text(domain, fontFamily = JetBrainsMonoFamily) },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = tr(isRu, "Удалить", "Remove"),
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Live Route Tester
            item(key = "server_routing_tester") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tr(isRu, "Проверка маршрута", "Route tester"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    SettingsCardGroup {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = tr(
                                    isRu,
                                    "Проверьте, на какой сервер пойдёт любой домен или закреплённое приложение с учётом иерархии поддоменов и исключений.",
                                    "Test which server any domain or pinned app will take with full subdomain hierarchy and exclusion precedence.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = testerDomainInput,
                                onValueChange = { testerDomainInput = it },
                                singleLine = true,
                                label = { Text(tr(isRu, "Домен для проверки", "Domain to test")) },
                                placeholder = { Text("maps.google.com / drive.google.com / discord.com") },
                                leadingIcon = {
                                    Icon(imageVector = Icons.Rounded.Public, contentDescription = null)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("server_routing_tester_input"),
                            )
                            if (pinnedAppsForTester.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    FilterChip(
                                        selected = testerSelectedApp == null,
                                        onClick = { testerSelectedApp = null },
                                        label = { Text(tr(isRu, "Любое прил.", "Any app")) },
                                    )
                                    pinnedAppsForTester.take(8).forEach { app ->
                                        FilterChip(
                                            selected = testerSelectedApp == app.packageName,
                                            onClick = {
                                                testerSelectedApp = if (testerSelectedApp == app.packageName) null else app.packageName
                                            },
                                            label = { Text(app.appName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        )
                                    }
                                }
                            }
                            if (testerDomainInput.isNotBlank() || testerSelectedApp != null) {
                                val decision = remember(testerDomainInput, testerSelectedApp, rules, globalExclusions) {
                                    MultiServerRoutingEngine.decide(
                                        domain = testerDomainInput.takeIf { it.isNotBlank() },
                                        appPackage = testerSelectedApp,
                                        rules = rules,
                                        globalExcludedDomains = globalExclusions,
                                    )
                                }
                                val targetSrv = decision.targetServerId?.let { serversById[it] }
                                val targetLabel = when {
                                    targetSrv != null -> "${targetSrv.cleanName}${targetSrv.countryCode?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()}"
                                    decision.targetServerId != null -> decision.matchedRuleName ?: "#${decision.targetServerId}"
                                    else -> tr(
                                        isRu,
                                        "Основной VPN (${uiState.activeServer?.cleanName ?: "активный"})",
                                        "Main VPN (${uiState.activeServer?.cleanName ?: "active"})",
                                    )
                                }
                                val reasonText = when (decision.reason) {
                                    MultiServerDecisionReason.MAIN_DEFAULT ->
                                        tr(isRu, "По умолчанию через основной сервер", "Default main VPN server")
                                    MultiServerDecisionReason.GLOBAL_EXCLUDED_TO_MAIN ->
                                        tr(isRu, "Глобальное исключение (${decision.matchedPattern}) → основной сервер", "Global exclusion (${decision.matchedPattern}) -> main server")
                                    MultiServerDecisionReason.RULE_EXCLUDED_TO_MAIN ->
                                        tr(isRu, "Исключено из правила «${decision.matchedRuleName}» (${decision.matchedPattern}) → основной сервер", "Excluded from rule \"${decision.matchedRuleName}\" (${decision.matchedPattern}) -> main server")
                                    MultiServerDecisionReason.RULE_DOMAIN_DIRECT ->
                                        tr(isRu, "Точное совпадение домена (${decision.matchedPattern})", "Exact domain match (${decision.matchedPattern})")
                                    MultiServerDecisionReason.RULE_DOMAIN_SUBDOMAIN ->
                                        tr(isRu, "Поддомен правила (${decision.matchedPattern})", "Subdomain of rule (${decision.matchedPattern})")
                                    MultiServerDecisionReason.RULE_DOMAIN_ECOSYSTEM ->
                                        tr(isRu, "Связанный сервис экосистемы (${decision.matchedPattern})", "Related ecosystem domain (${decision.matchedPattern})")
                                    MultiServerDecisionReason.RULE_APP_PINNED ->
                                        tr(isRu, "Закреплённое приложение (${decision.matchedPattern})", "Pinned Android app (${decision.matchedPattern})")
                                }
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (decision.targetServerId != null) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("server_routing_tester_result"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "→ $targetLabel",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = reasonText,
                                            style = MaterialTheme.typography.bodySmall,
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
    }

    if (isEditorOpen) {
        ServerRoutingRuleEditorDialog(
            initialRule = editingRule,
            servers = servers,
            activeServerId = uiState.activeServer?.id,
            savedDnsEntries = uiState.settings.savedDnsEntries,
            bypassRegion = uiState.settings.bypassRegion,
            installedApps = uiState.installedApps,
            isLoadingApps = uiState.isLoadingApps,
            isRu = isRu,
            onDismiss = { isEditorOpen = false },
            onSave = { savedRule ->
                onSaveRule(savedRule)
                isEditorOpen = false
            },
        )
    }
}

@Composable
private fun SecondaryTunnelStatusPill(
    status: SecondaryTunnelStatus,
    isRu: Boolean,
) {
    val dotColor = when (status.state) {
        SecondaryTunnelState.CONNECTED -> MaterialTheme.colorScheme.primary
        SecondaryTunnelState.CONNECTING -> MaterialTheme.colorScheme.tertiary
        SecondaryTunnelState.DEGRADED_FALLBACK -> MaterialTheme.colorScheme.error
        SecondaryTunnelState.DISCONNECTED -> MaterialTheme.colorScheme.outline
    }
    val stateLabel = when (status.state) {
        SecondaryTunnelState.CONNECTED -> if (status.routedPackets > 0L) {
            tr(isRu, "${status.routedPackets} пак.", "${status.routedPackets} pkts")
        } else {
            tr(isRu, "готов", "ready")
        }
        SecondaryTunnelState.CONNECTING -> tr(isRu, "подкл…", "conn…")
        SecondaryTunnelState.DEGRADED_FALLBACK -> tr(isRu, "резерв", "fallback")
        SecondaryTunnelState.DISCONNECTED -> tr(isRu, "выкл", "off")
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = "${status.serverName} • $stateLabel",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerRoutingRuleCard(
    rule: ServerRoutingRule,
    server: FptnServer?,
    liveStatus: SecondaryTunnelStatus?,
    isRu: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val title = rule.name.ifBlank {
        server?.cleanName ?: rule.targetServerLabel.ifBlank { tr(isRu, "Сервер #${rule.targetServerId}", "Server #${rule.targetServerId}") }
    }
    val serverText = if (server != null) {
        val codeSuffix = server.countryCode?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val pingSuffix = server.pingMs?.let { " • ${it}ms" }.orEmpty()
        "${server.cleanName}$codeSuffix$pingSuffix"
    } else {
        tr(
            isRu,
            "${rule.targetServerLabel.ifBlank { "Сервер #${rule.targetServerId}" }} (токен отключён)",
            "${rule.targetServerLabel.ifBlank { "Server #${rule.targetServerId}" }} (token disabled)",
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("server_routing_rule_card_${rule.id}"),
    ) {
        SettingsCardGroup {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val isMainServerOnly = rule.targetServerId == ServerRoutingRule.TARGET_MAIN_SERVER
                val effectiveServerLabel = when {
                    isMainServerOnly -> tr(isRu, "Основной сервер (свой DNS)", "Main server (custom DNS)")
                    else -> serverText
                }
                Icon(
                    imageVector = if (!isMainServerOnly && server == null) Icons.Rounded.WarningAmber else Icons.AutoMirrored.Rounded.AltRoute,
                    contentDescription = null,
                    tint = if (!isMainServerOnly && server == null) {
                        MaterialTheme.colorScheme.error
                    } else if (rule.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "→ $effectiveServerLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (!isMainServerOnly && server == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (rule.hasCustomDns) {
                        val dnsPrefix = if (rule.customDnsMode == RuleCustomDnsMode.DOH) "DoH" else "DNS IPv4"
                        Text(
                            text = "$dnsPrefix: ${rule.customDnsValue}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("server_routing_switch_${rule.id}"),
                )
            }

            if (rule.domains.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    rule.domains.sorted().take(6).forEach { dom ->
                        val relCount = if (rule.includeRelatedDomains) {
                            DomainEcosystemRegistry.relatedDomainsForApex(dom).size
                        } else {
                            0
                        }
                        val label = when {
                            relCount > 0 -> "$dom (+$relCount)"
                            !DomainEcosystemRegistry.isApexDomain(dom) -> "$dom (ветка)"
                            else -> "*.$dom"
                        }
                        AssistChip(
                            onClick = onEdit,
                            label = { Text(label, style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily) },
                        )
                    }
                    if (rule.domains.size > 6) {
                        AssistChip(
                            onClick = onEdit,
                            label = { Text("+${rule.domains.size - 6}", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            if (rule.excludedDomains.isNotEmpty() || rule.appPackages.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (rule.excludedDomains.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = tr(
                                    isRu,
                                    "Исключения: ${rule.excludedDomains.sorted().take(3).joinToString(", ")}${if (rule.excludedDomains.size > 3) " +${rule.excludedDomains.size - 3}" else ""}",
                                    "Excluded: ${rule.excludedDomains.sorted().take(3).joinToString(", ")}${if (rule.excludedDomains.size > 3) " +${rule.excludedDomains.size - 3}" else ""}",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (rule.appPackages.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Apps,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = tr(
                                    isRu,
                                    "Приложений: ${rule.appPackages.size}",
                                    "Apps pinned: ${rule.appPackages.size}",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (liveStatus != null && liveStatus.state == SecondaryTunnelState.CONNECTED) {
                Text(
                    text = tr(
                        isRu,
                        "Доп. туннель активен • маршрутизировано пакетов: ${liveStatus.routedPackets}",
                        "Secondary tunnel active • routed packets: ${liveStatus.routedPackets}",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("server_routing_edit_${rule.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(isRu, "Изменить", "Edit"))
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("server_routing_delete_${rule.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr(isRu, "Удалить", "Delete"),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerRoutingRuleEditorDialog(
    initialRule: ServerRoutingRule?,
    servers: List<FptnServer>,
    activeServerId: Long?,
    savedDnsEntries: List<SavedDnsEntry>,
    bypassRegion: BypassRegion,
    installedApps: List<InstalledAppInfo>,
    isLoadingApps: Boolean,
    isRu: Boolean,
    onDismiss: () -> Unit,
    onSave: (ServerRoutingRule) -> Unit,
) {
    var ruleName by remember(initialRule) { mutableStateOf(initialRule?.name.orEmpty()) }
    var selectedServerId by remember(initialRule, servers, activeServerId) {
        mutableStateOf(
            initialRule?.targetServerId ?: activeServerId ?: servers.firstOrNull()?.id ?: ServerRoutingRule.TARGET_MAIN_SERVER,
        )
    }
    var customDnsMode by remember(initialRule) {
        mutableStateOf(initialRule?.customDnsMode ?: RuleCustomDnsMode.INHERIT)
    }
    var customDnsValue by remember(initialRule) {
        mutableStateOf(initialRule?.customDnsValue.orEmpty())
    }
    var includeRelated by remember(initialRule) {
        mutableStateOf(initialRule?.includeRelatedDomains ?: true)
    }
    var domains by remember(initialRule) {
        mutableStateOf(initialRule?.domains?.toList().orEmpty())
    }
    var domainInput by remember { mutableStateOf("") }
    var domainBlockError by remember { mutableStateOf<String?>(null) }
    var excludedDomains by remember(initialRule) {
        mutableStateOf(initialRule?.excludedDomains?.toList().orEmpty())
    }
    var excludedInput by remember { mutableStateOf("") }
    var selectedApps by remember(initialRule) {
        mutableStateOf(initialRule?.appPackages ?: emptySet())
    }
    var appsExpanded by remember(initialRule) {
        mutableStateOf((initialRule?.appPackages?.isNotEmpty() == true))
    }
    var appSearch by remember { mutableStateOf("") }
    var onlySelectedApps by remember { mutableStateOf(false) }

    val domainPreview = remember(domainInput, includeRelated) {
        DomainEcosystemRegistry.previewForInput(domainInput, includeRelated)
    }

    val filteredApps = remember(installedApps, appSearch, onlySelectedApps, selectedApps) {
        val q = appSearch.trim()
        installedApps.filter { app ->
            val matchSelected = !onlySelectedApps || app.packageName in selectedApps
            val matchQuery = q.isBlank() ||
                app.appName.contains(q, ignoreCase = true) ||
                app.packageName.contains(q, ignoreCase = true)
            matchSelected && matchQuery
        }
    }

    val selectedServer = servers.firstOrNull { it.id == selectedServerId }
    val hasValidCustomDns = remember(customDnsMode, customDnsValue) {
        val trimmed = customDnsValue.trim()
        when (customDnsMode) {
            RuleCustomDnsMode.INHERIT -> true
            RuleCustomDnsMode.IPV4 -> {
                val parts = trimmed.split('.')
                parts.size == 4 &&
                    parts.all { part ->
                        part.isNotEmpty() && part.all { it.isDigit() } && (part.toIntOrNull() in 0..255)
                    } &&
                    trimmed != "0.0.0.0" &&
                    trimmed != "255.255.255.255"
            }
            RuleCustomDnsMode.DOH -> {
                trimmed.startsWith("https://", ignoreCase = true) &&
                    runCatching {
                        val uri = java.net.URI(trimmed)
                        !uri.host.isNullOrBlank() && uri.scheme.equals("https", ignoreCase = true)
                    }.getOrDefault(false)
            }
        }
    }

    fun commitTypedDomains() {
        val parsed = domainInput.split(',', ';', ' ', '\n')
            .mapNotNull { DomainEcosystemRegistry.normalizeDomain(it) }
        val allowed = mutableListOf<String>()
        var firstErr: String? = null
        for (dom in parsed) {
            val err = SmartRfRouter.checkDomainVpnOverrideError(
                rawDomain = dom,
                bypassRegion = bypassRegion,
                allowRootOverride = false,
            )
            if (err != null) {
                if (firstErr == null) firstErr = err
            } else {
                allowed += dom
            }
        }
        domainBlockError = firstErr
        if (allowed.isNotEmpty()) {
            domains = (domains + allowed).distinct()
            if (firstErr == null) domainInput = ""
        }
    }

    fun commitTypedExclusions() {
        val parsed = excludedInput.split(',', ';', ' ', '\n')
            .mapNotNull { DomainEcosystemRegistry.normalizeDomain(it) }
        if (parsed.isNotEmpty()) {
            excludedDomains = (excludedDomains + parsed).distinct()
            excludedInput = ""
        }
    }

    SafeCenteredModalDialog(
        onDismiss = onDismiss,
        maxWidth = 620.dp,
        heightFraction = 0.90f,
        surfaceColor = MaterialTheme.colorScheme.surface,
        containerTestTag = "server_routing_rule_editor_dialog",
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (initialRule == null) {
                            tr(isRu, "Новое правило маршрутизации", "New routing rule")
                        } else {
                            tr(isRu, "Редактирование правила", "Edit routing rule")
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr(isRu, "Закрыть", "Close"),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Scrollable editor body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Target server picker (includes Main Server for DNS-only rules!)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr(isRu, "1. Целевой сервер", "1. Target server"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = selectedServerId == ServerRoutingRule.TARGET_MAIN_SERVER,
                                onClick = { selectedServerId = ServerRoutingRule.TARGET_MAIN_SERVER },
                                label = {
                                    Text(
                                        text = tr(isRu, "Текущий основной сервер", "Current main server"),
                                        maxLines = 1,
                                    )
                                },
                                leadingIcon = if (selectedServerId == ServerRoutingRule.TARGET_MAIN_SERVER) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.testTag("rule_editor_main_server_chip"),
                            )
                            servers.forEach { srv ->
                                val codeStr = srv.countryCode?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                val pingStr = srv.pingMs?.let { " ${it}ms" }.orEmpty()
                                val activeBadge = if (srv.id == activeServerId) {
                                    tr(isRu, " • активный", " • active")
                                } else {
                                    ""
                                }
                                FilterChip(
                                    selected = selectedServerId == srv.id,
                                    onClick = { selectedServerId = srv.id },
                                    label = {
                                        Text(
                                            text = "${srv.cleanName}$codeStr$pingStr$activeBadge",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    leadingIcon = if (selectedServerId == srv.id) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }

                    // 2. Optional Rule name
                    OutlinedTextField(
                        value = ruleName,
                        onValueChange = { ruleName = it },
                        singleLine = true,
                        label = { Text(tr(isRu, "Название правила (необязательно)", "Rule name (optional)")) },
                        placeholder = { Text(tr(isRu, "Например: Медиа / Сервисы / Игры", "e.g. Media / Services / Gaming")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rule_editor_name_input"),
                    )

                    // 3. Domains + Smart Ecosystem expansion
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr(isRu, "2. Домены и сервисы", "2. Domains & services"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = tr(isRu, "Подтягивать связанные сервисы", "Auto-include related ecosystem domains"),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = tr(
                                        isRu,
                                        "Для корневых доменов (google.com, github.com, discord.com и др.) автоматически подхватит связанные домены. Для поддомена (maps.google.com) - строго только его ветку.",
                                        "For root domains (google.com, github.com, discord.com, etc.) includes sibling & CDN domains. Specific subdomains (maps.google.com) always stay strictly scoped.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = includeRelated,
                                onCheckedChange = { includeRelated = it },
                                modifier = Modifier.testTag("rule_editor_include_related_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = domainInput,
                                onValueChange = {
                                    domainInput = it
                                    domainBlockError = null
                                },
                                singleLine = true,
                                isError = domainBlockError != null,
                                label = { Text(tr(isRu, "Домен или поддомен", "Domain or subdomain")) },
                                placeholder = { Text("google.com / maps.google.com / github.com") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rule_editor_domain_input"),
                            )
                            FilledTonalIconButton(
                                onClick = ::commitTypedDomains,
                                modifier = Modifier.testTag("rule_editor_domain_add"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = tr(isRu, "Добавить домен", "Add domain"),
                                )
                            }
                        }

                        if (domainBlockError != null) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = domainBlockError.orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                )
                            }
                        }

                        // Transparent live scope preview!
                        if (domainPreview != null) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val scopeSummary = when {
                                        domainPreview.isApex && domainPreview.relatedDomains.isNotEmpty() -> {
                                            val sample = domainPreview.relatedDomains.take(5).joinToString(", ")
                                            val more = (domainPreview.relatedDomains.size - 5).coerceAtLeast(0)
                                            tr(
                                                isRu,
                                                "Корневой домен: охватит ${domainPreview.normalized}, *.${domainPreview.normalized} и ${domainPreview.relatedDomains.size} связ. доменов ($sample${if (more > 0) " +$more" else ""})",
                                                "Root domain: covers ${domainPreview.normalized}, *.${domainPreview.normalized} plus ${domainPreview.relatedDomains.size} related domains ($sample${if (more > 0) " +$more" else ""})",
                                            )
                                        }
                                        domainPreview.isApex -> tr(
                                            isRu,
                                            "Корневой домен: охватит ${domainPreview.normalized} и все поддомены (*.${domainPreview.normalized})",
                                            "Root domain: covers ${domainPreview.normalized} and all subdomains (*.${domainPreview.normalized})",
                                        )
                                        else -> tr(
                                            isRu,
                                            "Поддомен: строго только ${domainPreview.normalized} и его дочерние (*.${domainPreview.normalized}). Соседние сервисы не затрагиваются.",
                                            "Subdomain: strictly ${domainPreview.normalized} and children (*.${domainPreview.normalized}). Sibling services are untouched.",
                                        )
                                    }
                                    Text(
                                        text = scopeSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }

                        if (domains.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                domains.forEach { dom ->
                                    val rel = if (includeRelated) DomainEcosystemRegistry.relatedDomainsForApex(dom).size else 0
                                    InputChip(
                                        selected = true,
                                        onClick = { domains = domains - dom },
                                        label = {
                                            Text(
                                                text = if (rel > 0) "$dom (+$rel)" else dom,
                                                fontFamily = JetBrainsMonoFamily,
                                            )
                                        },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = tr(isRu, "Удалить", "Remove"),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    // 4. Per-Rule Exclusions
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr(isRu, "3. Исключения из этого правила", "3. Exclusions for this rule"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = tr(
                                isRu,
                                "Например: правило ведёт google.com на сервер B, а drive.google.com в исключениях - тогда Диск пойдёт через основной сервер (или через отдельное правило для сервера C).",
                                "Example: route google.com to Server B while excluding drive.google.com so Drive uses your main server (or a dedicated rule for Server C).",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = excludedInput,
                                onValueChange = { excludedInput = it },
                                singleLine = true,
                                label = { Text(tr(isRu, "Исключить домен", "Exclude domain")) },
                                placeholder = { Text("drive.google.com / photos.google.com") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rule_editor_excl_input"),
                            )
                            FilledTonalIconButton(
                                onClick = ::commitTypedExclusions,
                                modifier = Modifier.testTag("rule_editor_excl_add"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = tr(isRu, "Добавить исключение", "Add exclusion"),
                                )
                            }
                        }
                        if (excludedDomains.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                excludedDomains.forEach { excl ->
                                    InputChip(
                                        selected = false,
                                        onClick = { excludedDomains = excludedDomains - excl },
                                        label = { Text(excl, fontFamily = JetBrainsMonoFamily) },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = tr(isRu, "Удалить", "Remove"),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    // 5. Full Installed Android Apps Picker
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { appsExpanded = !appsExpanded }
                                .testTag("rule_editor_apps_toggle"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Apps,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column {
                                        Text(
                                            text = tr(
                                                isRu,
                                                "4. Приложения (${selectedApps.size})",
                                                "4. Android Apps (${selectedApps.size})",
                                            ),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = tr(
                                                isRu,
                                                "Принудительно направлять выбранные приложения через этот сервер",
                                                "Force selected apps through this server",
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (appsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                )
                            }
                        }

                        AnimatedVisibility(visible = appsExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = appSearch,
                                    onValueChange = { appSearch = it },
                                    singleLine = true,
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    label = { Text(tr(isRu, "Поиск приложения", "Search apps")) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("rule_editor_app_search"),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = !onlySelectedApps,
                                        onClick = { onlySelectedApps = false },
                                        label = { Text(tr(isRu, "Все (${installedApps.size})", "All (${installedApps.size})")) },
                                    )
                                    FilterChip(
                                        selected = onlySelectedApps,
                                        onClick = { onlySelectedApps = true },
                                        label = { Text(tr(isRu, "Выбранные (${selectedApps.size})", "Selected (${selectedApps.size})")) },
                                    )
                                }
                                if (isLoadingApps && installedApps.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    }
                                } else {
                                    Surface(
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 260.dp),
                                    ) {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(vertical = 4.dp),
                                        ) {
                                            items(
                                                items = filteredApps,
                                                key = { it.packageName },
                                            ) { app ->
                                                val checked = app.packageName in selectedApps
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            selectedApps = if (checked) {
                                                                selectedApps - app.packageName
                                                            } else {
                                                                selectedApps + app.packageName
                                                            }
                                                        }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    CachedAppIcon(
                                                        packageName = app.packageName,
                                                        size = 32.dp,
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = app.appName,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        Text(
                                                            text = app.packageName,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontFamily = JetBrainsMonoFamily,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Checkbox(
                                                        checked = checked,
                                                        onCheckedChange = { isChecked ->
                                                            selectedApps = if (isChecked) {
                                                                selectedApps + app.packageName
                                                            } else {
                                                                selectedApps - app.packageName
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                    // 5. Per-Rule Custom DNS (IPv4 or DoH) - works standalone and layered on top of another server
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr(isRu, "5. Свой DNS для этого правила (IPv4 / DoH)", "5. Custom DNS for this rule (IPv4 / DoH)"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = tr(
                                isRu,
                                "Можно назначить отдельный IPv4 или DoH DNS конкретным приложениям и доменам - как на основном сервере, так и поверх другого сервера.",
                                "Assign a dedicated IPv4 or DoH DNS to matching apps and domains - standalone on Main server or layered on top of a secondary server.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = customDnsMode == RuleCustomDnsMode.INHERIT,
                                onClick = { customDnsMode = RuleCustomDnsMode.INHERIT },
                                label = { Text(tr(isRu, "Как в VPN", "Default VPN DNS")) },
                                modifier = Modifier.testTag("rule_editor_dns_inherit"),
                            )
                            FilterChip(
                                selected = customDnsMode == RuleCustomDnsMode.IPV4,
                                onClick = {
                                    customDnsMode = RuleCustomDnsMode.IPV4
                                    if (customDnsValue.startsWith("http", ignoreCase = true) || customDnsValue.isBlank()) {
                                        customDnsValue = "1.1.1.1"
                                    }
                                },
                                label = { Text("IPv4 DNS") },
                                modifier = Modifier.testTag("rule_editor_dns_ipv4"),
                            )
                            FilterChip(
                                selected = customDnsMode == RuleCustomDnsMode.DOH,
                                onClick = {
                                    customDnsMode = RuleCustomDnsMode.DOH
                                    if (!customDnsValue.startsWith("http", ignoreCase = true)) {
                                        customDnsValue = "https://dns.adguard-dns.com/dns-query"
                                    }
                                },
                                label = { Text("DoH (HTTPS)") },
                                modifier = Modifier.testTag("rule_editor_dns_doh"),
                            )
                        }

                        if (customDnsMode != RuleCustomDnsMode.INHERIT) {
                            OutlinedTextField(
                                value = customDnsValue,
                                onValueChange = { customDnsValue = it },
                                singleLine = true,
                                isError = !hasValidCustomDns,
                                label = {
                                    Text(
                                        if (customDnsMode == RuleCustomDnsMode.DOH) {
                                            tr(isRu, "URL DoH-сервера", "DoH endpoint URL")
                                        } else {
                                            tr(isRu, "IPv4-адрес DNS", "DNS IPv4 address")
                                        },
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (customDnsMode == RuleCustomDnsMode.DOH) {
                                            "https://dns.adguard-dns.com/dns-query"
                                        } else {
                                            "1.1.1.1 / 9.9.9.9 / 94.140.14.14"
                                        },
                                    )
                                },
                                supportingText = if (!hasValidCustomDns) {
                                    {
                                        Text(
                                            text = if (customDnsMode == RuleCustomDnsMode.DOH) {
                                                tr(isRu, "Укажите корректный HTTPS URL (https://...)", "Enter a valid HTTPS DoH URL (https://...)")
                                            } else {
                                                tr(isRu, "Укажите корректный IPv4-адрес (например 1.1.1.1)", "Enter a valid IPv4 address (e.g. 1.1.1.1)")
                                            },
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                } else {
                                    null
                                },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("rule_editor_custom_dns_input"),
                            )

                            val quickDnsChoices = remember(savedDnsEntries, customDnsMode) {
                                if (customDnsMode == RuleCustomDnsMode.DOH) {
                                    savedDnsEntries.filter { it.urlOrHost.startsWith("https://", ignoreCase = true) }.take(6)
                                } else {
                                    savedDnsEntries.filter { !it.fallbackIpv4.isNullOrBlank() }.take(6)
                                }
                            }
                            if (quickDnsChoices.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    quickDnsChoices.forEach { entry ->
                                        val targetVal = if (customDnsMode == RuleCustomDnsMode.DOH) {
                                            entry.urlOrHost
                                        } else {
                                            entry.fallbackIpv4.orEmpty()
                                        }
                                        AssistChip(
                                            onClick = { customDnsValue = targetVal },
                                            label = { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer actions
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = onDismiss) {
                        Text(tr(isRu, "Отмена", "Cancel"))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = {
                            if (!hasValidCustomDns) return@Button
                            val typedDomains = domainInput.split(',', ';', ' ', '\n')
                                .mapNotNull { DomainEcosystemRegistry.normalizeDomain(it) }
                            val firstBlocked = typedDomains.firstNotNullOfOrNull { dom ->
                                SmartRfRouter.checkDomainVpnOverrideError(
                                    rawDomain = dom,
                                    bypassRegion = bypassRegion,
                                    allowRootOverride = false,
                                )
                            }
                            if (firstBlocked != null) {
                                domainBlockError = firstBlocked
                                return@Button
                            }
                            val finalDomains = (domains + typedDomains).toSet()
                            val finalExclusions = (excludedDomains + excludedInput.split(',', ';', ' ', '\n')
                                .mapNotNull { DomainEcosystemRegistry.normalizeDomain(it) }).toSet()
                            val matchedEntry = savedDnsEntries.firstOrNull {
                                it.urlOrHost.equals(customDnsValue.trim(), ignoreCase = true)
                            }
                            onSave(
                                ServerRoutingRule(
                                    id = initialRule?.id.orEmpty(),
                                    name = ruleName.trim(),
                                    targetServerId = selectedServerId,
                                    targetServerLabel = if (selectedServerId == ServerRoutingRule.TARGET_MAIN_SERVER) {
                                        tr(isRu, "Основной сервер", "Main server")
                                    } else {
                                        selectedServer?.cleanName ?: initialRule?.targetServerLabel.orEmpty()
                                    },
                                    enabled = initialRule?.enabled ?: true,
                                    includeRelatedDomains = includeRelated,
                                    domains = finalDomains,
                                    excludedDomains = finalExclusions,
                                    appPackages = selectedApps,
                                    excludedAppPackages = initialRule?.excludedAppPackages ?: emptySet(),
                                    customDnsMode = customDnsMode,
                                    customDnsValue = if (customDnsMode == RuleCustomDnsMode.INHERIT) "" else customDnsValue.trim(),
                                    customDnsFallbackIpv4 = matchedEntry?.fallbackIpv4.orEmpty(),
                                ),
                            )
                        },
                        enabled = selectedServerId >= ServerRoutingRule.TARGET_MAIN_SERVER &&
                            hasValidCustomDns && (
                            domains.isNotEmpty() ||
                                DomainEcosystemRegistry.normalizeDomain(domainInput) != null ||
                                selectedApps.isNotEmpty()
                            ),
                        modifier = Modifier.testTag("rule_editor_save_button"),
                    ) {
                        Text(tr(isRu, "Сохранить", "Save"))
                    }
                }
        }
    }
}
