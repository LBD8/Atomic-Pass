package local.atomicpass.autofill

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.runBlocking
import local.atomicpass.R
import local.atomicpass.data.repository.AutofillAssociationRepository
import local.atomicpass.data.repository.VaultRepositoryImpl
import local.atomicpass.domain.autofill.AutofillDomainMatcher
import local.atomicpass.domain.model.VaultItem
import local.atomicpass.crypto.VaultPayload
import local.atomicpass.security.VaultManager
import local.atomicpass.ui.theme.AtomicPassTheme

/**
 * Confirmación explícita para GUARDAR desde autocompletado (fase 8).
 *
 * El servicio extrae lo escrito por el usuario y lanza esta actividad;
 * NADA se guarda silenciosamente: este diálogo es la confirmación. Si la
 * bóveda está bloqueada, primero se desbloquea (huella o contraseña).
 *
 * La contraseña viaja del servicio aquí por memoria de proceso
 * ([AutofillPendingSave]), nunca por el Intent ni por logs.
 */
class AutofillSaveActivity : FragmentActivity() {

    private var dismissed = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val callerPackage = intent.getStringExtra(AutofillResponseFactory.EXTRA_CALLER_PACKAGE)
        val webDomain = intent.getStringExtra(AutofillResponseFactory.EXTRA_WEB_DOMAIN)
        val pending = AutofillPendingSave.consume()

        if (callerPackage.isNullOrBlank() || pending?.password.isNullOrBlank()) {
            finishOk()
            return
        }

        val saveData = pending!!

        // Etiqueta visible del origen (nunca el paquete crudo si hay label).
        val origin = webDomain?.let { AutofillDomainMatcher.normalizeHost(it) }
            ?: runCatching {
                packageManager.getApplicationLabel(
                    packageManager.getApplicationInfo(callerPackage, 0)
                ).toString()
            }.getOrDefault(callerPackage)

        val isBrowser = webDomain != null

        setContent {
            AtomicPassTheme {
                if (!dismissed.value) {
                    AutofillSaveDialog(
                        origin = origin,
                        isBrowser = isBrowser,
                        initialUsername = saveData.username.orEmpty(),
                        initialPassword = saveData.password.orEmpty(),
                        callerPackage = callerPackage,
                        onSaved = {
                            Toast.makeText(
                                this,
                                getString(R.string.autofill_save_success),
                                Toast.LENGTH_SHORT
                            ).show()
                            finishOk()
                        },
                        onError = { message ->
                            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                            finishOk()
                        },
                        onDismiss = { finishOk() }
                    )
                }
            }
        }
    }

    private fun finishOk() {
        dismissed.value = true
        finish()
    }
}

@Composable
private fun AutofillSaveDialog(
    origin: String,
    isBrowser: Boolean,
    initialUsername: String,
    initialPassword: String,
    callerPackage: String,
    onSaved: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = VaultRepositoryImpl.getInstance(context, VaultManager)
    val associationRepository = AutofillAssociationRepository.getInstance(context, VaultManager)

    var username by remember { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf(initialPassword) }
    var showPassword by remember { mutableStateOf(false) }
    var associateApp by remember { mutableStateOf(false) }
    var needsUnlock by remember { mutableStateOf(!VaultManager.isUnlocked()) }
    var saving by remember { mutableStateOf(false) }

    val msgShow = stringResource(R.string.action_show_password)
    val msgHide = stringResource(R.string.action_hide_password)
    val msgSaveError = stringResource(R.string.autofill_save_error)
    val msgAssociate = stringResource(R.string.autofill_save_associate)

    fun doSave() {
        if (saving) return
        saving = true
        val result = runCatching {
            runBlocking {
                val domain: String? = if (isBrowser) {
                    AutofillDomainMatcher.normalizeHost(origin)
                } else {
                    null
                }

                val existing = domain?.let { normalized ->
                    repository.getAllItems().firstOrNull { item ->
                        AutofillDomainMatcher.normalizeHost(item.domain) == normalized &&
                            item.username != null &&
                            item.username.equals(username.trim(), ignoreCase = true)
                    }
                }

                if (existing != null) {
                    // Actualizar: solo la contraseña y la marca de tiempo.
                    repository.saveItem(
                        existing.copy(
                            payload = existing.payload.copy(password = password),
                            modifiedAt = System.currentTimeMillis()
                        )
                    )
                } else {
                    repository.saveItem(
                        VaultItem(
                            title = origin,
                            domain = domain,
                            username = username.trim().ifBlank { null },
                            payload = VaultPayload(password = password)
                        )
                    )
                }

                // Asociar app nativa (siempre exige checkbox y firma real).
                if (!isBrowser && associateApp) {
                    val signature = AutofillSignature.currentSignatureSha256(
                        context, callerPackage
                    )
                    if (signature != null) {
                        associationRepository.add(
                            itemId = existing?.id
                                ?: repository.getAllItems().firstOrNull { item ->
                                    item.title == origin &&
                                        item.username.equals(username.trim(), ignoreCase = true)
                                }?.id
                                ?: "",
                            packageName = callerPackage,
                            signatureSha256 = signature
                        )
                    }
                }
            }
        }
        saving = false
        result.fold(
            onSuccess = { onSaved() },
            onFailure = { onError(msgSaveError) }
        )
    }

    if (needsUnlock) {
        AutofillUnlockPanel(
            title = stringResource(R.string.autofill_unlock_title),
            onUnlocked = { needsUnlock = false },
            onDismiss = onDismiss
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.autofill_save_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.autofill_save_origin, origin),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.label_username)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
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
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff
                                else Icons.Filled.Visibility,
                                contentDescription = if (showPassword) msgHide else msgShow
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isBrowser) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = associateApp,
                            onCheckedChange = { associateApp = it }
                        )
                        Text(
                            text = msgAssociate,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { doSave() },
                enabled = !saving && password.isNotBlank()
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
