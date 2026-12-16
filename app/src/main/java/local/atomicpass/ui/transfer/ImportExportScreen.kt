package local.atomicpass.ui.transfer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import local.atomicpass.R
import local.atomicpass.crypto.CsvImportData
import local.atomicpass.crypto.MigrationPayloadData
import local.atomicpass.data.transfer.ImportExportManager
import local.atomicpass.data.transfer.ImportMapper
import local.atomicpass.data.transfer.ImportPlan

/**
 * Pantalla de importación y exportación (fase 7).
 *
 * - Importar CSV (Bitwarden, Proton Pass, Google Password Manager o
 *   genérico) con vista previa, errores por fila y omisión de duplicados.
 * - Importar códigos desde el QR de migración de Google Authenticator.
 * - Exportar cifrado (APBK v2, contraseña independiente) o CSV sin
 *   cifrar (advertencia explícita + biometría fuerte).
 */
@Composable
fun ImportExportScreen(
    transferManager: ImportExportManager,
    pendingMigrationUri: String?,
    onMigrationUriConsumed: () -> Unit,
    onScanMigration: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var busy by remember { mutableStateOf(false) }

    // Datos en revisión (uno u otro, nunca ambos a la vez).
    var csvData by remember { mutableStateOf<CsvImportData?>(null) }
    var migrationData by remember { mutableStateOf<MigrationPayloadData?>(null) }
    var skipDuplicates by rememberSaveable { mutableStateOf(true) }
    var plan by remember { mutableStateOf<ImportPlan?>(null) }

    var showExportEncryptedDialog by remember { mutableStateOf(false) }
    var showExportCsvWarning by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<CharArray?>(null) }

    // Mensajes pre-resueltos en composición (stringResource es consciente
    // de la configuración); los parámetros se insertan con String.format.
    val msgErrorTemplate = stringResource(R.string.import_export_error_toast)
    val msgImportSuccess = stringResource(R.string.import_success)
    val msgExportSuccess = stringResource(R.string.export_success)
    val msgBiometricUnavailable = stringResource(R.string.export_biometric_unavailable)
    val msgBiometricTitle = stringResource(R.string.export_biometric_title)
    val msgBiometricSubtitle = stringResource(R.string.export_biometric_subtitle)

    fun showError(message: String?) {
        scope.launch {
            snackbarHostState.showSnackbar(msgErrorTemplate.format(message ?: "desconocido"))
        }
    }

    fun showDone(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    // Selector de CSV (SAF). "*/*" evita que proveedores con mimetypes
    // raros oculten el archivo.
    val pickCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    csvData = transferManager.parseCsv(uri)
                    migrationData = null
                } catch (e: Exception) {
                    showError(e.message)
                } finally {
                    busy = false
                }
            }
        }
    }

    // QR de migración devuelto por el escáner.
    LaunchedEffect(pendingMigrationUri) {
        val migrationUri = pendingMigrationUri
        if (migrationUri != null) {
            onMigrationUriConsumed()
            busy = true
            try {
                migrationData = transferManager.parseMigration(migrationUri)
                csvData = null
            } catch (e: Exception) {
                showError(e.message)
            } finally {
                busy = false
            }
        }
    }

    // Plan de importación (se reconstruye al cambiar el CSV o los duplicados).
    LaunchedEffect(csvData, migrationData, skipDuplicates) {
        val csv = csvData
        val migration = migrationData
        plan = when {
            csv != null -> transferManager.buildCsvPlan(csv, skipDuplicates)
            migration != null -> transferManager.buildMigrationPlan(migration, skipDuplicates)
            else -> null
        }
    }

    // Exportación cifrada: CreateDocument sugerido .apbk
    val exportApbk = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            // La contraseña vive solo en el diálogo; se recupera del estado
            // guardado al confirmar (ver diálogo).
            val password = pendingExportPassword
            if (password == null) {
                showError("Introduce de nuevo la contraseña")
                return@rememberLauncherForActivityResult
            }
            busy = true
            scope.launch {
                try {
                    transferManager.exportEncrypted(uri, password.copyOf())
                    showDone(msgExportSuccess)
                } catch (e: Exception) {
                    showError(e.message)
                } finally {
                    password.fill('\u0000')
                    pendingExportPassword = null
                    busy = false
                }
            }
        }
    }

    // Exportación CSV: CreateDocument sugerido .csv (tras biometría).
    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            busy = true
            scope.launch {
                try {
                    transferManager.exportCsv(uri)
                    showDone(msgExportSuccess)
                } catch (e: Exception) {
                    showError(e.message)
                } finally {
                    busy = false
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_export_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (busy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            ImportSection(
                onPickCsv = { pickCsv.launch(arrayOf("*/*")) },
                onScanMigration = onScanMigration,
                migrationBatch = migrationData?.let {
                    if (it.batchSize > 1) it.batchSize to (it.batchIndex + 1) else null
                }
            )

            HorizontalDivider()

            ExportSection(
                onExportEncrypted = { showExportEncryptedDialog = true },
                onExportCsv = { showExportCsvWarning = true }
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // -------------------------------------------------------------------
    // Diálogo de vista previa de importación
    // -------------------------------------------------------------------
    val currentCsv = csvData
    val currentMigration = migrationData
    val currentPlan = plan
    if (currentCsv != null || currentMigration != null) {
        ImportPreviewDialog(
            plan = currentPlan,
            isMigration = currentMigration != null,
            migration = currentMigration,
            skipDuplicates = skipDuplicates,
            onSkipDuplicatesChange = { skipDuplicates = it },
            onDismiss = {
                csvData = null
                migrationData = null
                plan = null
            },
            onConfirm = {
                val toApply = currentPlan
                if (toApply != null && toApply.importableCount > 0) {
                    busy = true
                    scope.launch {
                        try {
                            transferManager.applyImport(toApply)
                            showDone(msgImportSuccess.format(toApply.importableCount))
                        } catch (e: Exception) {
                            showError(e.message)
                        } finally {
                            csvData = null
                            migrationData = null
                            plan = null
                            busy = false
                        }
                    }
                }
            }
        )
    }

    // -------------------------------------------------------------------
    // Diálogos de exportación
    // -------------------------------------------------------------------
    if (showExportEncryptedDialog) {
        ExportEncryptedDialog(
            onDismiss = { showExportEncryptedDialog = false },
            onConfirm = { password ->
                showExportEncryptedDialog = false
                pendingExportPassword = password
                exportApbk.launch(transferManager.buildExportFileName(isCsv = false))
            }
        )
    }

    val fragmentActivity = context as? FragmentActivity
    if (showExportCsvWarning) {
        AlertDialog(
            onDismissRequest = { showExportCsvWarning = false },
            title = { Text(stringResource(R.string.export_csv_warning_title)) },
            text = { Text(stringResource(R.string.export_csv_warning_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExportCsvWarning = false
                        if (fragmentActivity == null) {
                            showError(msgBiometricUnavailable)
                            return@TextButton
                        }
                        val canBiometric = ContextCompat.getSystemService(
                            fragmentActivity, BiometricManager::class.java
                        )?.canAuthenticate(
                            BiometricManager.Authenticators.BIOMETRIC_STRONG
                        ) == BiometricManager.BIOMETRIC_SUCCESS
                        if (!canBiometric) {
                            showError(msgBiometricUnavailable)
                            return@TextButton
                        }
                        val prompt = BiometricPrompt(
                            fragmentActivity,
                            ContextCompat.getMainExecutor(fragmentActivity),
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(
                                    result: BiometricPrompt.AuthenticationResult
                                ) {
                                    exportCsv.launch(
                                        transferManager.buildExportFileName(isCsv = true)
                                    )
                                }
                            }
                        )
                        val info = BiometricPrompt.PromptInfo.Builder()
                            .setTitle(msgBiometricTitle)
                            .setSubtitle(msgBiometricSubtitle)
                            .setAllowedAuthenticators(
                                BiometricManager.Authenticators.BIOMETRIC_STRONG
                            )
                            .build()
                        prompt.authenticate(info)
                    }
                ) { Text(stringResource(R.string.export_csv_warning_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showExportCsvWarning = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

/** Contraseña de exportación en tránsito entre el diálogo y el SAF:
 *  vive solo en estado de composición y se borra tras cada uso. */

// ---------------------------------------------------------------------------
// Secciones de la pantalla
// ---------------------------------------------------------------------------

@Composable
private fun ImportSection(
    onPickCsv: () -> Unit,
    onScanMigration: () -> Unit,
    migrationBatch: Pair<Int, Int>?
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.import_section_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = stringResource(R.string.import_supported_formats),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onPickCsv, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.import_csv_button))
        }
        OutlinedButton(onClick = onScanMigration, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.import_migration_button))
        }
        if (migrationBatch != null) {
            Text(
                text = stringResource(
                    R.string.import_migration_batch,
                    migrationBatch.second, migrationBatch.first
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

@Composable
private fun ExportSection(
    onExportEncrypted: () -> Unit,
    onExportCsv: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.export_section_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.export_encrypted_summary), style = MaterialTheme.typography.bodySmall)
                Button(onClick = onExportEncrypted, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.export_encrypted_button))
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.export_csv_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.export_csv_button))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Diálogo de vista previa de importación
// ---------------------------------------------------------------------------

@Composable
private fun ImportPreviewDialog(
    plan: ImportPlan?,
    isMigration: Boolean,
    migration: MigrationPayloadData?,
    skipDuplicates: Boolean,
    onSkipDuplicatesChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_preview_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (plan == null) {
                    CircularProgressIndicator()
                    return@Column
                }
                if (!isMigration) {
                    Text(
                        text = stringResource(R.string.import_preview_format, "CSV"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(stringResource(R.string.import_preview_importable, plan.importableCount))
                Text(stringResource(R.string.import_preview_new_folders, plan.foldersToCreate.size))
                if (plan.duplicateCount > 0) {
                    Text(stringResource(R.string.import_preview_duplicates, plan.duplicateCount))
                }
                if (plan.warningCount > 0) {
                    Text(stringResource(R.string.import_preview_warnings, plan.warningCount))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = skipDuplicates,
                        onCheckedChange = onSkipDuplicatesChange
                    )
                    Text(stringResource(R.string.import_skip_duplicates))
                }
                if (plan.errorLines.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.import_preview_errors_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Column(
                        modifier = Modifier
                            .height(140.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        plan.errorLines.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = plan != null && plan.importableCount > 0
            ) {
                Text(
                    if (plan != null && plan.importableCount > 0) {
                        stringResource(R.string.import_button, plan.importableCount)
                    } else {
                        stringResource(R.string.import_nothing_to_import)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

// ---------------------------------------------------------------------------
// Diálogo de contraseña de exportación cifrada
// ---------------------------------------------------------------------------

@Composable
private fun ExportEncryptedDialog(
    onDismiss: () -> Unit,
    onConfirm: (CharArray) -> Unit
) {
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var visibility by rememberSaveable { mutableStateOf(false) }

    val tooShort = password.length < 8
    val mismatch = confirm.isNotEmpty() && password != confirm
    val valid = password.length >= 8 && password == confirm

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.export_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.export_password_message),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.export_password_hint)) },
                    singleLine = true,
                    isError = tooShort,
                    visualTransformation = if (visibility) {
                        androidx.compose.ui.text.input.VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { visibility = !visibility }) {
                            Icon(
                                imageVector = if (visibility) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = stringResource(
                                    if (visibility) {
                                        R.string.action_hide_password
                                    } else {
                                        R.string.action_show_password
                                    }
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.export_password_confirm_hint)) },
                    singleLine = true,
                    isError = mismatch,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (tooShort) {
                    Text(
                        text = stringResource(R.string.export_password_too_short),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (mismatch) {
                    Text(
                        text = stringResource(R.string.export_password_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val chars = password.toCharArray()
                    password = ""
                    confirm = ""
                    onConfirm(chars)
                },
                enabled = valid
            ) { Text(stringResource(R.string.export_button_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
