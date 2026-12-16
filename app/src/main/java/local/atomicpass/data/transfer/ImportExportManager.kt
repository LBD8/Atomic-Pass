package local.atomicpass.data.transfer

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import local.atomicpass.crypto.BackupData
import local.atomicpass.crypto.BackupFileCodec
import local.atomicpass.crypto.CsvExportRow
import local.atomicpass.crypto.CsvImporter
import local.atomicpass.crypto.CsvImportData
import local.atomicpass.crypto.CsvExporter
import local.atomicpass.crypto.MigrationPayloadData
import local.atomicpass.crypto.OtpauthMigration
import local.atomicpass.data.backup.BackupDataMapper
import local.atomicpass.domain.repository.VaultRepository
import local.atomicpass.security.VaultManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gestor de importación (CSV de otros gestores, QR de Google
 * Authenticator) y exportación (cifrada APBK v2 con contraseña
 * independiente, o CSV sin cifrar con confirmación fuerte).
 *
 * A diferencia de [local.atomicpass.data.backup.BackupManager], no guarda
 * estado: cada operación devuelve su resultado y la pantalla gestiona el
 * flujo de diálogos.
 */
class ImportExportManager private constructor(
    private val context: Context,
    private val repository: VaultRepository,
    private val vaultManager: VaultManager
) {

    companion object {
        @Volatile
        private var INSTANCE: ImportExportManager? = null

        fun getInstance(
            context: Context,
            repository: VaultRepository,
            vaultManager: VaultManager
        ): ImportExportManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ImportExportManager(
                    context.applicationContext,
                    repository,
                    vaultManager
                ).also { INSTANCE = it }
            }
        }

        /** Prefijo de los nombres de exportación. */
        const val FILE_PREFIX = "atomicpass_export_"
        const val EXTENSION_APBK = ".apbk"
        const val EXTENSION_CSV = ".csv"
    }

    // -------------------------------------------------------------------
    // Importación
    // -------------------------------------------------------------------

    /** Lee y parsea un CSV elegido con el selector SAF. */
    suspend fun parseCsv(uri: Uri): CsvImportData = withContext(Dispatchers.IO) {
        val bytes = readAllBytes(uri, "el archivo CSV")
        CsvImporter.parse(bytes)
    }

    /** Lee y parsea la URI de un QR de migración ya decodificado. */
    suspend fun parseMigration(migrationUri: String): MigrationPayloadData =
        withContext(Dispatchers.IO) {
            OtpauthMigration.parseUri(migrationUri)
        }

    /** Construye el plan de importación CSV contra el estado actual. */
    suspend fun buildCsvPlan(
        data: CsvImportData,
        skipDuplicates: Boolean
    ): ImportPlan = withContext(Dispatchers.IO) {
        ImportMapper.fromCsv(
            data = data,
            existingFolders = repository.getAllFolders(),
            existingItems = repository.getAllItemsIncludingTrashed(),
            skipDuplicates = skipDuplicates
        )
    }

    /** Construye el plan de importación de migración contra el estado actual. */
    suspend fun buildMigrationPlan(
        payload: MigrationPayloadData,
        skipDuplicates: Boolean
    ): ImportPlan = withContext(Dispatchers.IO) {
        ImportMapper.fromMigration(
            payload = payload,
            existingItems = repository.getAllItemsIncludingTrashed(),
            skipDuplicates = skipDuplicates
        )
    }

    /**
     * Ejecuta un plan validado. La escritura es transaccional: si algo
     * falla, no queda nada importado a medias.
     */
    suspend fun applyImport(plan: ImportPlan) {
        require(vaultManager.isUnlocked()) { "La bóveda está bloqueada" }
        repository.addFoldersAndItems(plan.foldersToCreate, plan.itemsToImport)
    }

    // -------------------------------------------------------------------
    // Exportación
    // -------------------------------------------------------------------

    /**
     * Exporta toda la bóveda cifrada con una contraseña independiente
     * (APBK v2). El archivo es autosuficiente: se restaura en cualquier
     * dispositivo con esa contraseña.
     *
     * Requiere bóveda desbloqueada. La contraseña se clona para cada uso
     * interno y se borra al terminar cada operación.
     */
    suspend fun exportEncrypted(uri: Uri, password: CharArray) {
        require(vaultManager.isUnlocked()) { "La bóveda está bloqueada" }
        require(password.isNotEmpty()) { "La contraseña de exportación no puede estar vacía" }

        withContext(Dispatchers.IO) {
            val data = currentBackupData()
            val bytes = BackupFileCodec.encodeExport(data, password.copyOf())
            writeAllBytes(uri, bytes)
        }
    }

    /**
     * Exporta la bóveda en CSV SIN CIFRAR (esquema Bitwarden, con
     * neutralización de fórmulas). La llamada debe estar protegida por
     * biometría reciente y confirmación explícita del usuario.
     */
    suspend fun exportCsv(uri: Uri) {
        require(vaultManager.isUnlocked()) { "La bóveda está bloqueada" }

        withContext(Dispatchers.IO) {
            val items = repository.getAllItemsIncludingTrashed()
            val folders = repository.getAllFolders().associateBy { it.id }

            val rows = items.map { item ->
                CsvExportRow(
                    folderName = item.folderId?.let { folders[it]?.name },
                    favorite = item.isFavorite,
                    title = item.title,
                    notes = item.payload.notes.ifBlank { null },
                    url = item.domain,
                    username = item.username,
                    password = item.payload.password.ifBlank { null },
                    totp = item.payload.totp
                )
            }
            val csv = CsvExporter.export(rows)
            writeAllBytes(uri, csv.toByteArray(Charsets.UTF_8))
        }
    }

    /** Nombre de archivo de exportación con marca de tiempo. */
    fun buildExportFileName(isCsv: Boolean, now: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "${FILE_PREFIX}${sdf.format(Date(now))}" +
            if (isCsv) EXTENSION_CSV else EXTENSION_APBK
    }

    // -------------------------------------------------------------------
    // Internos
    // -------------------------------------------------------------------

    /** Vuelca la bóveda completa al modelo del archivo APBK. */
    private suspend fun currentBackupData(): BackupData {
        val items = repository.getAllItemsIncludingTrashed()
        val folders = repository.getAllFolders()
        return BackupDataMapper.toBackupData(
            items = items,
            folders = folders,
            vaultId = "default-vault",
            createdAt = System.currentTimeMillis()
        )
    }

    private fun readAllBytes(uri: Uri, what: String): ByteArray {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            throw IllegalStateException("No se pudo abrir $what", e)
        }
        return input?.readBytes()
            ?: throw IllegalStateException("No se pudo leer $what")
    }

    private fun writeAllBytes(uri: Uri, content: ByteArray) {
        val out = try {
            context.contentResolver.openOutputStream(uri, "w")
        } catch (e: Exception) {
            throw IllegalStateException("No se pudo abrir el archivo de destino", e)
        }
        out?.use { stream -> stream.write(content) }
            ?: throw IllegalStateException("No se pudo escribir el archivo de destino")
    }
}
