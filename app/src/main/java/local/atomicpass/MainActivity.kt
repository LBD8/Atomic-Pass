package local.atomicpass

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import local.atomicpass.di.VaultDiContainer
import local.atomicpass.security.VaultManager
import local.atomicpass.ui.scanner.ScannerScreen
import local.atomicpass.ui.transfer.ImportExportScreen
import local.atomicpass.ui.theme.AtomicPassTheme
import local.atomicpass.ui.theme.rememberAnimatorScale
import local.atomicpass.ui.vault.VaultViewModel
import local.atomicpass.ui.vault.screens.BackupSettingsScreen
import local.atomicpass.ui.vault.screens.TrashScreen
import local.atomicpass.ui.vault.screens.VaultItemDetailScreen
import local.atomicpass.ui.vault.screens.VaultItemEditorScreen
import local.atomicpass.ui.vault.screens.VaultListScreen
import local.atomicpass.ui.unlock.UnlockScreen

object VaultScreen {
    const val LIST = "vault_list"
    const val DETAIL = "vault_detail/{itemId}"
    const val EDITOR = "vault_editor?itemId={itemId}"
    const val TRASH = "vault_trash"
    const val SCANNER = "scanner"
    const val SCANNER_MIGRATION = "scanner_migration"
    const val BACKUP_SETTINGS = "backup_settings"
    const val IMPORT_EXPORT = "import_export"
    const val AUTOFILL_HELP = "autofill_help"

    fun detail(itemId: String): String = "vault_detail/$itemId"

    fun editor(itemId: String?): String =
        if (itemId != null) "vault_editor?itemId=$itemId" else "vault_editor"
}

/**
 * Actividad principal de Atomic Pass.
 *
 * Usa FLAG_SECURE para impedir capturas de pantalla y grabación en
 * todas las pantallas, incluyendo la de desbloqueo.
 */
class MainActivity : FragmentActivity() {

    private lateinit var vaultManager: VaultManager
    private lateinit var vaultViewModel: VaultViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE: impide capturas de pantalla y grabación de pantalla
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        // Fase 9: preferir el modo de pantalla con mayor tasa de refresco
        // (120 Hz en dispositivos compatibles), sin forzarlo permanentemente.
        preferHighestRefreshRate()

        // Inicializar el gestor de la bóveda
        vaultManager = VaultManager
        vaultManager.initialize(this, VaultManager.DEFAULT_VAULT_ID)

        // Crear ViewModel con inyección manual de dependencias
        vaultViewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    val viewModel = VaultDiContainer.getViewModel(this@MainActivity, vaultManager)
                    return viewModel as T
                }
            }
        )[VaultViewModel::class.java]

        setContent {
            AtomicPassTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NavigationGraph()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Al volver a la app, verificar si la bóveda debe bloquearse por inactividad
        vaultManager.lock()
    }

    /**
     * Fase 9: elige el modo de display con el mayor refreshRate disponible
     * para listas y animaciones fluidas a 120 Hz. Best-effort: si el
     * sistema no soporta la selección, no se cambia nada.
     */
    private fun preferHighestRefreshRate() {
        try {
            val display = display ?: return
            val best = display.supportedModes.maxByOrNull { it.refreshRate } ?: return
            window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
        } catch (e: Exception) {
            // Sin acceso al modo preferido: se usa el del sistema.
        }
    }

    @Composable
    private fun NavigationGraph() {
        val navController = rememberNavController()
        val uiState by vaultViewModel.uiState.collectAsState()

        // Cargar datos cuando se navegue a la lista
        navController.addOnDestinationChangedListener { _, to, _ ->
            if (to.route == VaultScreen.LIST) {
                vaultViewModel.loadItems()
                vaultViewModel.loadFolders()
            }
        }

        // Transiciones sobrias: aparición suave al entrar, salida rápida.
        // Fase 9: se respetan las animaciones reducidas del sistema
        // (escala 0 → sin animación).
        val animatorScale = rememberAnimatorScale()
        val enterMs = local.atomicpass.ui.theme.MotionPreferences.durationMs(200, animatorScale)
        val exitMs = local.atomicpass.ui.theme.MotionPreferences.durationMs(150, animatorScale)
        NavHost(
            navController = navController,
            startDestination = VaultScreen.LIST,
            enterTransition = {
                fadeIn(tween(enterMs)) + slideInVertically(tween(enterMs)) { it / 24 }
            },
            exitTransition = { fadeOut(tween(exitMs)) },
            popEnterTransition = { fadeIn(tween(enterMs)) },
            popExitTransition = {
                fadeOut(tween(exitMs)) + slideOutVertically(tween(exitMs)) { it / 24 }
            }
        ) {
            composable(VaultScreen.LIST) {
                VaultListScreen(
                    viewModel = vaultViewModel,
                    onItemClick = { itemId ->
                        navController.navigate(VaultScreen.detail(itemId))
                    },
                    onCreate = {
                        navController.navigate(VaultScreen.editor(itemId = null))
                    },
                    onOpenTrash = {
                        navController.navigate(VaultScreen.TRASH)
                    },
                    onOpenBackupSettings = {
                        navController.navigate(VaultScreen.BACKUP_SETTINGS)
                    },
                    onOpenImportExport = {
                        navController.navigate(VaultScreen.IMPORT_EXPORT)
                    },
                    onOpenAutofillHelp = {
                        navController.navigate(VaultScreen.AUTOFILL_HELP)
                    }
                )
            }
            composable(VaultScreen.DETAIL) { entry ->
                val itemId = entry.arguments?.getString("itemId") ?: ""
                val item = uiState.items.find { it.id == itemId }
                if (item != null) {
                    VaultItemDetailScreen(
                        item = item,
                        onEdit = {
                            navController.navigate(VaultScreen.editor(itemId))
                        },
                        onToggleFavorite = { newFavorite ->
                            vaultViewModel.toggleFavorite(itemId, newFavorite)
                        },
                        onMoveToTrash = {
                            vaultViewModel.delete(itemId)
                            navController.popBackStack()
                        },
                        onBack = {
                            navController.popBackStack()
                        }
                    )
                } else {
                    Text(text = stringResource(R.string.error_item_not_found))
                }
            }
            composable(
                VaultScreen.EDITOR,
                arguments = listOf(
                    navArgument("itemId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                val itemId = entry.arguments?.getString("itemId")
                val itemToEdit = itemId?.let { id -> uiState.items.find { it.id == id } }
                val pendingTotpUri by entry.savedStateHandle
                    .getStateFlow("totp_uri", null as String?)
                    .collectAsState()
                VaultItemEditorScreen(
                    folders = uiState.folders,
                    onSave = { item ->
                        vaultViewModel.save(item)
                        navController.popBackStack()
                    },
                    onCancel = {
                        navController.popBackStack()
                    },
                    onScanQr = {
                        navController.navigate(VaultScreen.SCANNER)
                    },
                    initialItem = itemToEdit,
                    pendingTotpUri = pendingTotpUri,
                    onTotpUriConsumed = {
                        entry.savedStateHandle.remove<String>("totp_uri")
                    }
                )
            }
            composable(VaultScreen.SCANNER) {
                ScannerScreen(
                    onQrDecoded = { uri ->
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set("totp_uri", uri)
                        navController.popBackStack()
                    },
                    onClose = {
                        navController.popBackStack()
                    }
                )
            }
            composable(VaultScreen.SCANNER_MIGRATION) {
                ScannerScreen(
                    acceptMigration = true,
                    onQrDecoded = { uri ->
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set("migration_uri", uri)
                        navController.popBackStack()
                    },
                    onClose = {
                        navController.popBackStack()
                    }
                )
            }
            composable(VaultScreen.TRASH) {
                TrashScreen(
                    viewModel = vaultViewModel,
                    onBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(VaultScreen.BACKUP_SETTINGS) {
                val backupManager = VaultDiContainer.getBackupManager(this@MainActivity, vaultManager)
                BackupSettingsScreen(
                    viewModel = vaultViewModel,
                    backupManager = backupManager,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(VaultScreen.AUTOFILL_HELP) {
                local.atomicpass.ui.autofill.AutofillHelpScreen(
                    onBack = { navController.popBackStack() }
                )
            }
            composable(VaultScreen.IMPORT_EXPORT) { entry ->
                val transferManager = VaultDiContainer.getImportExportManager(
                    this@MainActivity, vaultManager
                )
                val pendingMigrationUri by entry.savedStateHandle
                    .getStateFlow("migration_uri", null as String?)
                    .collectAsState()
                ImportExportScreen(
                    transferManager = transferManager,
                    pendingMigrationUri = pendingMigrationUri,
                    onMigrationUriConsumed = {
                        entry.savedStateHandle.remove<String>("migration_uri")
                    },
                    onScanMigration = {
                        navController.navigate(VaultScreen.SCANNER_MIGRATION)
                    },
                    onBack = { navController.popBackStack() }
                )
            }
            composable("unlock") {
                UnlockScreen(
                    onUnlocked = {
                        navController.navigate(VaultScreen.LIST) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                    }
                )
            }
        }

        // Si la bóveda está bloqueada (o sin crear), volver al desbloqueo.
        // El estado se observa: al bloquearse en onResume, la UI regresa sola.
        val unlocked by vaultManager.unlockState.collectAsState()
        if (!unlocked) {
            LaunchedEffect(Unit) {
                navController.navigate("unlock") {
                    popUpTo(navController.graph.id) { inclusive = true }
                }
            }
        }
    }
}
