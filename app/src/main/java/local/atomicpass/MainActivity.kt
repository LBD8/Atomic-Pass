package local.atomicpass

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import local.atomicpass.security.VaultManager
import local.atomicpass.ui.theme.AtomicPassTheme
import local.atomicpass.ui.unlock.UnlockScreen

/**
 * Actividad principal de Atomic Pass.
 *
 * Usa FLAG_SECURE para impedir capturas de pantalla y grabación en
 * todas las pantallas, incluyendo la de desbloqueo.
 */
class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE: impide capturas de pantalla y grabación de pantalla
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        // Inicializar el gestor de la bóveda
        VaultManager.initialize(this, "default-vault")

        setContent {
            AtomicPassTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    UnlockScreenContainer()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Al volver a la app, verificar si la bóveda debe bloquearse por inactividad
        VaultManager.lock()
    }
}

@Composable
private fun UnlockScreenContainer() {
    val vaultManager = VaultManager

    if (vaultManager.isUnlocked()) {
        // TODO: Mostrar pantalla principal de la bóveda (fase 3)
        MainScreen()
    } else {
        UnlockScreen(
            onUnlocked = {
                // El usuario se autenticó correctamente
            }
        )
    }
}

@Composable
private fun MainScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(R.string.unlock_success),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun MainScreenPreview() {
    AtomicPassTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            MainScreen()
        }
    }
}
