package local.atomicpass.ui.vault.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.text.format.Formatter
import local.atomicpass.R
import local.atomicpass.data.backup.BackupManager
import local.atomicpass.data.backup.BackupQueryHelper
import local.atomicpass.data.backup.BackupQueryHelper.BackupFileInfo
import local.atomicpass.data.backup.BackupState
import local.atomicpass.data.backup.RestorePreview
import local.atomicpass.ui.vault.VaultViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupSettingsScreen(
    viewModel: VaultViewModel,
    backupManager: BackupManager,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Estado local
    var showRestoreDialog by remember { mutableStateOf(false) }
    var selectedBackupUri by remember { mutableStateOf<Uri?>(null) }
    var restoreMode by remember { mutableStateOf(RestoreMode.SAME_VAULT) }
    var masterPasswordForRestore by remember { mutableStateOf("") }
    var restorePreview by remember { mutableStateOf<RestorePreview?>(null) }
    var showDeleteBackupDialog by remember { mutableStateOf(false) }
    var backupToDelete by remember { mutableStateOf<Uri?>(null) }
    var showGuideDialog by remember { mutableStateOf(false) }
    val activity = (context as Activity)

    // Selector SAF
    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        backupManager.handlePickFolderResult(result.resultCode, result.data)
    }

    // Observar estado del BackupManager
    val backupState by backupManager.state.collectAsState()

    // Mostrar Snackbars según estado
    val successMsg = stringResource(R.string.backup_created_toast, "")
    val errorMsgPrefix = stringResource(R.string.backup_error_toast, "")
    val folderSelectedMsg = stringResource(R.string.backup_folder_summary)
    val noFolderMsg = stringResource(R.string.backup_no_folder_toast)
    val vaultLockedMsg = stringResource(R.string.backup_vault_locked_toast)
    val deleteErrorMsg = stringResource(R.string.backup_error_toast, "No se pudo eliminar")

    LaunchedEffect(backupState) {
        val state = backupState
        when (state) {
            is BackupState.Success -> {
                val uri = state.uri
                snackbarHostState.showSnackbar(
                    message = successMsg.replace("%1\$s", uri.lastPathSegment ?: "")
                )
            }
            is BackupState.Error -> {
                snackbarHostState.showSnackbar(
                    message = errorMsgPrefix.replace("%1\$s", state.message)
                )
            }
            is BackupState.FolderSelected -> {
                snackbarHostState.showSnackbar(
                    message = folderSelectedMsg
                )
            }
            else -> { /* Idle, Creating, Restoring: no hay snackbar */ }
        }
    }

    val folderUri = backupManager.getBackupFolderUri()
    val sdf = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            // Sección: Carpeta de respaldos
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.backup_folder_title),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                folderUri?.let { getFolderDisplayName(context, it) } ?: stringResource(R.string.backup_folder_not_set),
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (folderUri != null) {
                            IconButton(onClick = { pickFolderLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) }) {
                                Icon(
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = stringResource(R.string.action_open_folder)
                                )
                            }
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { pickFolderLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = ""
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(end = 8.dp))
                            Text(
                                if (folderUri == null) {
                                    stringResource(R.string.action_choose_folder)
                                } else {
                                    stringResource(R.string.action_open_folder)
                                }
                            )
                        }
                        if (folderUri != null) {
                            TextButton(
                                onClick = { backupManager.clearBackupFolder() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.action_clear_folder))
                            }
                        }
                    }
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(16.dp))

            // Sección: Crear respaldo
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                stringResource(R.string.action_create_item).replace("elemento", "respaldo"),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                stringResource(R.string.backup_folder_summary),
                                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (backupState is BackupState.Creating) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 12.dp))
                    Button(
                        onClick = {
                            if (folderUri == null) {
                                scope.launch { snackbarHostState.showSnackbar(message = noFolderMsg) }
                            } else if (!viewModel.vaultManager.isUnlocked()) {
                                scope.launch { snackbarHostState.showSnackbar(message = vaultLockedMsg) }
                            } else {
                                scope.launch(Dispatchers.IO) {
                                    try {
                                        backupManager.createBackup()
                                    } catch (_: Exception) {
                                        // Snackbar se muestra via estado
                                    }
                                }
                            }
                        },
                        enabled = folderUri != null && viewModel.vaultManager.isUnlocked() && backupState !is BackupState.Creating,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (backupState is BackupState.Creating) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
                            Text(stringResource(R.string.backup_creating))
                        } else {
                            Icon(
                                imageVector = Icons.Filled.CloudUpload,
                                contentDescription = ""
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(end = 8.dp))
                            Text(stringResource(R.string.backup_create_button))
                        }
                    }
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(16.dp))

            // Sección: Lista de respaldos
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.backup_list_title), fontWeight = FontWeight.Bold)
                        IconButton(onClick = { /* TODO: refresh */ }) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.action_refresh)
                            )
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

                    if (folderUri == null) {
                        Text(
                            stringResource(R.string.backup_list_empty),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(16.dp)
                        )
                    } else {
                        BackupListContent(
                            folderUri = folderUri,
                            context = context,
                            sdf = sdf,
                            backupManager = backupManager,
                            onRestoreClick = { uri, preview ->
                                selectedBackupUri = uri
                                restorePreview = preview
                                showRestoreDialog = true
                            },
                            onDeleteClick = { uri ->
                                backupToDelete = uri
                                showDeleteBackupDialog = true
                            }
                        )
                    }
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(16.dp))

            // Sección: Retención
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.backup_retention_title),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.backup_retention_summary, BackupManager.DEFAULT_RETENTION),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(16.dp))

            // Guía
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 4.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "",
                                tint = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(end = 8.dp))
                            Text(
                                stringResource(R.string.action_view_guide),
                                fontWeight = FontWeight.Bold,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))
                    Text(
                        stringResource(R.string.backup_guide_text),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }

    // Diálogo: Restaurar
    if (showRestoreDialog) {
        val preview = restorePreview!!
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text(stringResource(R.string.confirm_restore_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.confirm_restore_message))
                    if (preview.hasWarnings) {
                        Text(
                            stringResource(R.string.confirm_restore_warning, buildWarningsText(preview)),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        stringResource(R.string.backup_preview_title),
                        fontWeight = FontWeight.Bold
                    )
                    Text(stringResource(R.string.backup_preview_created, sdf.format(Date(preview.createdAt))))
                    Text(stringResource(R.string.backup_preview_vault_id, preview.vaultId))
                    Text(stringResource(R.string.backup_preview_items, preview.totalItems))
                    Text(stringResource(R.string.backup_preview_active, preview.activeItems))
                    Text(stringResource(R.string.backup_preview_trashed, preview.trashedItems))
                    Text(stringResource(R.string.backup_preview_favorites, preview.favoriteItems))
                    Text(stringResource(R.string.backup_preview_folders, preview.folderCount))

                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))

                    Text(
                        if (restoreMode == RestoreMode.SAME_VAULT)
                            stringResource(R.string.backup_restore_same_vault)
                        else
                            stringResource(R.string.backup_restore_new_vault),
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = restoreMode == RestoreMode.SAME_VAULT,
                            onClick = { restoreMode = RestoreMode.SAME_VAULT },
                            modifier = Modifier.weight(1f)
                        )
                        Text(stringResource(R.string.backup_restore_same_vault), modifier = Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = restoreMode == RestoreMode.NEW_VAULT,
                            onClick = { restoreMode = RestoreMode.NEW_VAULT },
                            modifier = Modifier.weight(1f)
                        )
                        Text(stringResource(R.string.backup_restore_new_vault), modifier = Modifier.weight(1f))
                    }
                    if (restoreMode == RestoreMode.NEW_VAULT) {
                        OutlinedTextField(
                            value = masterPasswordForRestore,
                            onValueChange = { masterPasswordForRestore = it },
                            label = { Text(stringResource(R.string.label_master_password_for_restore)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            visualTransformation = PasswordVisualTransformation()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreDialog = false
                        scope.launch(Dispatchers.IO) {
                            try {
                                val uri = selectedBackupUri!!
                                val password = if (restoreMode == RestoreMode.NEW_VAULT) {
                                    masterPasswordForRestore.toCharArray()
                                } else {
                                    null
                                }
                                backupManager.restoreBackup(uri, password)
                                viewModel.loadItems()
                                viewModel.loadFolders()
                                viewModel.loadTrashed()
                            } catch (_: Exception) { /* snackbar */ }
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_restore))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Diálogo: Eliminar respaldo
    if (showDeleteBackupDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteBackupDialog = false },
            title = { Text(stringResource(R.string.confirm_delete_backup_title)) },
            text = {
                Text(stringResource(R.string.confirm_delete_backup_message, backupToDelete?.lastPathSegment ?: ""))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteBackupDialog = false
                        backupToDelete?.let { uri ->
                            scope.launch(Dispatchers.IO) {
                                try {
                                    context.contentResolver.delete(uri, null, null)
                                } catch (_: Exception) {
                                    snackbarHostState.showSnackbar(
                                        message = deleteErrorMsg
                                    )
                                }
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_delete_permanently))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteBackupDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun BackupListContent(
    folderUri: Uri,
    context: android.content.Context,
    sdf: SimpleDateFormat,
    backupManager: BackupManager,
    onRestoreClick: (Uri, RestorePreview) -> Unit,
    onDeleteClick: (Uri) -> Unit
) {
    val scope = rememberCoroutineScope()
    val backupsState = remember { mutableStateOf<List<BackupFileInfo>>(emptyList()) }
    val loading = remember { mutableStateOf(false) }

    LaunchedEffect(folderUri) {
        loading.value = true
        scope.launch(Dispatchers.IO) {
            val list = BackupQueryHelper.listBackups(context, folderUri)
            backupsState.value = list
            loading.value = false
        }
    }

    if (loading.value) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
        }
    } else if (backupsState.value.isEmpty()) {
        Text(
            stringResource(R.string.backup_list_empty, context),
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(backupsState.value) { info ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(info.name, fontWeight = FontWeight.Medium)
                                Text(
                                    stringResource(R.string.backup_item_date, sdf.format(Date(info.lastModified))),
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                stringResource(R.string.backup_item_size, Formatter.formatFileSize(context, info.size)),
                                style = androidx.compose.material3.MaterialTheme.typography.labelMedium
                            )
                        }
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        try {
                                            val preview = backupManager.validateBackup(info.uri)
                                            onRestoreClick(info.uri, preview)
                                        } catch (_: Exception) { /* error */ }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudDownload,
                                    contentDescription = ""
                                )
                                Text(stringResource(R.string.action_restore))
                            }
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(8.dp))
                            TextButton(
                                onClick = { onDeleteClick(info.uri) },
                                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                    contentColor = androidx.compose.material3.MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = ""
                                )
                                Text(stringResource(R.string.action_delete_backup))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun buildWarningsText(preview: RestorePreview): String {
    val warnings = mutableListOf<String>()
    if (preview.orphanItems > 0) {
        warnings.add(stringResource(R.string.backup_preview_warning_orphans, preview.orphanItems))
    }
    if (preview.duplicateIds > 0) {
        warnings.add(stringResource(R.string.backup_preview_warning_duplicates, preview.duplicateIds))
    }
    return warnings.joinToString(", ")
}

private fun getFolderDisplayName(context: android.content.Context, uri: Uri): String {
    return try {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ))
            } else {
                uri.lastPathSegment ?: uri.toString()
            }
        } ?: uri.toString()
    } catch (_: Exception) {
        uri.lastPathSegment ?: uri.toString()
    }
}

private enum class RestoreMode {
    SAME_VAULT,  // usa clave de bóveda desbloqueada
    NEW_VAULT    // pide contraseña maestra
}
