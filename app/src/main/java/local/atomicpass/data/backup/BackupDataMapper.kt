package local.atomicpass.data.backup

import local.atomicpass.crypto.BackupData
import local.atomicpass.crypto.BackupFolder
import local.atomicpass.crypto.BackupItem
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem

/**
 * Resumen validado de un respaldo, para la vista previa antes de restaurar.
 */
data class RestorePreview(
    val createdAt: Long,
    val vaultId: String,
    val totalItems: Int,
    val activeItems: Int,
    val favoriteItems: Int,
    val trashedItems: Int,
    val folderCount: Int,
    /** Elementos que apuntan a una carpeta que no existe en el respaldo. */
    val orphanItems: Int,
    /** Elementos o carpetas con id repetido dentro del archivo. */
    val duplicateIds: Int
) {
    val hasWarnings: Boolean
        get() = orphanItems > 0 || duplicateIds > 0
}

/**
 * Conversión entre el modelo de dominio y el modelo del archivo de respaldo.
 *
 * Funciones puras (sin Android) para poder probarlas en la JVM.
 */
object BackupDataMapper {

    /**
     * Construye el contenido del respaldo a partir del estado actual.
     */
    fun toBackupData(
        items: List<VaultItem>,
        folders: List<Folder>,
        vaultId: String,
        createdAt: Long
    ): BackupData {
        return BackupData(
            createdAt = createdAt,
            vaultId = vaultId,
            folders = folders.map { folder ->
                BackupFolder(
                    id = folder.id,
                    name = folder.name,
                    sortOrder = folder.sortOrder,
                    createdAt = folder.createdAt
                )
            },
            items = items.map { item ->
                BackupItem(
                    id = item.id,
                    title = item.title,
                    domain = item.domain,
                    username = item.username,
                    folderId = item.folderId,
                    isFavorite = item.isFavorite,
                    isTrashed = item.isTrashed,
                    allowSubdomains = item.allowSubdomains,
                    createdAt = item.createdAt,
                    modifiedAt = item.modifiedAt,
                    payload = item.payload
                )
            }
        )
    }

    /**
     * Valida el contenido descifrado de un respaldo y resume sus datos para
     * la vista previa. No modifica la bóveda actual.
     */
    fun toRestorePreview(data: BackupData): RestorePreview {
        val folderIds = HashSet<String>()
        var duplicateFolders = 0
        for (folder in data.folders) {
            if (!folderIds.add(folder.id)) duplicateFolders++
        }

        val itemIds = HashSet<String>()
        var duplicateItems = 0
        var favorites = 0
        var trashed = 0
        var orphans = 0
        for (item in data.items) {
            if (!itemIds.add(item.id)) duplicateItems++
            if (item.isFavorite) favorites++
            if (item.isTrashed) trashed++
            if (item.folderId != null && item.folderId !in folderIds) orphans++
        }

        return RestorePreview(
            createdAt = data.createdAt,
            vaultId = data.vaultId,
            totalItems = data.items.size,
            activeItems = data.items.size - trashed,
            favoriteItems = favorites,
            trashedItems = trashed,
            folderCount = data.folders.size,
            orphanItems = orphans,
            duplicateIds = duplicateItems + duplicateFolders
        )
    }

    /**
     * Convierte el respaldo en carpetas de dominio.
     */
    fun toDomainFolders(data: BackupData): List<Folder> {
        return data.folders.map { folder ->
            Folder(
                id = folder.id,
                name = folder.name,
                sortOrder = folder.sortOrder,
                createdAt = folder.createdAt
            )
        }
    }

    /**
     * Convierte el respaldo en elementos de dominio.
     *
     * Los elementos que apuntan a una carpeta inexistente quedan sin carpeta
     * (la vista previa lo advierte con [RestorePreview.orphanItems]).
     */
    fun toDomainItems(data: BackupData): List<VaultItem> {
        val folderIds = data.folders.map { it.id }.toSet()
        return data.items.map { item ->
            VaultItem(
                id = item.id,
                title = item.title,
                domain = item.domain,
                username = item.username,
                folderId = item.folderId?.takeIf { it in folderIds },
                isFavorite = item.isFavorite,
                isTrashed = item.isTrashed,
                allowSubdomains = item.allowSubdomains,
                createdAt = item.createdAt,
                modifiedAt = item.modifiedAt,
                payload = item.payload
            )
        }
    }
}
