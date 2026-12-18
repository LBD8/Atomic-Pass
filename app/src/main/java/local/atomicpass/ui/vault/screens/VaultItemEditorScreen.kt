package local.atomicpass.ui.vault.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import local.atomicpass.R
import local.atomicpass.crypto.Base32
import local.atomicpass.crypto.OtpAlgorithm
import local.atomicpass.crypto.OtpauthUri
import local.atomicpass.crypto.Totp
import local.atomicpass.crypto.TotpPayload
import local.atomicpass.crypto.VaultPayload
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import local.atomicpass.ui.generator.GeneratorDialog
import local.atomicpass.ui.generator.GeneratorMode

/**
 * Longitud mínima de la contraseña maestra reutilizada para la validación de
 * campos: aquí se aplica a las semillas TOTP vía [Totp].
 */
@Composable
fun VaultItemEditorScreen(
    folders: List<Folder>,
    onSave: (VaultItem) -> Unit,
    onCancel: () -> Unit,
    onScanQr: () -> Unit,
    modifier: Modifier = Modifier,
    initialItem: VaultItem? = null,
    pendingTotpUri: String? = null,
    onTotpUriConsumed: () -> Unit = {}
) {
    val isEditing = initialItem != null

    var title by remember { mutableStateOf(initialItem?.title ?: "") }
    var domain by remember { mutableStateOf(initialItem?.domain ?: "") }
    var allowSubdomains by remember { mutableStateOf(initialItem?.allowSubdomains ?: false) }
    var username by remember { mutableStateOf(initialItem?.username ?: "") }
    var password by remember {
        mutableStateOf(initialItem?.payload?.password ?: "")
    }
    var notes by remember { mutableStateOf(initialItem?.payload?.notes ?: "") }
    var folderId by remember { mutableStateOf(initialItem?.folderId) }
    var showPassword by remember { mutableStateOf(false) }
    var folderMenuOpen by remember { mutableStateOf(false) }
    var showGenerator by remember { mutableStateOf(false) }

    // Sección TOTP
    var totpVisible by remember { mutableStateOf(initialItem?.payload?.totp != null) }
    var totpSecret by remember {
        mutableStateOf(initialItem?.payload?.totp?.secretBase32 ?: "")
    }
    var totpAlgorithm by remember {
        mutableStateOf(
            initialItem?.payload?.totp?.let { totp ->
                runCatching { OtpAlgorithm.valueOf(totp.algorithm) }
                    .getOrDefault(OtpAlgorithm.SHA1)
            } ?: OtpAlgorithm.SHA1
        )
    }
    var totpDigits by remember { mutableStateOf(initialItem?.payload?.totp?.digits ?: 6) }
    var totpPeriod by remember {
        mutableStateOf((initialItem?.payload?.totp?.periodSeconds ?: 30).toString())
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val errorInvalidSeed = stringResource(R.string.error_invalid_seed)
    val errorInvalidTotpParams = stringResource(R.string.error_invalid_totp_params)
    val errorInvalidQr = stringResource(R.string.error_invalid_qr)

    // URI otpauth:// recibida del escáner
    LaunchedEffect(pendingTotpUri) {
        if (pendingTotpUri == null) return@LaunchedEffect
        try {
            val parsed = OtpauthUri.parse(pendingTotpUri)
            totpSecret = parsed.secretBase32
            totpAlgorithm = parsed.algorithm
            totpDigits = parsed.digits
            totpPeriod = parsed.periodSeconds.toString()
            totpVisible = true
            validationError = null
        } catch (e: Exception) {
            validationError = errorInvalidQr
        } finally {
            onTotpUriConsumed()
        }
    }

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

            // Fase 8: autorización explícita de subdominios para el
            // autocompletado de esta entrada (decisión aprobada).
            if (domain.isNotBlank()) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(
                        checked = allowSubdomains,
                        onCheckedChange = { allowSubdomains = it }
                    )
                    Text(
                        text = stringResource(R.string.editor_allow_subdomains),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }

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
                    IconButton(onClick = { showGenerator = true }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.generator_action_regenerate)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            // Sección TOTP (opcional)
            if (!totpVisible) {
                OutlinedButton(
                    onClick = { totpVisible = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.action_add_totp))
                }
            } else {
                Text(
                    text = stringResource(R.string.totp_section),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )

                OutlinedTextField(
                    value = totpSecret,
                    onValueChange = { totpSecret = it.uppercase() },
                    label = { Text(stringResource(R.string.totp_secret)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = onScanQr,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = null
                    )
                    Text(
                        text = stringResource(R.string.action_scan_qr),
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.totp_algorithm),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(OtpAlgorithm.entries) { algorithm ->
                        FilterChip(
                            selected = totpAlgorithm == algorithm,
                            onClick = { totpAlgorithm = algorithm },
                            label = {
                                Text(algorithm.name.replace("SHA", "SHA-"))
                            }
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.totp_digits),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(6, 8)) { digits ->
                        FilterChip(
                            selected = totpDigits == digits,
                            onClick = { totpDigits = digits },
                            label = { Text(digits.toString()) }
                        )
                    }
                }

                OutlinedTextField(
                    value = totpPeriod,
                    onValueChange = { totpPeriod = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text(stringResource(R.string.totp_period)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Notas (fase 7: necesarias para importar desde otros gestores
            // sin perder datos; viajan cifradas dentro del payload).
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(stringResource(R.string.editor_notes_hint)) },
                minLines = 2,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )

            // Carpeta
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

        validationError?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        Button(
            onClick = {
                validationError = null

                // Validación estricta de TOTP: no se guarda una semilla inválida.
                var totpPayload: TotpPayload? = null
                if (totpSecret.isNotBlank()) {
                    val normalized = totpSecret.replace(" ", "").replace("-", "")
                    val period = totpPeriod.toIntOrNull()
                    if (period == null ||
                        period < Totp.MIN_PERIOD_SECONDS ||
                        period > Totp.MAX_PERIOD_SECONDS
                    ) {
                        validationError = errorInvalidTotpParams
                        return@Button
                    }
                    val secretBytes = try {
                        Totp.validateSecret(normalized)
                    } catch (e: Exception) {
                        validationError = errorInvalidSeed
                        return@Button
                    }
                    // El material validado es temporal y no se conserva aquí.
                    secretBytes.fill(0)
                    totpPayload = TotpPayload(
                        secretBase32 = normalized,
                        algorithm = totpAlgorithm.name,
                        digits = totpDigits,
                        periodSeconds = period
                    )
                }

                val payload = VaultPayload(
                    password = password,
                    totp = totpPayload,
                    notes = notes
                )
                val item = if (initialItem != null) {
                    // Edición: conserva identidad, carpeta, favorito y creación.
                    initialItem.copy(
                        title = title,
                        domain = domain.takeIf { it.isNotEmpty() },
                        username = username.takeIf { it.isNotEmpty() },
                        folderId = folderId,
                        allowSubdomains = allowSubdomains,
                        payload = payload,
                        modifiedAt = System.currentTimeMillis()
                    )
                } else {
                    VaultItem(
                        title = title,
                        domain = domain.takeIf { it.isNotEmpty() },
                        username = username.takeIf { it.isNotEmpty() },
                        folderId = folderId,
                        allowSubdomains = allowSubdomains,
                        payload = payload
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

    if (showGenerator) {
        val clipboardManager = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        GeneratorDialog(
            onCopy = { generated ->
                clipboardManager.setPrimaryClip(ClipData.newPlainText("password", generated))
                showGenerator = false
            },
            onFill = { generated ->
                password = generated
                showGenerator = false
            },
            onDismiss = { showGenerator = false },
            initialMode = GeneratorMode.PASSWORD
        )
    }
}
