package com.example.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.data.repository.BackupCodec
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
import com.example.core.ui.components.SettingsDivider
import com.example.core.ui.components.UnifiedActionButton
import com.example.core.ui.components.UnifiedButtonStyle
import com.example.core.ui.components.UnifiedCard
import com.example.core.ui.localization.LocalIsRussian
import com.example.core.ui.localization.tr
import com.example.core.ui.theme.JetBrainsMonoFamily
import com.example.feature.onboarding.tourAnchor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles SAF file and clipboard export/import for full client backups, official JSON, and raw tokens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    hapticEngine: HapticEngine,
    onExportBackup: (String?, (String) -> Unit) -> Unit,
    onExportOfficialBackup: ((String) -> Unit) -> Unit,
    onExportRawTokens: ((String) -> Unit) -> Unit = {},
    onImportBackup: (String, String?) -> Unit,
    onShowMessage: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isRu = LocalIsRussian.current
    val coroutineScope = rememberCoroutineScope()
    var backupJsonInput by remember { mutableStateOf("") }
    var backupPassphrase by remember { mutableStateOf("") }
    var showBackupPassphrase by remember { mutableStateOf(false) }
    var pendingEncryptedImportText by rememberSaveable { mutableStateOf<String?>(null) }
    var decryptPassphraseInput by remember { mutableStateOf("") }
    var pendingFilePayload by remember { mutableStateOf<String?>(null) }
    var pendingExportKind by rememberSaveable { mutableStateOf<String?>(null) }

    fun triggerImport(rawContent: String) {
        if (BackupCodec.isEncryptedBackup(rawContent)) {
            val existingPass = backupPassphrase.trim()
            if (existingPass.isNotEmpty()) {
                onImportBackup(rawContent, existingPass)
            } else {
                decryptPassphraseInput = ""
                pendingEncryptedImportText = rawContent
            }
        } else {
            onImportBackup(rawContent, null)
        }
    }

    fun writePayloadToUri(uri: android.net.Uri, payload: String, successResId: Int) {
        coroutineScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open output stream")
                }
            }
            res.onSuccess {
                onShowMessage(context.getString(successResId))
            }.onFailure { err ->
                onShowMessage(context.getString(R.string.backup_write_error, err.message.orEmpty()))
            }
        }
    }

    fun resolvePendingPayload(kind: String?, cached: String?, onReady: (String) -> Unit) {
        if (cached != null) {
            onReady(cached)
            return
        }
        when (kind) {
            "FULL" -> onExportBackup(backupPassphrase.trim().ifEmpty { null }) { json -> onReady(json) }
            "OFFICIAL" -> onExportOfficialBackup { json -> onReady(json) }
            "TOKENS" -> onExportRawTokens { raw -> if (raw.isNotBlank()) onReady(raw) }
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val cachedPayload = pendingFilePayload
        val exportKind = pendingExportKind
        pendingFilePayload = null
        pendingExportKind = null
        if (uri != null) {
            resolvePendingPayload(exportKind, cachedPayload) { payload ->
                writePayloadToUri(uri, payload, R.string.backup_saved_msg)
            }
        }
    }

    val saveTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val cachedPayload = pendingFilePayload
        val exportKind = pendingExportKind
        pendingFilePayload = null
        pendingExportKind = null
        if (uri != null) {
            resolvePendingPayload(exportKind ?: "TOKENS", cachedPayload) { payload ->
                writePayloadToUri(uri, payload, R.string.backup_tokens_saved_msg)
            }
        }
    }

    val openBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val maxImportBytes = 4 * 1024 * 1024
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > maxImportBytes) {
                                    error("File exceeds 4 MB limit")
                                }
                                out.write(buf, 0, n)
                            }
                            out.toString(Charsets.UTF_8.name())
                        } ?: error("Cannot open input stream")
                    }
                }
                res.onSuccess { content ->
                    if (content.isBlank()) {
                        onShowMessage(context.getString(R.string.backup_file_empty_msg))
                    } else {
                        backupJsonInput = content
                        triggerImport(content)
                    }
                }.onFailure { err ->
                    onShowMessage(context.getString(R.string.backup_read_error, err.message.orEmpty()))
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_backup_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            onNavigateBack()
                        },
                        modifier = Modifier.testTag("backup_back_button"),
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                UnifiedCard(
                    contentPadding = PaddingValues(18.dp),
                ) {
                    Text(
                        text = tr("Экспорт данных", "Export data"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = tr(
                            "Сохраните в файл или скопируйте в буфер обмена.",
                            "Save to a file or copy to the clipboard.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tourAnchor("backup_full_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = tr("1. Полная копия (JSON / AES-256)", "1. Full client backup (JSON / AES-256)"),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = tr(
                                "Задайте пароль (от 4 символов), чтобы зашифровать токены и пароль точки доступа через AES-256-GCM. Без пароля сохраняются только настройки — токены и пароли автоматически вырезаются.",
                                "Set a passphrase (4+ chars) to encrypt tokens and hotspot password with AES-256-GCM. Without a passphrase, only settings are exported and all secrets are stripped.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = backupPassphrase,
                            onValueChange = { backupPassphrase = it },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { showBackupPassphrase = !showBackupPassphrase }) {
                                    Icon(
                                        imageVector = if (showBackupPassphrase) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = tr("Показать или скрыть пароль", "Show or hide passphrase"),
                                    )
                                }
                            },
                            visualTransformation = if (showBackupPassphrase) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            label = {
                                Text(tr("Пароль шифрования (опционально)", "Encryption passphrase (optional)"))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_passphrase_input"),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            UnifiedActionButton(
                                label = tr("В файл", "To file"),
                                icon = Icons.Rounded.SaveAlt,
                                style = UnifiedButtonStyle.PRIMARY,
                                testTag = "backup_export_file_v8_button",
                                onClick = {
                                    hapticEngine.performSuccess(view)
                                    val pass = backupPassphrase.trim().ifEmpty { null }
                                    onExportBackup(pass) { json ->
                                        backupJsonInput = json
                                        pendingFilePayload = json
                                        pendingExportKind = "FULL"
                                        val fileName = if (pass != null) "fptn_backup_encrypted.json" else "fptn_settings_backup.json"
                                        saveJsonLauncher.launch(fileName)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            UnifiedActionButton(
                                label = tr("Копировать", "Copy"),
                                icon = Icons.Rounded.ContentCopy,
                                style = UnifiedButtonStyle.OUTLINED,
                                testTag = "backup_export_button",
                                onClick = {
                                    hapticEngine.performSuccess(view)
                                    val pass = backupPassphrase.trim().ifEmpty { null }
                                    onExportBackup(pass) { json ->
                                        backupJsonInput = json
                                        ClipboardHelper.copyText(context, "FPTN Backup", json)
                                        onShowMessage(
                                            if (pass != null) {
                                                tr(isRu, "Зашифрованная копия (AES-256) скопирована", "Encrypted backup (AES-256) copied")
                                            } else {
                                                tr(isRu, "Настройки скопированы (без секретов)", "Settings backup copied (secrets redacted)")
                                            },
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    SettingsDivider()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .tourAnchor("backup_fptn_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = tr("2. Формат официального FPTN (JSON)", "2. Official FPTN format (JSON)"),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            UnifiedActionButton(
                                label = tr("В файл", "To file"),
                                icon = Icons.Rounded.SaveAlt,
                                style = UnifiedButtonStyle.TONAL,
                                testTag = "backup_export_file_official_button",
                                onClick = {
                                    hapticEngine.performSuccess(view)
                                    onExportOfficialBackup { json ->
                                        backupJsonInput = json
                                        pendingFilePayload = json
                                        pendingExportKind = "OFFICIAL"
                                        saveJsonLauncher.launch("fptn_official.json")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            UnifiedActionButton(
                                label = tr("Копировать", "Copy"),
                                icon = Icons.Rounded.Share,
                                style = UnifiedButtonStyle.OUTLINED,
                                testTag = "backup_export_official_button",
                                onClick = {
                                    hapticEngine.performSuccess(view)
                                    onExportOfficialBackup { json ->
                                        backupJsonInput = json
                                        ClipboardHelper.copyText(context, "FPTN Official Backup", json)
                                        onShowMessage(tr(isRu, "Копия в формате FPTN скопирована", "Official FPTN backup copied"))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    SettingsDivider()

                    Text(
                        text = tr("3. Список токенов (TXT)", "3. Token list (TXT)"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        UnifiedActionButton(
                            label = tr("В файл", "To file"),
                            icon = Icons.Rounded.Key,
                            style = UnifiedButtonStyle.TONAL,
                            testTag = "backup_export_file_tokens_button",
                            onClick = {
                                hapticEngine.performSuccess(view)
                                onExportRawTokens { raw ->
                                    if (raw.isBlank()) {
                                        onShowMessage(tr(isRu, "Нет сохранённых токенов", "No saved tokens"))
                                    } else {
                                        backupJsonInput = raw
                                        pendingFilePayload = raw
                                        pendingExportKind = "TOKENS"
                                        saveTextLauncher.launch("fptn_tokens.txt")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        UnifiedActionButton(
                            label = tr("Копировать", "Copy"),
                            icon = Icons.Rounded.ContentCopy,
                            style = UnifiedButtonStyle.OUTLINED,
                            testTag = "backup_export_tokens_button",
                            onClick = {
                                hapticEngine.performSuccess(view)
                                onExportRawTokens { raw ->
                                    if (raw.isBlank()) {
                                        onShowMessage(tr(isRu, "Нет сохранённых токенов", "No saved tokens"))
                                    } else {
                                        backupJsonInput = raw
                                        ClipboardHelper.copyText(context, "FPTN Tokens", raw)
                                        onShowMessage(tr(isRu, "Токены скопированы", "Tokens copied to clipboard"))
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                UnifiedCard(
                    contentPadding = PaddingValues(18.dp),
                ) {
                    Text(
                        text = tr("Восстановление", "Restore"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = tr(
                            "Поддерживаются полные копии, JSON официального FPTN и списки токенов.",
                            "Supports full client backups, official FPTN JSON, and raw token lists.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    UnifiedActionButton(
                        label = tr("Выбрать файл", "Choose file"),
                        icon = Icons.Rounded.FileOpen,
                        style = UnifiedButtonStyle.PRIMARY,
                        testTag = "backup_import_file_button",
                        onClick = {
                            hapticEngine.performNavigationClick(view)
                            openBackupFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = backupJsonInput,
                        onValueChange = { backupJsonInput = it },
                        label = { Text(tr("JSON копии или токены", "Backup JSON or tokens")) },
                        minLines = 4,
                        maxLines = 8,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_json_input"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        UnifiedActionButton(
                            label = tr("Вставить", "Paste"),
                            icon = Icons.Rounded.ContentPaste,
                            style = UnifiedButtonStyle.OUTLINED,
                            testTag = "backup_paste_button",
                            onClick = {
                                hapticEngine.performNavigationClick(view)
                                val pasted = ClipboardHelper.readText(context)
                                if (pasted.isNotBlank()) backupJsonInput = pasted
                            },
                            modifier = Modifier.weight(1f),
                        )
                        UnifiedActionButton(
                            label = tr("Восстановить", "Restore"),
                            style = UnifiedButtonStyle.TONAL,
                            enabled = backupJsonInput.isNotBlank(),
                            testTag = "backup_import_button",
                            onClick = {
                                hapticEngine.performSuccess(view)
                                triggerImport(backupJsonInput)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }

    pendingEncryptedImportText?.let { encryptedText ->
        AlertDialog(
            onDismissRequest = { pendingEncryptedImportText = null },
            title = { Text(tr("Пароль резервной копии", "Backup passphrase")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr(
                            "Эта копия зашифрована (AES-256-GCM). Введите пароль, заданный при экспорте.",
                            "This backup is encrypted (AES-256-GCM). Enter the passphrase used during export.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = decryptPassphraseInput,
                        onValueChange = { decryptPassphraseInput = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text(tr("Пароль", "Passphrase")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_decrypt_passphrase_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = decryptPassphraseInput.isNotBlank(),
                    onClick = {
                        val pass = decryptPassphraseInput.trim()
                        pendingEncryptedImportText = null
                        decryptPassphraseInput = ""
                        onImportBackup(encryptedText, pass)
                    },
                ) {
                    Text(tr("Расшифровать", "Decrypt"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingEncryptedImportText = null
                        decryptPassphraseInput = ""
                    },
                ) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }
}
