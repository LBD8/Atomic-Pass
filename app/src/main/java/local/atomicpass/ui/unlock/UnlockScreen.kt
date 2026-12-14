package local.atomicpass.ui.unlock

import android.os.Handler
import android.os.Looper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import local.atomicpass.R
import local.atomicpass.security.VaultManager
import java.util.concurrent.Executor

/**
 * Longitud mínima de la contraseña maestra.
 * Es una decisión de seguridad por defecto, ajustable por decisión del usuario.
 */
private const val MIN_MASTER_PASSWORD_LENGTH = 8

/**
 * Pantalla de desbloqueo / creación de bóveda de Atomic Pass.
 *
 * - Primer arranque (sin bóveda): pide contraseña maestra con confirmación,
 *   la protege con biometría fuerte (CryptoObject en modo cifrado) y crea la bóveda.
 * - Con bóveda creada: desbloqueo con huella (CryptoObject en modo descifrado)
 *   o con la contraseña maestra.
 *
 * Nunca muestra la contraseña ni la clave de bóveda en texto.
 */
@Composable
fun UnlockScreen(
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val vaultManager = VaultManager

    val isCreating = !vaultManager.hasVault()

    val appName = stringResource(R.string.app_name)
    val unlockTitle = stringResource(R.string.unlock_title)
    val unlockSubtitle = stringResource(R.string.unlock_subtitle)
    val unlockBiometric = stringResource(R.string.unlock_biometric)
    val unlockPassword = stringResource(R.string.unlock_password)
    val createTitle = stringResource(R.string.create_vault_title)
    val createSubtitle = stringResource(R.string.create_vault_subtitle)
    val createButton = stringResource(R.string.create_vault_button)
    val labelMasterPassword = stringResource(R.string.label_master_password)
    val placeholderEnterPassword = stringResource(R.string.placeholder_enter_password)
    val labelConfirmPassword = stringResource(R.string.label_confirm_password)
    val placeholderConfirmPassword = stringResource(R.string.placeholder_confirm_password)
    val warningNoRecovery = stringResource(R.string.warning_no_recovery)
    val errorBiometricDecrypt = stringResource(R.string.error_biometric_decrypt)
    val errorBiometricFailed = stringResource(R.string.error_biometric_failed)
    val errorInvalidPassword = stringResource(R.string.error_invalid_password)
    val errorCreateVault = stringResource(R.string.error_create_vault)
    val errorPasswordMismatch = stringResource(R.string.error_password_mismatch)
    val errorPasswordShort = stringResource(R.string.error_password_short)
    val actionShowPassword = stringResource(R.string.action_show_password)
    val actionHidePassword = stringResource(R.string.action_hide_password)

    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val errorMessage = remember { mutableStateOf<String?>(null) }

    // Verdadero mientras se autentica la creación de la bóveda.
    val pendingCreate = remember { mutableStateOf(false) }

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
                    val cipher = result.cryptoObject?.cipher
                    if (cipher == null) {
                        vaultManager.cancelPendingCreation()
                        errorMessage.value = errorBiometricDecrypt
                        return
                    }
                    val success = if (pendingCreate.value) {
                        vaultManager.completeCreateVault(context, cipher)
                    } else {
                        vaultManager.completeBiometricUnlock(context, cipher)
                    }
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
                    if (pendingCreate.value) {
                        vaultManager.cancelPendingCreation()
                    }
                    errorMessage.value = errString.toString()
                }

                override fun onAuthenticationFailed() {
                    errorMessage.value = errorBiometricFailed
                }
            }
        )
    }

    val unlockPromptInfo = remember {
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(unlockTitle)
            .setSubtitle(unlockSubtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setConfirmationRequired(false)
            .build()
    }

    val createPromptInfo = remember {
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(createTitle)
            .setSubtitle(warningNoRecovery)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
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
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        Text(
            text = if (isCreating) createSubtitle else unlockSubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 8.dp)
        )

        if (isCreating) {
            Text(
                text = warningNoRecovery,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 16.dp)
            )
        }

        val canUseBiometrics = remember {
            BiometricManager.from(context).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            ) == BiometricManager.BIOMETRIC_SUCCESS
        }

        if (!isCreating && canUseBiometrics) {
            Button(
                onClick = {
                    errorMessage.value = null
                    val cipher = vaultManager.beginBiometricUnlock()
                    if (cipher == null) {
                        errorMessage.value = errorBiometricDecrypt
                    } else {
                        pendingCreate.value = false
                        biometricPrompt.authenticate(unlockPromptInfo, BiometricPrompt.CryptoObject(cipher))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp)
            ) {
                Text(text = unlockBiometric)
            }
        }

        OutlinedTextField(
            value = password,
            onValueChange = { newValue: String -> password = newValue },
            label = { Text(text = labelMasterPassword) },
            placeholder = { Text(text = placeholderEnterPassword) },
            singleLine = true,
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                    Icon(
                        imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (showPassword) actionHidePassword else actionShowPassword
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        )

        if (isCreating) {
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { newValue: String -> confirmPassword = newValue },
                label = { Text(text = labelConfirmPassword) },
                placeholder = { Text(text = placeholderConfirmPassword) },
                singleLine = true,
                visualTransformation = if (showPassword) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }

        Button(
            onClick = {
                errorMessage.value = null
                if (isCreating) {
                    when {
                        password.length < MIN_MASTER_PASSWORD_LENGTH ->
                            errorMessage.value = errorPasswordShort
                        password != confirmPassword ->
                            errorMessage.value = errorPasswordMismatch
                        else -> {
                            val cipher = vaultManager.beginCreateVault(
                                context,
                                password.toCharArray(),
                                "default-vault"
                            )
                            if (cipher == null) {
                                errorMessage.value = errorCreateVault
                            } else {
                                pendingCreate.value = true
                                biometricPrompt.authenticate(
                                    createPromptInfo,
                                    BiometricPrompt.CryptoObject(cipher)
                                )
                            }
                        }
                    }
                } else {
                    val success = vaultManager.unlockWithPassword(
                        context,
                        password.toCharArray(),
                        "default-vault"
                    )
                    if (success) {
                        onUnlocked()
                    } else {
                        errorMessage.value = errorInvalidPassword
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            Text(text = if (isCreating) createButton else unlockPassword)
        }

        val error = errorMessage.value
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
