package local.atomicpass.autofill

import android.os.Handler
import android.os.Looper
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import local.atomicpass.R
import local.atomicpass.security.VaultManager
import java.util.concurrent.Executor

/**
 * Panel de desbloqueo compacto para las actividades de autocompletado
 * (fase 8): huella fuerte con CryptoObject o contraseña maestra.
 *
 * Al desbloquear llama a [onUnlocked]. Nunca muestra secretos ni registra
 * nada.
 */
@Composable
fun AutofillUnlockPanel(
    title: String,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val vaultManager = VaultManager

    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var awaitingBiometric by remember { mutableStateOf(false) }

    val mainExecutor: Executor = remember {
        Executor { command -> Handler(Looper.getMainLooper()).post(command) }
    }

    val msgBiometricFailed = stringResource(R.string.error_biometric_failed)
    val msgBiometricDecrypt = stringResource(R.string.error_biometric_decrypt)
    val msgInvalidPassword = stringResource(R.string.error_invalid_password)
    val msgShow = stringResource(R.string.action_show_password)
    val msgHide = stringResource(R.string.action_hide_password)
    val msgCancel = stringResource(R.string.action_cancel)

    fun tryBiometric() {
        val cipher = vaultManager.beginBiometricUnlock()
        if (cipher == null) {
            errorText = msgBiometricFailed
            return
        }
        awaitingBiometric = true
        val prompt = BiometricPrompt(
            context as androidx.fragment.app.FragmentActivity,
            mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    awaitingBiometric = false
                    val crypto = result.cryptoObject?.cipher
                    if (crypto == null) {
                        errorText = msgBiometricDecrypt
                        return
                    }
                    if (vaultManager.completeBiometricUnlock(context, crypto)) {
                        onUnlocked()
                    } else {
                        errorText = msgBiometricFailed
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    awaitingBiometric = false
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        return
                    }
                    errorText = errString.toString()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText(msgCancel)
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
            )
            .build()
        prompt.authenticate(info, androidx.biometric.BiometricPrompt.CryptoObject(cipher))
    }

    fun tryPassword() {
        if (password.isBlank()) return
        val chars = password.toCharArray()
        if (vaultManager.unlockWithPassword(context, chars, VaultManager.DEFAULT_VAULT_ID)) {
            onUnlocked()
        } else {
            errorText = msgInvalidPassword
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.label_master_password)) },
                    singleLine = true,
                    isError = errorText != null,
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
                errorText?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { tryPassword() },
                        enabled = password.isNotBlank() && !awaitingBiometric
                    ) {
                        Text(stringResource(R.string.action_unlock))
                    }
                    // Huella: solo si la bóveda tiene wrapper biométrico.
                    if (VaultManager.canBiometricUnlock()) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { tryBiometric() },
                            enabled = !awaitingBiometric,
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = stringResource(R.string.unlock_biometric)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
