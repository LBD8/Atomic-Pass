package local.atomicpass.data.repository

import android.content.Context
import local.atomicpass.domain.autofill.AutofillNativeAssociation
import local.atomicpass.security.VaultManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Asociación confirmada por el usuario entre un elemento de la bóveda y una
 * app nativa (fase 8).
 *
 * El autocompletado para apps nativas SOLO se ofrece si existe una fila aquí
 * (paquete + huella de firma SHA-256 verificada en el momento del uso).
 * Nunca se crea automáticamente: siempre hay confirmación explícita.
 */
class AutofillAssociationRepository private constructor(
    private val context: Context,
    private val vaultManager: VaultManager
) {

    companion object {
        @Volatile
        private var INSTANCE: AutofillAssociationRepository? = null

        fun getInstance(
            context: Context,
            vaultManager: VaultManager
        ): AutofillAssociationRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AutofillAssociationRepository(
                    context.applicationContext,
                    vaultManager
                ).also { INSTANCE = it }
            }
        }
    }

    private fun db() = vaultManager.getDatabaseHelperIfUnlocked(context)

    suspend fun add(itemId: String, packageName: String, signatureSha256: String) =
        withContext(Dispatchers.IO) {
            val database = db() ?: return@withContext
            database.getWritableDatabaseWithKey().execSQL(
                """
                INSERT OR REPLACE INTO autofill_associations
                (id, item_id, package_name, signature_sha256, created_at)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    "$itemId|$packageName",
                    itemId,
                    packageName,
                    signatureSha256,
                    System.currentTimeMillis()
                )
            )
        }

    suspend fun removeForItem(itemId: String) = withContext(Dispatchers.IO) {
        val database = db() ?: return@withContext
        database.getWritableDatabaseWithKey()
            .execSQL("DELETE FROM autofill_associations WHERE item_id = ?", arrayOf<Any?>(itemId))
    }

    suspend fun getAll(): List<AutofillNativeAssociation> = withContext(Dispatchers.IO) {
        val database = db() ?: return@withContext emptyList()
        val cursor = database.getReadableDatabaseWithKey().query(
            "SELECT item_id, package_name FROM autofill_associations"
        )
        try {
            val result = mutableListOf<AutofillNativeAssociation>()
            while (cursor.moveToNext()) {
                result.add(
                    AutofillNativeAssociation(
                        itemId = cursor.getString(0),
                        packageName = cursor.getString(1)
                    )
                )
            }
            result
        } finally {
            cursor.close()
        }
    }

    /**
     * Asociaciones del paquete indicado: itemId → huella de firma guardada
     * en el momento de la confirmación, para revalidarla en cada uso.
     */
    suspend fun getForPackage(packageName: String): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val database = db() ?: return@withContext emptyList()
            val cursor = database.getReadableDatabaseWithKey().query(
                "SELECT item_id, signature_sha256 FROM autofill_associations " +
                    "WHERE package_name = ?",
                arrayOf<Any?>(packageName)
            )
            try {
                val result = mutableListOf<Pair<String, String>>()
                while (cursor.moveToNext()) {
                    result.add(cursor.getString(0) to cursor.getString(1))
                }
                result
            } finally {
                cursor.close()
            }
        }
}
