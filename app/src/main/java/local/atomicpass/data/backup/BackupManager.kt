package local.atomicpass.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import local.atomicpass.crypto.BackupFileCodec
import local.atomicpass.crypto.BackupFileHeader
import local.atomicpass.crypto.FormatVersion
import local.atomicpass.domain.repository.VaultRepository
import local.atomicpass.security.VaultManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gestor de respaldos cifrados de Atomic Pass.
 *
 * - Cada archivo usa una clave aleatoria propia (DEK) y envuelve la clave de
 *   bóveda con la contraseña maestra incrustada.
 * - Escritura atómica: archivo temporal + rename (con alternativa directa si
 *   el proveedor no soporta rename).
 * - Retención por defecto de 5 respaldos.
 * - Carpeta elegida con SAF (Storage Access Framework).
 * - Validación completa antes de restaurar.
 *
 * Requiere que la bóveda esté desbloqueada para crear y restaurar.
 */
class BackupManager private constructor(
    private val context: Context,
    private val repository: VaultRepository,
    private val vaultManager: VaultManager
) {

    companion object {
        @Volatile
        private var INSTANCE: BackupManager? = null

        fun getInstance(
            context: Context,
            repository: VaultRepository,
            vaultManager: VaultManager
        ): BackupManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: BackupManager(
                    context.applicationContext,
                    repository,
                    vaultManager
                ).also { INSTANCE = it }
            }
        }

        /** Retención por defecto: conservar los 5 respaldos más recientes. */
        const val DEFAULT_RETENTION = 5

        /** Extensión de los archivos de respaldo. */
        const val EXTENSION = ".apbk"

        /** Prefijo de los nombres de archivo de respaldo. */
        const val FILE_PREFIX = "atomicpass_"

        private const val PREFS_NAME = "atomic_pass_backup"
        private const val KEY_FOLDER_URI = "backup_folder_uri"
        private const val MIME_BACKUP = "application/octet-stream"
    }

    /**
     * Estado observable de operaciones en curso.
     */
    private val _state: MutableStateFlow<BackupState> = MutableStateFlow(BackupState.Idle)
    val state: StateFlow<BackupState> = _state

    /**
     * Crea un respaldo completo de la bóveda actual.
     *
     * Debe llamarse con la bóveda desbloqueada y con carpeta SAF configurada.
     *
     * @return Uri del documento creado.
     */
    suspend fun createBackup(): Uri {
        _state.value = BackupState.Creating

        return try {
            require(vaultManager.isUnlocked()) { "La bóveda está bloqueada" }

            val vaultKey = vaultManager.getVaultKey()
            val wrappedWithPassword = vaultManager.getPasswordWrappedVaultKeyBlob()
                ?: throw IllegalStateException("Falta la clave envuelta con contraseña")

            val items = repository.getAllItemsIncludingTrashed()
            val folders = repository.getAllFolders()
            val now = System.currentTimeMillis()
            val vaultId = "default-vault" // id fijo actual; multi-bóveda en el futuro

            val data = BackupDataMapper.toBackupData(
                items = items,
                folders = folders,
                vaultId = vaultId,
                createdAt = now
            )

            val fileBytes = BackupFileCodec.encode(data, vaultKey, wrappedWithPassword)

            val folderUri = getBackupFolderUri()
                ?: throw IllegalStateException("No hay carpeta de respaldos configurada")

            val fileName = buildFileName(now)
            val createdUri = writeAtomic(folderUri, fileName, fileBytes)

            // La retención se aplica después de crear: nunca borra el recién hecho.
            enforceRetention(folderUri)

            _state.value = BackupState.Success(createdUri)
            createdUri
        } catch (e: Exception) {
            _state.value = BackupState.Error(e.message ?: "Error al crear respaldo")
            throw e
        }
    }

    /**
     * Lee la cabecera de un archivo de respaldo sin descifrarlo (vista previa).
     */
    suspend fun readBackupHeader(uri: Uri): BackupFileHeader {
        return withContext(Dispatchers.IO) {
            val bytes = readAllBytes(uri)
            BackupFileCodec.readHeader(bytes)
        }
    }

    /**
     * Valida un archivo de respaldo y devuelve la vista previa para confirmación.
     *
     * No modifica la bóveda actual.
     *
     * @param uri archivo de respaldo.
     * @param password contraseña maestra (restauración en otro teléfono),
     *   o null para usar la clave de bóveda actual (este teléfono).
     */
    suspend fun validateBackup(
        uri: Uri,
        password: CharArray? = null
    ): RestorePreview {
        return withContext(Dispatchers.IO) {
            val bytes = readAllBytes(uri)
            val data = if (password != null) {
                BackupFileCodec.decryptWithPassword(bytes, password)
            } else {
                require(vaultManager.isUnlocked()) { "La bóveda está bloqueada" }
                BackupFileCodec.decryptWithVaultKey(bytes, vaultManager.getVaultKey())
            }
            BackupDataMapper.toRestorePreview(data)
        }
    }

    /**
     * Restaura un respaldo validado, reemplazando toda la bóveda.
     *
     * El reemplazo es transaccional: si algo falla a mitad de la escritura,
     * la base de datos queda como estaba. La validación previa
     * ([validateBackup]) debe hacerse antes de llamar aquí.
     *
     * @param uri archivo de respaldo.
     * @param password contraseña maestra (restauración en otro teléfono),
     *   o null para usar la clave de bóveda actual.
     */
    suspend fun restoreBackup(uri: Uri, password: CharArray? = null) {
        _state.value = BackupState.Restoring

        try {
            require(vaultManager.isUnlocked()) { "La bóveda está bloqueada" }

            val bytes = readAllBytes(uri)
            val data = if (password != null) {
                BackupFileCodec.decryptWithPassword(bytes, password)
            } else {
                BackupFileCodec.decryptWithVaultKey(bytes, vaultManager.getVaultKey())
            }

            val folders = BackupDataMapper.toDomainFolders(data)
            val items = BackupDataMapper.toDomainItems(data)

            repository.replaceAll(folders, items)

            _state.value = BackupState.Success(uri)
        } catch (e: Exception) {
            _state.value = BackupState.Error(e.message ?: "Error al restaurar")
            throw e
        }
    }

    /**
     * Registra la carpeta elegida con el selector SAF (OpenDocumentTree).
     *
     * Pide permiso persistente de lectura/escritura; si el proveedor no lo
     * concede, la carpeta se guarda igual (el respaldo fallará al crear y
     * el usuario deberá volver a elegirla).
     */
    fun onFolderPicked(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Sin permiso persistente el acceso fallará más tarde con un
            // mensaje claro; no interrumpe la selección aquí.
        }
        saveBackupFolderUri(uri)
        _state.value = BackupState.FolderSelected(uri)
    }

    /**
     * Obtiene la carpeta configurada (null si no hay).
     */
    fun getBackupFolderUri(): Uri? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uriString = prefs.getString(KEY_FOLDER_URI, null)
        return uriString?.let { Uri.parse(it) }
    }

    /**
     * Limpia la carpeta configurada.
     */
    fun clearBackupFolder() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_FOLDER_URI).apply()
        _state.value = BackupState.Idle
    }

    // -----------------------------------------------------------------------
    // Internos
    // -----------------------------------------------------------------------

    private fun saveBackupFolderUri(uri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_FOLDER_URI, uri.toString()).apply()
    }

    /**
     * Nombre con precisión de milisegundos: evita colisiones al crear dos
     * respaldos en el mismo segundo y hace que el orden lexicográfico sea
     * también cronológico (útil para la retención).
     */
    private fun buildFileName(createdAt: Long): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
        return "${FILE_PREFIX}${sdf.format(Date(createdAt))}_v${FormatVersion.BACKUP_FILE}${EXTENSION}"
    }

    /**
     * Escribe [content] de forma atómica en [folderTreeUri] (URI de árbol SAF).
     *
     * 1. Crea un documento temporal `.tmp` hijo del directorio.
     * 2. Escribe todos los bytes y cierra el stream.
     * 3. Renombra al nombre final.
     *
     * Si el proveedor no soporta rename, escribe directamente al nombre final
     * (los bytes completos se escriben en una sola operación; un archivo a
     * medias sería rechazado al leerlo por el fallo de autenticación GCM).
     */
    private suspend fun writeAtomic(
        folderTreeUri: Uri,
        fileName: String,
        content: ByteArray
    ): Uri {
        return withContext(Dispatchers.IO) {
            val contentResolver = context.contentResolver

            // createDocument exige un DOCUMENT URI del directorio padre, no el
            // tree URI que devuelve el selector de carpetas.
            val parentDocUri = try {
                DocumentsContract.buildDocumentUriUsingTree(
                    folderTreeUri,
                    DocumentsContract.getTreeDocumentId(folderTreeUri)
                )
            } catch (e: Exception) {
                throw IllegalStateException(
                    "La carpeta de respaldos ya no es accesible. Vuelve a elegirla.", e
                )
            }

            // 1. Documento temporal
            val tempUri = try {
                DocumentsContract.createDocument(
                    contentResolver, parentDocUri, MIME_BACKUP, "$fileName.tmp"
                ) ?: throw IllegalStateException("El proveedor no devolvió documento temporal")
            } catch (e: SecurityException) {
                throw IllegalStateException(
                    "Sin permiso para escribir en la carpeta de respaldos. Vuelve a elegirla.", e
                )
            } catch (e: Exception) {
                throw IllegalStateException(
                    "No se pudo crear el archivo temporal en la carpeta elegida", e
                )
            }

            // 2. Escritura completa del contenido
            try {
                val out = contentResolver.openOutputStream(tempUri, "w")
                    ?: throw IllegalStateException("No se pudo abrir el archivo temporal")
                out.use { stream -> stream.write(content) }
            } catch (e: Exception) {
                try { DocumentsContract.deleteDocument(contentResolver, tempUri) } catch (_: Exception) {}
                throw IllegalStateException("No se pudo escribir el contenido del respaldo", e)
            }

            // 3. Rename atómico al nombre final (o escritura directa si no hay rename)
            val finalUri = try {
                DocumentsContract.renameDocument(contentResolver, tempUri, fileName)
            } catch (e: UnsupportedOperationException) {
                null
            } catch (e: Exception) {
                try { DocumentsContract.deleteDocument(contentResolver, tempUri) } catch (_: Exception) {}
                throw IllegalStateException("No se pudo finalizar el archivo de respaldo", e)
            }

            if (finalUri != null) {
                finalUri
            } else {
                // Fallback: proveedor sin rename. Escritura directa al final.
                try { DocumentsContract.deleteDocument(contentResolver, tempUri) } catch (_: Exception) {}
                val directUri = DocumentsContract.createDocument(
                    contentResolver, parentDocUri, MIME_BACKUP, fileName
                ) ?: throw IllegalStateException("No se pudo crear el archivo de respaldo")
                val out = contentResolver.openOutputStream(directUri, "w")
                    ?: throw IllegalStateException("No se pudo abrir el archivo de respaldo")
                out.use { stream -> stream.write(content) }
                directUri
            }
        }
    }

    private suspend fun readAllBytes(uri: Uri): ByteArray {
        return withContext(Dispatchers.IO) {
            val input = try {
                context.contentResolver.openInputStream(uri)
            } catch (e: Exception) {
                throw IllegalStateException("No se pudo abrir el archivo de respaldo", e)
            }
            input?.readBytes()
                ?: throw IllegalStateException("No se pudo leer el archivo de respaldo")
        }
    }

    /**
     * Borra los respaldos más antiguos dejando [DEFAULT_RETENTION].
     * Se ejecuta tras crear uno nuevo, así que nunca borra el recién creado.
     * Los archivos `.tmp` huérfanos también se limpian.
     */
    private suspend fun enforceRetention(folderTreeUri: Uri) {
        withContext(Dispatchers.IO) {
            val files = try {
                BackupQueryHelper.listBackups(context, folderTreeUri)
            } catch (_: Exception) {
                return@withContext // la limpieza nunca debe fallar la creación
            }
            for (file in files.drop(DEFAULT_RETENTION)) {
                try {
                    context.contentResolver.delete(file.uri, null, null)
                } catch (_: Exception) {
                    // Ignorar: puede reintentarse en el siguiente respaldo
                }
            }
        }
    }
}

/**
 * Estados observables de las operaciones de respaldo.
 */
sealed interface BackupState {
    object Idle : BackupState
    object Creating : BackupState
    object Restoring : BackupState
    data class Success(val uri: Uri) : BackupState
    data class Error(val message: String) : BackupState
    data class FolderSelected(val uri: Uri) : BackupState
}
