package local.atomicpass.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Helper de la base de datos cifrada de Atomic Pass.
 *
 * Usa SQLCipher (vía [SupportOpenHelperFactory]) con una clave binaria de
 * 256 bits derivada de la clave de bóveda. La clave se aplica al abrir el
 * archivo; sin ella el archivo es ilegible.
 *
 * Solo almacena metadatos consultables (título, dominio, carpeta, favorito,
 * estado). Los secretos (contraseñas, semillas TOTP, notas) se almacenan
 * cifrados a nivel de campo con AES-GCM del módulo core:crypto.
 *
 * Los identificadores son UUID en texto (TEXT), coherentes con el modelo
 * de dominio.
 */
class VaultDatabaseHelper private constructor(
    private val openHelper: SupportSQLiteOpenHelper
) {

    companion object {
        private const val DATABASE_NAME = "vault.db"
        private const val DATABASE_VERSION = 1

        @Volatile
        private var INSTANCE: VaultDatabaseHelper? = null

        fun getInstance(context: Context, dbKey: ByteArray): VaultDatabaseHelper {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VaultDatabaseHelper(
                    SupportOpenHelperFactory(dbKey.copyOf()).create(
                        SupportSQLiteOpenHelper.Configuration.builder(context.applicationContext)
                            .name(DATABASE_NAME)
                            .callback(VaultDbCallback())
                            .build()
                    )
                ).also { INSTANCE = it }
            }
        }

        /**
         * Cierra y descarta la instancia actual.
         * Se llama al bloquear la bóveda; la siguiente apertura se hace con
         * la clave recién desenvuelta.
         */
        fun closeInstance() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }
    }

    fun getReadableDatabaseWithKey(): SupportSQLiteDatabase {
        return openHelper.readableDatabase
    }

    fun getWritableDatabaseWithKey(): SupportSQLiteDatabase {
        return openHelper.writableDatabase
    }

    fun close() {
        openHelper.close()
    }

    private class VaultDbCallback : SupportSQLiteOpenHelper.Callback(DATABASE_VERSION) {

        override fun onCreate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS vault_items (
                    id TEXT PRIMARY KEY NOT NULL,
                    title TEXT NOT NULL,
                    domain TEXT,
                    username TEXT,
                    folder_id TEXT,
                    is_favorite INTEGER NOT NULL DEFAULT 0,
                    is_trashed INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL,
                    modified_at INTEGER NOT NULL,
                    encrypted_payload BLOB NOT NULL,
                    payload_version INTEGER NOT NULL DEFAULT 1
                )
                """.trimIndent()
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS folders (
                    id TEXT PRIMARY KEY NOT NULL,
                    name TEXT NOT NULL,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )

            db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_domain ON vault_items(domain)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_folder ON vault_items(folder_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_items_favorite ON vault_items(is_favorite)")
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // No hay migraciones aún. En versiones futuras, añadir aquí.
        }
    }
}
