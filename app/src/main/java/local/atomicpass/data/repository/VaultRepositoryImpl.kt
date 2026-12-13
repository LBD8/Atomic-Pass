package local.atomicpass.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import local.atomicpass.domain.model.VaultItemSearchResult
import local.atomicpass.domain.repository.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import local.atomicpass.security.VaultManager

class VaultRepositoryImpl private constructor(
    context: Context,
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

    private val dbHelper by lazy {
        local.atomicpass.db.VaultDatabaseHelper.getInstance(
            context,
            vaultManager.getVaultKey()
        )
    }

    override suspend fun saveItem(item: VaultItem): String {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getWritableDatabaseWithKey()
            val id = item.id
            val values = ContentValues().apply {
                put("id", id)
                put("title", item.title)
                put("domain", item.domain)
                put("username", item.username)
                put("folder_id", item.folderId)
                put("is_favorite", if (item.isFavorite) 1 else 0)
                put("is_trashed", if (item.isTrashed) 1 else 0)
                put("created_at", item.createdAt)
                put("modified_at", item.modifiedAt)
                put("encrypted_payload", item.encryptedPayload)
                put("payload_version", item.payloadVersion)
            }
            // Upsert: si el ID ya existe se reemplaza, dejando estado consistente.
            db.insertWithOnConflict(
                "vault_items",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            id
        }
    }

    override suspend fun updateItem(item: VaultItem) {
        withContext(Dispatchers.IO) {
            val db = dbHelper.getWritableDatabaseWithKey()
            val values = ContentValues().apply {
                put("title", item.title)
                put("domain", item.domain)
                put("username", item.username)
                put("folder_id", item.folderId)
                put("is_favorite", if (item.isFavorite) 1 else 0)
                put("is_trashed", if (item.isTrashed) 1 else 0)
                put("modified_at", item.modifiedAt)
                put("encrypted_payload", item.encryptedPayload)
                put("payload_version", item.payloadVersion)
            }
            db.update("vault_items", values, "id = ?", arrayOf(item.id))
        }
    }

    override suspend fun getItemById(id: String): VaultItem? {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getReadableDatabaseWithKey()
            val cursor = db.query(
                "vault_items",
                null,
                "id = ?",
                arrayOf(id),
                null,
                null,
                null
            )
            try {
                if (cursor.moveToFirst()) cursorToItem(cursor) else null
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getAllItems(folderId: String?): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getReadableDatabaseWithKey()
            val selection = if (folderId != null) "is_trashed = 0 AND folder_id = ?" else "is_trashed = 0"
            val selectionArgs = if (folderId != null) arrayOf(folderId) else null
            val cursor = db.query(
                "vault_items",
                null,
                selection,
                selectionArgs,
                null,
                null,
                "modified_at DESC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun searchItems(query: String, folderId: String?): VaultItemSearchResult {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getReadableDatabaseWithKey()
            val likeQuery = "%$query%"
            val selection = if (folderId != null) {
                "is_trashed = 0 AND folder_id = ? AND (title LIKE ? OR domain LIKE ? OR username LIKE ?)"
            } else {
                "is_trashed = 0 AND (title LIKE ? OR domain LIKE ? OR username LIKE ?)"
            }
            val selectionArgs = if (folderId != null) {
                arrayOf(folderId, likeQuery, likeQuery, likeQuery)
            } else {
                arrayOf(likeQuery, likeQuery, likeQuery)
            }
            val cursor = db.query(
                "vault_items",
                null,
                selection,
                selectionArgs,
                null,
                null,
                "modified_at DESC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor))
                }
                VaultItemSearchResult(items = items, totalCount = items.size)
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getFavoriteItems(): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getReadableDatabaseWithKey()
            val cursor = db.query(
                "vault_items",
                null,
                "is_trashed = 0 AND is_favorite = 1",
                null,
                null,
                null,
                "modified_at DESC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun getTrashedItems(): List<VaultItem> {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getReadableDatabaseWithKey()
            val cursor = db.query(
                "vault_items",
                null,
                "is_trashed = 1",
                null,
                null,
                null,
                "modified_at DESC"
            )
            try {
                val items = mutableListOf<VaultItem>()
                while (cursor.moveToNext()) {
                    items.add(cursorToItem(cursor))
                }
                items
            } finally {
                cursor.close()
            }
        }
    }

    override suspend fun toggleFavorite(id: String, isFavorite: Boolean) {
        withContext(Dispatchers.IO) {
            val db = dbHelper.getWritableDatabaseWithKey()
            val values = ContentValues().apply {
                put("is_favorite", if (isFavorite) 1 else 0)
                put("modified_at", System.currentTimeMillis())
            }
            db.update("vault_items", values, "id = ?", arrayOf(id))
        }
    }

    override suspend fun setTrashed(id: String, isTrashed: Boolean) {
        withContext(Dispatchers.IO) {
            val db = dbHelper.getWritableDatabaseWithKey()
            val values = ContentValues().apply {
                put("is_trashed", if (isTrashed) 1 else 0)
                put("modified_at", System.currentTimeMillis())
            }
            db.update("vault_items", values, "id = ?", arrayOf(id))
        }
    }

    override suspend fun deletePermanently(id: String) {
        withContext(Dispatchers.IO) {
            val db = dbHelper.getWritableDatabaseWithKey()
            db.delete("vault_items", "id = ?", arrayOf(id))
        }
    }

    override suspend fun saveFolder(folder: Folder): String {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getWritableDatabaseWithKey()
            val id = folder.id
            val values = ContentValues().apply {
                put("id", id)
                put("name", folder.name)
                put("sort_order", folder.sortOrder)
                put("created_at", folder.createdAt)
            }
            db.insert("folders", null, values)
            id
        }
    }

    override suspend fun getAllFolders(): List<Folder> {
        return withContext(Dispatchers.IO) {
            val db = dbHelper.getReadableDatabaseWithKey()
            val cursor = db.query(
                "folders",
                null,
                null,
                null,
                null,
                null,
                "sort_order ASC"
            )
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
            val db = dbHelper.getWritableDatabaseWithKey()
            db.delete("folders", "id = ?", arrayOf(id))
        }
    }

    private fun cursorToItem(cursor: android.database.Cursor): VaultItem {
        val getString = { index: Int ->
            if (cursor.isNull(index)) null else cursor.getString(index)
        }
        return VaultItem(
            id = getString(cursor.getColumnIndexOrThrow("id")) ?: "",
            title = getString(cursor.getColumnIndexOrThrow("title")) ?: "",
            domain = getString(cursor.getColumnIndexOrThrow("domain")),
            username = getString(cursor.getColumnIndexOrThrow("username")),
            folderId = getString(cursor.getColumnIndexOrThrow("folder_id")),
            isFavorite = cursor.getInt(cursor.getColumnIndexOrThrow("is_favorite")) == 1,
            isTrashed = cursor.getInt(cursor.getColumnIndexOrThrow("is_trashed")) == 1,
            createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
            modifiedAt = cursor.getLong(cursor.getColumnIndexOrThrow("modified_at")),
            encryptedPayload = cursor.getBlob(cursor.getColumnIndexOrThrow("encrypted_payload")) ?: ByteArray(0),
            payloadVersion = cursor.getInt(cursor.getColumnIndexOrThrow("payload_version"))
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
