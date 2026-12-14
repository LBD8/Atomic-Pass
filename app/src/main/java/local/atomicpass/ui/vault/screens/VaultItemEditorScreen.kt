package local.atomicpass.ui.vault.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import local.atomicpass.R
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem

@Composable
fun VaultItemEditorScreen(
    folders: List<Folder>,
    onSave: (VaultItem) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    initialItem: VaultItem? = null
) {
    val isEditing = initialItem != null

    var title by remember { mutableStateOf(initialItem?.title ?: "") }
    var domain by remember { mutableStateOf(initialItem?.domain ?: "") }
    var username by remember { mutableStateOf(initialItem?.username ?: "") }
    var password by remember {
        mutableStateOf(initialItem?.let { String(it.encryptedPayload, Charsets.UTF_8) } ?: "")
    }
    var folderId by remember { mutableStateOf(initialItem?.folderId) }
    var showPassword by remember { mutableStateOf(false) }
    var folderMenuOpen by remember { mutableStateOf(false) }

    val selectedFolderName = folders.firstOrNull { it.id == folderId }?.name ?: ""

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = if (isEditing) {
                        stringResource(R.string.editor_edit_title)
                    } else {
                        stringResource(R.string.editor_new_title)
                    }
                )
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            navigationIcon = {
                IconButton(onClick = onCancel) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.label_title)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = domain,
                onValueChange = { domain = it },
                label = { Text(stringResource(R.string.label_domain_optional)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(stringResource(R.string.label_username_optional)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Oculta por defecto; revelación solo bajo demanda.
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.label_password)) },
                singleLine = true,
                visualTransformation = if (showPassword) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) {
                                Icons.Filled.VisibilityOff
                            } else {
                                Icons.Filled.Visibility
                            },
                            contentDescription = stringResource(
                                if (showPassword) {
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

            Box {
                OutlinedTextField(
                    value = selectedFolderName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.editor_folder)) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { folderMenuOpen = true }) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDropDown,
                                contentDescription = stringResource(R.string.action_select_folder)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownMenu(
                    expanded = folderMenuOpen,
                    onDismissRequest = { folderMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.editor_no_folder)) },
                        onClick = {
                            folderId = null
                            folderMenuOpen = false
                        }
                    )
                    folders.forEach { folder ->
                        DropdownMenuItem(
                            text = { Text(folder.name) },
                            onClick = {
                                folderId = folder.id
                                folderMenuOpen = false
                            }
                        )
                    }
                }
            }
        }

        Button(
            onClick = {
                val payload = password.toByteArray(Charsets.UTF_8)
                val item = if (initialItem != null) {
                    // Edición: conserva identidad, carpeta, favorito y creación.
                    initialItem.copy(
                        title = title,
                        domain = domain.takeIf { it.isNotEmpty() },
                        username = username.takeIf { it.isNotEmpty() },
                        folderId = folderId,
                        encryptedPayload = payload,
                        payloadVersion = 1,
                        modifiedAt = System.currentTimeMillis()
                    )
                } else {
                    VaultItem(
                        title = title,
                        domain = domain.takeIf { it.isNotEmpty() },
                        username = username.takeIf { it.isNotEmpty() },
                        folderId = folderId,
                        encryptedPayload = payload,
                        payloadVersion = 1
                    )
                }
                onSave(item)
            },
            enabled = title.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text(
                text = if (isEditing) {
                    stringResource(R.string.editor_save_changes)
                } else {
                    stringResource(R.string.action_create_item)
                }
            )
        }

        Button(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Text(text = stringResource(R.string.action_cancel))
        }
    }
}
