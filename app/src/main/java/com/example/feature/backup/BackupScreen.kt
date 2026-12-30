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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import java.io.ByteArrayOutputStream

private const val MAX_BACKUP_FILE_BYTES = 5 * 1024 * 1024

/**
 * Handles SAF file and clipboard export/import for full client backups (with optional AES-256-GCM encryption),
 * official JSON, and raw tokens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    hapticEngine: HapticEngine,
    backupPassphrase: String = "",
    onBackupPassphraseChange: (String) -> Unit = {},
    pendingEncryptedImportText: String? = null,
    onDismissEncryptedImport: () -> Unit = {},
    onStorePendingFilePayload: ((String?) -> Unit)? = null,
    onConsumePendingFilePayload: (() -> String?)? = null,
    onExportBackup: (passphrase: String?, onReady: (String) -> Unit) -> Unit,
    onExportOfficialBackup: ((String) -> Unit) -> Unit,
    onExportRawTokens: ((String) -> Unit) -> Unit = {},
    onImportBackup: (jsonText: String, passphrase: String?) -> Unit,
    onShowMessage: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isRu = LocalIsRussian.current
    val coroutineScope = rememberCoroutineScope()
    var backupJsonInput by remember { mutableStateOf("") }
    var localPendingFilePayload by remember { mutableStateOf<String?>(null) }
    fun storeFilePayload(payload: String?) {
        if (onStorePendingFilePayload != null) {
            onStorePendingFilePayload(payload)
        } else {
            localPendingFilePayload = payload
        }
    }
    fun consumeFilePayload(): String? {
        return if (onConsumePendingFilePayload != null) {
            onConsumePendingFilePayload()
        } else {
            val payload = localPendingFilePayload
            localPendingFilePayload = null
            payload
        }
    }
    var exportPassVisible by remember { mutableStateOf(false) }
    var importPassInput by remember(pendingEncryptedImportText) { mutableStateOf("") }
    var importPassVisible by remember { mutableStateOf(false) }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val payload = consumeFilePayload()
        if (uri != null && payload != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open output stream")
                    }
                }
                res.onSuccess {
                    onShowMessage(context.getString(R.string.backup_saved_msg))
                }.onFailure { err ->
                    onShowMessage(context.getString(R.string.backup_write_error, err.message.orEmpty()))
                }
            }
        }
    }

    val saveTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val payload = consumeFilePayload()
        if (uri != null && payload != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open output stream")
                    }
                }
                res.onSuccess {
                    onShowMessage(context.getString(R.string.backup_tokens_saved_msg))
                }.onFailure { err ->
                    onShowMessage(context.getString(R.string.backup_write_error, err.message.orEmpty()))
                }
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
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            var total = 0
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > MAX_BACKUP_FILE_BYTES) {
                                    error(tr(isRu, "Файл превышает лимит 5 МБ", "File exceeds 5 MB limit"))
                                }
                                out.write(buf, 0, read)
                            }
                            out.toString(Charsets.UTF_8.name())
                        } ?: error("Cannot open input stream")
                    }
                }
                res.onSuccess { content ->
                    if (content.isBlank()) {
                        onShowMessage(context.getString(R.string.backup_file_empty_msg))
                    } else {
                        backupJsonInput = content.take(200_000)
                        onImportBackup(content, null)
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
                .imePadding()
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
                            text = tr("1. Полная копия (JSON / AES-256-GCM)", "1. Full client backup (JSON / AES-256-GCM)"),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = tr(
                                "Задайте пароль, чтобы зашифровать копию (AES-256-GCM) вместе с токенами и паролем точки доступа. Без пароля секреты автоматически вырезаются из открытого JSON.",
                                "Set a passphrase to encrypt the backup (AES-256-GCM) with all tokens and hotspot password. Without a passphrase, secrets are stripped from plaintext JSON.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = backupPassphrase,
                            onValueChange = onBackupPassphraseChange,
                            label = { Text(tr("Пароль шифрования (опционально)", "Encryption passphrase (optional)")) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            visualTransformation = if (exportPassVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { exportPassVisible = !exportPassVisible },
                                    modifier = Modifier.testTag("backup_passphrase_visibility"),
                                ) {
                                    Icon(
                                        imageVector = if (exportPassVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = tr("Показать или скрыть пароль", "Show or hide passphrase"),
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("backup_export_passphrase_input"),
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
                                    val pass = backupPassphrase.trim().ifBlank { null }
                                    onExportBackup(pass) { json ->
                                        backupJsonInput = json
                                        storeFilePayload(json)
                                        saveJsonLauncher.launch(
                                            if (pass != null) "fptn_backup_encrypted.json" else "fptn_backup.json",
                                        )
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
                                    val pass = backupPassphrase.trim().ifBlank { null }
                                    onExportBackup(pass) { json ->
                                        backupJsonInput = json
                                        ClipboardHelper.copyText(context, "FPTN Backup", json, isSensitive = true)
                                        onShowMessage(tr(isRu, "Резервная копия скопирована", "Backup copied to clipboard"))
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
                                        storeFilePayload(json)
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
                                        ClipboardHelper.copyText(context, "FPTN Official Backup", json, isSensitive = true)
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
                                        storeFilePayload(raw)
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
                                        ClipboardHelper.copyText(context, "FPTN Tokens", raw, isSensitive = true)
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
                            "Поддерживаются зашифрованные и обычные полные копии, JSON официального FPTN и списки токенов.",
                            "Supports encrypted and plain full backups, official FPTN JSON, and raw token lists.",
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
                                onImportBackup(backupJsonInput, null)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }

    if (pendingEncryptedImportText != null) {
        AlertDialog(
            onDismissRequest = onDismissEncryptedImport,
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            title = { Text(tr("Зашифрованная копия", "Encrypted backup")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = tr(
                            "Введите пароль, указанный при создании этой резервной копии.",
                            "Enter the passphrase used when creating this backup.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = importPassInput,
                        onValueChange = { importPassInput = it },
                        label = { Text(tr("Пароль", "Passphrase")) },
                        singleLine = true,
                        visualTransformation = if (importPassVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { importPassVisible = !importPassVisible }) {
                                Icon(
                                    imageVector = if (importPassVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = tr("Показать или скрыть пароль", "Show or hide passphrase"),
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("backup_import_passphrase_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = importPassInput.isNotBlank(),
                    onClick = {
                        hapticEngine.performConfirm(view)
                        onImportBackup(pendingEncryptedImportText, importPassInput)
                    },
                    modifier = Modifier.testTag("backup_import_passphrase_confirm"),
                ) {
                    Text(tr("Расшифровать", "Decrypt"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissEncryptedImport,
                    modifier = Modifier.testTag("backup_import_passphrase_cancel"),
                ) {
                    Text(tr("Отмена", "Cancel"))
                }
            },
        )
    }
}
