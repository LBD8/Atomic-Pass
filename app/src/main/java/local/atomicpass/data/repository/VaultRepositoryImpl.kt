package local.atomicpass.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import local.atomicpass.crypto.FormatVersion
import local.atomicpass.crypto.VaultPayload
import local.atomicpass.crypto.VaultPayloadCodec
import local.atomicpass.data.payload.FieldPayloadCrypto
import local.atomicpass.domain.model.AutofillItemMetadata
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.model.VaultItemSearchResult
import local.atomicpass.domain.repository.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import local.atomicpass.security.VaultManager

class VaultRepositoryImpl private constructor(
    private val context: Context,
    private val vaultManager: VaultManager
) : VaultRepository {

    companion object {
        @Volatile
        private var INSTANCE: VaultRepositoryImpl? = null

        fun getInstance(context: Context, vaultManager: VaultManager): VaultRepositoryImpl {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VaultRepositoryImpl(context.applicationContext, vaultManager).also {
                    INSTANCE = it
                }
            }
        }
    }

    // La base de datos se obtiene por operación: al bloquear la bóveda se
    // cierra y la siguiente apertura se hace con la clave recién desenvuelta.
    private fun writableDb() =
        vaultManager.getDatabaseHelper(context).getWritableDatabaseWithKey()

    private fun readableDb() =
        vaultManager.getDatabaseHelper(context).getReadableDatabaseWithKey()

    /**
     * Columnas de un elemento con el payload codificado y cifrado a nivel de
     * campo (AES-GCM con clave derivada de la clave de bóveda y AAD del id).
     */
    private fun contentValues(item: VaultItem): ContentValues {
        val blob = FieldPayloadCrypto.encrypt(
            vaultKey = vaultManager.getVaultKey(),
            itemId = item.id,
            plaintext = VaultPayloadCodec.encode(item.payload)
        )
        return ContentValues().apply {
            put("id", item.id)
            put("title", item.title)
            put("domain", item.domain)
            put("username", item.username)
            put("folder_id", item.folderId)
            put("is_favorite", if (item.isFavorite) 1 else 0)
            put("is_trashed", if (item.isTrashed) 1 else 0)
            put("allow_subdomains", if (item.allowSubdomains) 1 else 0)
            put("created_at", item.createdAt)
            put("modified_at", item.modifiedAt)
            put("encrypted_payload", blob)
            put("payload_version", FormatVersion.PAYLOAD)
        }
    }

    /**
     * Convierte un blob almacenado en [VaultPayload].
     *
     * Orden de interpretación:
     * 1. AES-GCM (cifrado de campo) + JSON versionado.
     * 2. JSON versionado sin cifrar (no debería existir; por seguridad).
     * 3. Legado: contraseña en UTF-8 plano de filas anteriores a la fase 4.
     */
    private fun blobToPayload(id: String, blob: ByteArray, vaultKey: ByteArray): VaultPayload {
        return try {
            VaultPayloadCodec.decode(FieldPayloadCrypto.decrypt(vaultKey, id, blob))
        } catch (e: Exception) {
            try {
                VaultPayloadCodec.decode(blob)
            } catch (e2: Exception) {
                VaultPayloadCodec.decodeLegacy(blob)
            }
        }
    }

    override suspend fun saveItem(item: VaultItem): String {
        return withContext(Dispatchers.IO) {
            val db = writableDb()
            val id = item.id
            // Upsert: si el ID ya existe se reemplaza, dejando estado consistente.
            db.insert("vault_items", SQLiteDatabase.CONFLICT_REPLACE, contentValues(item))
            id
        }
    }

    override suspend fun updateItem(item: VaultItem) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            db.update(
                "vault_items",
                SQLiteDatabase.CONFLICT_ABORT,
                contentValues(item),
                "id = ?",
                arrayOf<String?>(item.id)
            )
        }
    }

    override suspend fun getItemById(id: String): VaultItem? {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val vaultKey = vaultManager.getVaultKey()
            val cursor = db.query(
                "SELECT * FROM vault_items WHERE id = ?",
                arrayOf<Any?>(id)
            )
            try {
                if (cursor.moveToFirst()) cursorToItem(cursor, vaultKey) else null
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getAllItems(folderId: String?): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val vaultKey = vaultManager.getVaultKey()
            val sql = if (folderId != null) {
                "SELECT * FROM vault_items WHERE is_trashed = 0 AND folder_id = ? ORDER BY modified_at DESC"
            } else {
                "SELECT * FROM vault_items WHERE is_trashed = 0 ORDER BY modified_at DESC"
            }
            val cursor = if (folderId != null) {
                db.query(sql, arrayOf<Any?>(folderId))
            } else {
                db.query(sql)
            }
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor, vaultKey))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun searchItems(query: String, folderId: String?): VaultItemSearchResult {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val vaultKey = vaultManager.getVaultKey()
            val likeQuery = "%$query%"
            val sql: String
            val args: Array<Any?>
            if (folderId != null) {
                sql = "SELECT * FROM vault_items WHERE is_trashed = 0 AND folder_id = ? " +
                    "AND (title LIKE ? OR domain LIKE ? OR username LIKE ?) " +
                    "ORDER BY modified_at DESC"
                args = arrayOf(folderId, likeQuery, likeQuery, likeQuery)
            } else {
                sql = "SELECT * FROM vault_items WHERE is_trashed = 0 " +
                    "AND (title LIKE ? OR domain LIKE ? OR username LIKE ?) " +
                    "ORDER BY modified_at DESC"
                args = arrayOf(likeQuery, likeQuery, likeQuery)
            }
            val cursor = db.query(sql, args)
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor, vaultKey))
                }
                VaultItemSearchResult(items = items, totalCount = items.size)
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getFavoriteItems(): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val vaultKey = vaultManager.getVaultKey()
            val cursor = db.query(
                "SELECT * FROM vault_items WHERE is_trashed = 0 AND is_favorite = 1 " +
                    "ORDER BY modified_at DESC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor, vaultKey))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getTrashedItems(): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val vaultKey = vaultManager.getVaultKey()
            val cursor = db.query(
                "SELECT * FROM vault_items WHERE is_trashed = 1 ORDER BY modified_at DESC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor, vaultKey))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getAllItemsIncludingTrashed(): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val vaultKey = vaultManager.getVaultKey()
            val cursor = db.query(
                "SELECT * FROM vault_items ORDER BY created_at ASC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor, vaultKey))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun toggleFavorite(id: String, isFavorite: Boolean) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            val values = ContentValues().apply {
                put("is_favorite", if (isFavorite) 1 else 0)
                put("modified_at", System.currentTimeMillis())
            }
            db.update(
                "vault_items",
                SQLiteDatabase.CONFLICT_ABORT,
                values,
                "id = ?",
                arrayOf<String?>(id)
            )
        }
    }

    override suspend fun setTrashed(id: String, isTrashed: Boolean) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            val values = ContentValues().apply {
                put("is_trashed", if (isTrashed) 1 else 0)
                put("modified_at", System.currentTimeMillis())
            }
            db.update(
                "vault_items",
                SQLiteDatabase.CONFLICT_ABORT,
                values,
                "id = ?",
                arrayOf<String?>(id)
            )
        }
    }

    override suspend fun deletePermanently(id: String) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            db.delete("vault_items", "id = ?", arrayOf<String?>(id))
        }
    }

    override suspend fun saveFolder(folder: Folder): String {
        return withContext(Dispatchers.IO) {
            val db = writableDb()
            val id = folder.id
            val values = ContentValues().apply {
                put("id", id)
                put("name", folder.name)
                put("sort_order", folder.sortOrder)
                put("created_at", folder.createdAt)
            }
            db.insert("folders", SQLiteDatabase.CONFLICT_REPLACE, values)
            id
        }
    }

    override suspend fun getAllFolders(): List<Folder> {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            val cursor = db.query("SELECT * FROM folders ORDER BY sort_order ASC")
            try {
                val folders = mutableListOf<Folder>()
                while (cursor.moveToNext()) {
                    folders.add(cursorToFolder(cursor))
                }
                folders
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun deleteFolder(id: String) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            // Transaccional: los elementos de la carpeta quedan sin carpeta.
            db.beginTransaction()
            try {
                db.execSQL(
                    "UPDATE vault_items SET folder_id = NULL WHERE folder_id = ?",
                    arrayOf<Any?>(id)
                )
                db.delete("folders", "id = ?", arrayOf<String?>(id))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    override suspend fun replaceAll(folders: List<Folder>, items: List<VaultItem>) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            // Transaccional: o se restaura todo o no se cambia nada.
            db.beginTransaction()
            try {
                db.delete("vault_items", null, arrayOf<String?>())
                db.delete("folders", null, arrayOf<String?>())

                for (folder in folders) {
                    val values = ContentValues().apply {
                        put("id", folder.id)
                        put("name", folder.name)
                        put("sort_order", folder.sortOrder)
                        put("created_at", folder.createdAt)
                    }
                    db.insert("folders", SQLiteDatabase.CONFLICT_REPLACE, values)
                }

                for (item in items) {
                    db.insert("vault_items", SQLiteDatabase.CONFLICT_REPLACE, contentValues(item))
                }

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    override suspend fun addFoldersAndItems(folders: List<Folder>, items: List<VaultItem>) {
        withContext(Dispatchers.IO) {
            val db = writableDb()
            // Transaccional: la importación es todo o nada.
            db.beginTransaction()
            try {
                for (folder in folders) {
                    val values = ContentValues().apply {
                        put("id", folder.id)
                        put("name", folder.name)
                        put("sort_order", folder.sortOrder)
                        put("created_at", folder.createdAt)
                    }
                    db.insert("folders", SQLiteDatabase.CONFLICT_REPLACE, values)
                }
                for (item in items) {
                    db.insert("vault_items", SQLiteDatabase.CONFLICT_REPLACE, contentValues(item))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    override suspend fun getItemMetadataForAutofill(): List<AutofillItemMetadata> {
        return withContext(Dispatchers.IO) {
            val db = readableDb()
            // Solo metadatos no secretos; nada de payloads ni descifrado.
            val cursor = db.query(
                "SELECT id, title, username, domain, allow_subdomains " +
                    "FROM vault_items WHERE is_trashed = 0 ORDER BY title COLLATE NOCASE"
            )
            try {
                val result = mutableListOf<AutofillItemMetadata>()
                while (cursor.moveToNext()) {
                    val getString = { index: Int ->
                        if (cursor.isNull(index)) null else cursor.getString(index)
                    }
                    result.add(
                        AutofillItemMetadata(
                            itemId = cursor.getString(0),
                            title = cursor.getString(1),
                            username = getString(2),
                            domain = getString(3),
                            allowSubdomains = cursor.getInt(4) == 1
                        )
                    )
                }
                result
            } finally {
                cursor.close()
            }
        }
    }

    private fun cursorToItem(cursor: android.database.Cursor, vaultKey: ByteArray): VaultItem {
        val getString = { index: Int ->
            if (cursor.isNull(index)) null else cursor.getString(index)
        }
        val id = getString(cursor.getColumnIndexOrThrow("id")) ?: ""
        val blob = cursor.getBlob(cursor.getColumnIndexOrThrow("encrypted_payload")) ?: ByteArray(0)

        return VaultItem(
            id = id,
            title = getString(cursor.getColumnIndexOrThrow("title")) ?: "",
            domain = getString(cursor.getColumnIndexOrThrow("domain")),
            username = getString(cursor.getColumnIndexOrThrow("username")),
            folderId = getString(cursor.getColumnIndexOrThrow("folder_id")),
            isFavorite = cursor.getInt(cursor.getColumnIndexOrThrow("is_favorite")) == 1,
            isTrashed = cursor.getInt(cursor.getColumnIndexOrThrow("is_trashed")) == 1,
            allowSubdomains = cursor.getInt(cursor.getColumnIndexOrThrow("allow_subdomains")) == 1,
            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
            modifiedAt = cursor.getLong(cursor.getColumnIndexOrThrow("modified_at")),
            payload = blobToPayload(id, blob, vaultKey)
        )
    }

    private fun cursorToFolder(cursor: android.database.Cursor): Folder {
        val getString = { index: Int ->
            if (cursor.isNull(index)) null else cursor.getString(index)
        }
        return Folder(
            id = getString(cursor.getColumnIndexOrThrow("id")) ?: "",
            name = getString(cursor.getColumnIndexOrThrow("name")) ?: "",
            sortOrder = cursor.getInt(cursor.getColumnIndexOrThrow("sort_order")),
            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at"))
        )
    }
}
