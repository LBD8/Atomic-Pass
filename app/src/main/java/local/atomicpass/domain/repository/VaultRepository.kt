package local.atomicpass.domain.repository

import local.atomicpass.domain.model.AutofillItemMetadata
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.model.VaultItemSearchResult

interface VaultRepository {

    /**
     * Guarda un nuevo elemento y devuelve su ID.
     */
    suspend fun saveItem(item: VaultItem): String

    /**
     * Actualiza un elemento existente.
     */
    suspend fun updateItem(item: VaultItem)

    /**
     * Obtiene un elemento por su ID.
     */
    suspend fun getItemById(id: String): VaultItem?

    /**
     * Obtiene todos los elementos no eliminados, opcionalmente filtrados por carpeta.
     */
    suspend fun getAllItems(folderId: String? = null): List<VaultItem>

    /**
     * Búsqueda instantánea por título o dominio.
     */
    suspend fun searchItems(query: String, folderId: String? = null): VaultItemSearchResult

    /**
     * Obtiene elementos favoritos.
     */
    suspend fun getFavoriteItems(): List<VaultItem>

    /**
     * Obtiene elementos en papelera.
     */
    suspend fun getTrashedItems(): List<VaultItem>

    /**
     * Obtiene todos los elementos, incluidos los de la papelera.
     * Usado para exportar la bóveda completa a un respaldo.
     */
    suspend fun getAllItemsIncludingTrashed(): List<VaultItem>

    /**
     * Marca/desmarca como favorito.
     */
    suspend fun toggleFavorite(id: String, isFavorite: Boolean)

    /**
     * Mueve a papelera o restaura desde ella.
     */
    suspend fun setTrashed(id: String, isTrashed: Boolean)

    /**
     * Elimina definitivamente un elemento de la papelera.
     */
    suspend fun deletePermanently(id: String)

    // Carpetas

    suspend fun saveFolder(folder: Folder): String

    suspend fun getAllFolders(): List<Folder>

    suspend fun deleteFolder(id: String)

    /**
     * Reemplaza todo el contenido de la bóveda (carpetas y elementos) en una
     * única transacción. Se usa para restaurar un respaldo tras validar su
     * contenido: la bóveda actual no se toca hasta que la restauración
     * esté confirmada y validada.
     */
    suspend fun replaceAll(folders: List<Folder>, items: List<VaultItem>)

    /**
     * Añade carpetas y elementos nuevos en una única transacción, sin
     * tocar lo que ya existe. Se usa para importaciones: si algo falla a
     * mitad, no queda nada importado a medias.
     */
    suspend fun addFoldersAndItems(folders: List<Folder>, items: List<VaultItem>)

    /**
     * Metadatos ligeros de todos los elementos activos (no papelera) para
     * el autocompletado (fase 8). Solo columnas de texto no secretas: no
     * se descifra ningún payload.
     */
    suspend fun getItemMetadataForAutofill(): List<AutofillItemMetadata>
}
