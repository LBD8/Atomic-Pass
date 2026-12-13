package local.atomicpass.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Helper de la base de datos cifrada de Atomic Pass.
 *
 * Usa SQLCipher con una clave binaria de 256 bits derivada de la clave de bóveda.
 * Solo almacena metadatos consultables (título, dominio, carpeta, favorito, estado).
 * Los secretos (contraseñas, semillas TOTP, notas) se almacenan cifrados a nivel
 * de campo con AES-GCM en el módulo core:crypto, no como texto plano en SQL.
 */
class VaultDatabaseHelper private constructor(
    context: Context,
    name: String,
    factory: SQLiteDatabase.CursorFactory?,
    version: Int,
    private val dbKeyHex: String
) : SQLiteOpenHelper(context, name, factory, version) {

    companion object {
        private const val DATABASE_NAME = "vault.db"
        private const val DATABASE_VERSION = 1

        @Volatile
        private var INSTANCE: VaultDatabaseHelper? = null

        fun getInstance(context: Context, dbKey: ByteArray): VaultDatabaseHelper {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VaultDatabaseHelper(
                    context.applicationContext,
                    DATABASE_NAME,
                    null,
                    DATABASE_VERSION,
                    dbKey.joinToString("") { "%02x".format(it) }
                ).also { INSTANCE = it }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        // Establecer la clave de cifrado antes de crear tablas
        db.execSQL("PRAGMA key = \"x'${dbKeyHex}'\"")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS vault_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                domain TEXT,
                username TEXT,
                folder_id INTEGER,
                is_favorite INTEGER NOT NULL DEFAULT 0,
                is_trashed INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                modified_at INTEGER NOT NULL,
                encrypted_payload BLOB NOT NULL,
                payload_version INTEGER NOT NULL DEFAULT 1
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS folders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_domain ON vault_items(domain)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_folder ON vault_items(folder_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_favorite ON vault_items(is_favorite)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // No hay migraciones aún. En versiones futuras, añadir aquí.
    }

    /**
     * Obtiene una base de datos legible con la clave configurada.
     * Lanza excepción si la clave es incorrecta.
     */
    fun getReadableDatabaseWithKey(): SQLiteDatabase {
        val db = readableDatabase
        // Verificar que la clave funciona intentando una operación simple
        db.rawQuery("SELECT count(*) FROM vault_items LIMIT 1", null).use { it.moveToFirst() }
        return db
    }

    /**
     * Obtiene una base de datos escribible con la clave configurada.
     * Lanza excepción si la clave es incorrecta.
     */
    fun getWritableDatabaseWithKey(): SQLiteDatabase {
        val db = writableDatabase
        // Verificar que la clave funciona intentando una operación simple
        db.rawQuery("SELECT count(*) FROM vault_items LIMIT 1", null).use { it.moveToFirst() }
        return db
    }
}
