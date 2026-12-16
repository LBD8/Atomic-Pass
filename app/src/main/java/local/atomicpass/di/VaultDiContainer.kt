package local.atomicpass.di

import android.content.Context
import local.atomicpass.data.backup.BackupManager
import local.atomicpass.data.repository.VaultRepositoryImpl
import local.atomicpass.data.transfer.ImportExportManager
import local.atomicpass.domain.repository.VaultRepository
import local.atomicpass.domain.usecase.DeleteFolderUseCase
import local.atomicpass.domain.usecase.DeleteVaultItemUseCase
import local.atomicpass.domain.usecase.GetFoldersUseCase
import local.atomicpass.domain.usecase.GetTrashedItemsUseCase
import local.atomicpass.domain.usecase.GetVaultItemsUseCase
import local.atomicpass.domain.usecase.SaveFolderUseCase
import local.atomicpass.domain.usecase.SearchVaultItemsUseCase
import local.atomicpass.domain.usecase.SaveVaultItemUseCase
import local.atomicpass.domain.usecase.SetTrashedUseCase
import local.atomicpass.domain.usecase.ToggleFavoriteUseCase
import local.atomicpass.security.VaultManager
import local.atomicpass.ui.vault.VaultViewModel

object VaultDiContainer {

    private var repository: VaultRepository? = null
    private var backupManager: BackupManager? = null
    private var importExportManager: ImportExportManager? = null

    fun getRepository(context: Context, vaultManager: VaultManager): VaultRepository {
        return repository ?: synchronized(this) {
            repository ?: VaultRepositoryImpl.getInstance(context, vaultManager).also {
                repository = it
            }
        }
    }

    fun getBackupManager(
        context: Context,
        vaultManager: VaultManager
    ): BackupManager {
        return backupManager ?: synchronized(this) {
            backupManager ?: BackupManager.getInstance(
                context,
                getRepository(context, vaultManager),
                vaultManager
            ).also { backupManager = it }
        }
    }

    fun getImportExportManager(
        context: Context,
        vaultManager: VaultManager
    ): ImportExportManager {
        return importExportManager ?: synchronized(this) {
            importExportManager ?: ImportExportManager.getInstance(
                context,
                getRepository(context, vaultManager),
                vaultManager
            ).also { importExportManager = it }
        }
    }

    fun getViewModel(
        context: Context,
        vaultManager: VaultManager
    ): VaultViewModel {
        val repo = getRepository(context, vaultManager)
        return VaultViewModel(
            getItems = GetVaultItemsUseCase(repo),
            searchItems = SearchVaultItemsUseCase(repo),
            saveItem = SaveVaultItemUseCase(repo),
            deleteItem = DeleteVaultItemUseCase(repo),
            toggleFavorite = ToggleFavoriteUseCase(repo),
            getTrashed = GetTrashedItemsUseCase(repo),
            setTrashed = SetTrashedUseCase(repo),
            getFolders = GetFoldersUseCase(repo),
            saveFolder = SaveFolderUseCase(repo),
            deleteFolderUseCase = DeleteFolderUseCase(repo),
            vaultManager = vaultManager
        )
    }
}
