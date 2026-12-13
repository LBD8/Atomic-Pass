package local.atomicpass.ui.unlock

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import local.atomicpass.security.VaultManager
import local.atomicpass.ui.theme.AtomicPassTheme
import java.util.concurrent.Executor

/**
 * Pantalla de desbloqueo de Atomic Pass.
 *
 * Ofrece dos formas de desbloquear:
 * 1. Biometría fuerte (huella dactilar) - acceso diario
 * 2. Contraseña maestra - recuperación si falla la biometría
 *
 * Nunca muestra la contraseña ni la clave de bóveda en texto.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnlockScreen(
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val vaultManager = VaultManager

    // Strings de recursos (calculados una vez en el contexto del composable)
    val appName = stringResource(local.atomicpass.R.string.app_name)
    val unlockTitle = stringResource(local.atomicpass.R.string.unlock_title)
    val unlockSubtitle = stringResource(local.atomicpass.R.string.unlock_subtitle)
    val unlockBiometric = stringResource(local.atomicpass.R.string.unlock_biometric)
    val unlockPassword = stringResource(local.atomicpass.R.string.unlock_password)
    val labelMasterPassword = stringResource(local.atomicpass.R.string.label_master_password)
    val placeholderEnterPassword = stringResource(local.atomicpass.R.string.placeholder_enter_password)
    val errorBiometricDecrypt = context.resources.getString(local.atomicpass.R.string.error_biometric_decrypt)
    val errorBiometricFailed = context.resources.getString(local.atomicpass.R.string.error_biometric_failed)
    val errorInvalidPassword = context.resources.getString(local.atomicpass.R.string.error_invalid_password)

    var password by remember { mutableStateOf<String>("") }
    val errorMessage = remember { mutableStateOf<String?>(null) }

    val biometricExecutor = remember {
        object : Executor {
            override fun execute(command: Runnable) {
                Handler(Looper.getMainLooper()).post(command)
            }
        }
    }

    val biometricPrompt = remember {
        BiometricPrompt(
            context as androidx.fragment.app.FragmentActivity,
            biometricExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    // La biometría tuvo éxito. Ahora desciframos con Keystore.
                    val success = vaultManager.unlockWithBiometrics(context)
                    if (success) {
                        onUnlocked()
                    } else {
                        errorMessage.value = errorBiometricDecrypt
                    }
                }

                override fun onAuthenticationError(
                    errorCode: Int,
                    errString: CharSequence
                ) {
                    errorMessage.value = errString.toString()
                }

                override fun onAuthenticationFailed() {
                    errorMessage.value = errorBiometricFailed
                }
            }
        )
    }

    val promptInfo = remember {
        androidx.biometric.BiometricPrompt.PromptInfo.Builder()
            .setTitle(unlockTitle)
            .setSubtitle(unlockSubtitle)
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
            )
            .setConfirmationRequired(false)
            .build()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = appName,
            style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground
        )

        Text(
            text = unlockSubtitle,
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 8.dp)
        )

        Modifier.padding(top = 32.dp)

        // Botón de biometría
        val canUseBiometrics = remember {
            BiometricManager.from(context).canAuthenticate(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
            ) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        }

        if (canUseBiometrics) {
            Button(
                onClick = {
                    errorMessage.value = null
                    biometricPrompt.authenticate(promptInfo)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = unlockBiometric)
            }
        }

        Modifier.padding(top = 16.dp)

        // Campo de contraseña maestra
        OutlinedTextField(
            value = password,
            onValueChange = { newValue: String -> password = newValue },
            label = @Composable { Text(text = labelMasterPassword) },
            placeholder = @Composable { Text(text = placeholderEnterPassword) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Modifier.padding(top = 8.dp)

        Button(
            onClick = {
                errorMessage.value = null
                val password = password.toCharArray()
                val success = vaultManager.unlockWithPassword(
                    context,
                    password,
                    "default-vault"
                )
                if (success) {
                    onUnlocked()
                } else {
                    errorMessage.value = errorInvalidPassword
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = stringResource(local.atomicpass.R.string.unlock_password))
        }

        val error = errorMessage.value
        if (error != null) {
            Text(
                text = error,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
