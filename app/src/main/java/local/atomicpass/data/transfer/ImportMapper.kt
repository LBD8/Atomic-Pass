package local.atomicpass.data.transfer

import local.atomicpass.crypto.CsvImportData
import local.atomicpass.crypto.CsvImportFormat
import local.atomicpass.crypto.MigrationPayloadData
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem

/**
 * Plan de importación listo para ejecutarse de forma transaccional.
 */
data class ImportPlan(
    /** Carpetas nuevas a crear (nombres únicos, sin las ya existentes). */
    val foldersToCreate: List<Folder>,
    /** Elementos a insertar, con folderId ya resuelto. */
    val itemsToImport: List<VaultItem>,
    /** Errores por fila para mostrar en la vista previa. */
    val errorLines: List<String>,
    /** Filas omitidas por duplicadas. */
    val duplicateCount: Int,
    /** Filas con avisos informativos (se importan igualmente). */
    val warningCount: Int
) {
    val importableCount: Int get() = itemsToImport.size
}

/**
 * Conversión de datos importados (CSV o QR de migración) a modelos de
 * dominio, con detección de duplicados y asignación de carpetas.
 *
 * Funciones puras (sin Android) para poder probarlas en la JVM.
 */
object ImportMapper {

    /**
     * Convierte un CSV parseado en un plan de importación.
     *
     * - Los duplicados (título+usuario+dominio ya presentes en la bóveda o
     *   repetidos dentro del propio archivo) se omiten si
     *   [skipDuplicates]; en otro caso se importan también.
     * - La carpeta indicada en cada fila se asigna por nombre: si ya
     *   existe en la bóveda se reutiliza; si no, se crea una nueva.
     */
    fun fromCsv(
        data: CsvImportData,
        existingFolders: List<Folder>,
        existingItems: List<VaultItem>,
        skipDuplicates: Boolean
    ): ImportPlan {
        val errorLines = data.errors.map { "Fila ${it.rowIndex}: ${it.reason}" }

        val foldersByName = HashMap<String, String>() // nombre normalizado → id
        for (folder in existingFolders) {
            foldersByName.putIfAbsent(folder.name.trim().lowercase(), folder.id)
        }
        val foldersToCreate = LinkedHashMap<String, Folder>()

        val seenInVault = HashSet(existingItems.map(::duplicateKey))
        val seenInBatch = HashSet<String>()
        var duplicateCount = 0
        var warningCount = 0
        val items = ArrayList<VaultItem>()

        for (row in data.rows) {
            warningCount += row.warnings.size

            val domain = row.url?.let(::extractDomain)
            val key = duplicateKey(row.title, row.username, domain)
            if (key in seenInVault || key in seenInBatch) {
                if (skipDuplicates) {
                    duplicateCount++
                    continue
                }
            }
            seenInBatch.add(key)

            val folderId = row.folderName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                val normalized = name.lowercase()
                foldersByName.getOrPut(normalized) {
                    val folder = Folder(name = name, sortOrder = foldersByName.size)
                    foldersToCreate.putIfAbsent(normalized, folder)
                    folder.id
                }
            }

            items.add(
                VaultItem(
                    title = row.title,
                    domain = domain,
                    username = row.username,
                    folderId = folderId,
                    isFavorite = row.favorite,
                    payload = local.atomicpass.crypto.VaultPayload(
                        password = row.password.orEmpty(),
                        totp = row.totp,
                        notes = row.notes.orEmpty()
                    )
                )
            )
        }

        return ImportPlan(
            foldersToCreate = foldersToCreate.values.toList(),
            itemsToImport = items,
            errorLines = errorLines,
            duplicateCount = duplicateCount,
            warningCount = warningCount
        )
    }

    /**
     * Convierte el contenido de un QR de migración de Google Authenticator
     * en un plan de importación (solo TOTP, sin carpetas).
     */
    fun fromMigration(
        payload: MigrationPayloadData,
        existingItems: List<VaultItem>,
        skipDuplicates: Boolean
    ): ImportPlan {
        val errorLines = payload.entries.mapNotNull { entry ->
            entry.error?.let { "«${entry.title}»: $it" }
        }

        val seenInVault = HashSet(existingItems.map(::duplicateKey))
        val seenInBatch = HashSet<String>()
        var duplicateCount = 0
        val items = ArrayList<VaultItem>()

        for (entry in payload.entries) {
            val totp = entry.totp ?: continue
            val key = duplicateKey(entry.title, entry.username, null)
            if (key in seenInVault || key in seenInBatch) {
                if (skipDuplicates) {
                    duplicateCount++
                    continue
                }
            }
            seenInBatch.add(key)

            items.add(
                VaultItem(
                    title = entry.title,
                    username = entry.username,
                    payload = local.atomicpass.crypto.VaultPayload(totp = totp)
                )
            )
        }

        return ImportPlan(
            foldersToCreate = emptyList(),
            itemsToImport = items,
            errorLines = errorLines,
            duplicateCount = duplicateCount,
            warningCount = 0
        )
    }

    /** Etiqueta de formato para la vista previa. */
    fun formatLabel(format: CsvImportFormat): String = when (format) {
        CsvImportFormat.BITWARDEN -> "Bitwarden"
        CsvImportFormat.PROTON_PASS -> "Proton Pass"
        CsvImportFormat.GOOGLE_PASSWORD_MANAGER -> "Google Password Manager"
        CsvImportFormat.GENERIC -> "CSV genérico"
    }

    // -------------------------------------------------------------------
    // Internos
    // -------------------------------------------------------------------

    private fun duplicateKey(item: VaultItem): String =
        duplicateKey(item.title, item.username, item.domain)

    private fun duplicateKey(title: String, username: String?, domain: String?): String {
        return listOf(
            title.trim().lowercase(),
            username?.trim()?.lowercase().orEmpty(),
            domain?.trim()?.lowercase().orEmpty()
        ).joinToString("\u0000")
    }

    /**
     * Extrae el host de una URL si es parseable (p. ej. de
     * https://banco.ejemplo/login sale banco.ejemplo); si no, se queda el
     * texto tal cual.
     */
    private fun extractDomain(url: String): String {
        val trimmed = url.trim()
        return try {
            val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            java.net.URI(candidate).host?.takeIf { it.isNotEmpty() } ?: trimmed
        } catch (_: Exception) {
            trimmed
        }
    }
}
