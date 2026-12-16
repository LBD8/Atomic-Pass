package local.atomicpass.data.transfer

import local.atomicpass.crypto.Base32
import local.atomicpass.crypto.CsvImportData
import local.atomicpass.crypto.CsvImportFormat
import local.atomicpass.crypto.CsvImportRow
import local.atomicpass.crypto.CsvRowError
import local.atomicpass.crypto.MigrationEntry
import local.atomicpass.crypto.MigrationPayloadData
import local.atomicpass.crypto.TotpPayload
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del mapeador de importación (fase 7). Todos los datos son
 * ficticios.
 */
class ImportMapperTest {

    private fun row(
        title: String,
        url: String? = null,
        username: String? = null,
        password: String? = null,
        notes: String? = null,
        folderName: String? = null,
        favorite: Boolean = false,
        totp: TotpPayload? = null,
        rowIndex: Int = 1
    ) = CsvImportRow(
        rowIndex = rowIndex,
        title = title,
        url = url,
        username = username,
        password = password,
        notes = notes,
        folderName = folderName,
        favorite = favorite,
        totp = totp,
        warnings = emptyList()
    )

    private fun csvData(vararg rows: CsvImportRow) = CsvImportData(
        format = CsvImportFormat.BITWARDEN,
        rows = rows.toList(),
        errors = emptyList()
    )

    @Test
    fun `csv se mapea a elementos con dominio carpeta y payload`() {
        val seed = "JBSWY3DPEHPK3PXP"
        val plan = ImportMapper.fromCsv(
            data = csvData(
                row(
                    title = "Banco de prueba",
                    url = "https://banco.ejemplo/login",
                    username = "juan",
                    password = "clave-ficticia",
                    notes = "PIN 1234",
                    folderName = "Trabajo",
                    favorite = true,
                    totp = TotpPayload(secretBase32 = seed),
                    rowIndex = 1
                )
            ),
            existingFolders = emptyList(),
            existingItems = emptyList(),
            skipDuplicates = true
        )

        assertEquals(1, plan.importableCount)
        assertEquals(1, plan.foldersToCreate.size)
        assertEquals("Trabajo", plan.foldersToCreate[0].name)

        val item = plan.itemsToImport[0]
        assertEquals("Banco de prueba", item.title)
        assertEquals("banco.ejemplo", item.domain) // host extraído de la URL
        assertEquals("juan", item.username)
        assertTrue(item.isFavorite)
        assertEquals(plan.foldersToCreate[0].id, item.folderId)
        assertEquals("clave-ficticia", item.payload.password)
        assertEquals("PIN 1234", item.payload.notes)
        assertNotNull(item.payload.totp)
    }

    @Test
    fun `carpeta existente se reutiliza sin crear otra`() {
        val existing = Folder(id = "f-1", name = "Trabajo")
        val plan = ImportMapper.fromCsv(
            data = csvData(row(title = "Sitio", folderName = "trabajo", rowIndex = 1)),
            existingFolders = listOf(existing),
            existingItems = emptyList(),
            skipDuplicates = true
        )

        assertTrue(plan.foldersToCreate.isEmpty())
        assertEquals("f-1", plan.itemsToImport[0].folderId)
    }

    @Test
    fun `duplicados con la bóveda se omiten o se importan según opción`() {
        val existing = VaultItem(
            title = "Banco de prueba",
            username = "juan",
            domain = "banco.ejemplo"
        )
        val data = csvData(
            row(title = "Banco de prueba", url = "https://banco.ejemplo", username = "juan")
        )

        val skipped = ImportMapper.fromCsv(data, emptyList(), listOf(existing), true)
        assertEquals(0, skipped.importableCount)
        assertEquals(1, skipped.duplicateCount)

        val imported = ImportMapper.fromCsv(data, emptyList(), listOf(existing), false)
        assertEquals(1, imported.importableCount)
        assertEquals(0, imported.duplicateCount)
    }

    @Test
    fun `duplicados dentro del mismo archivo se omiten`() {
        val data = csvData(
            row(title = "Sitio", username = "ana", rowIndex = 1),
            row(title = "sitio ", username = "ana", rowIndex = 2)
        )

        val plan = ImportMapper.fromCsv(data, emptyList(), emptyList(), true)

        assertEquals(1, plan.importableCount)
        assertEquals(1, plan.duplicateCount)
    }

    @Test
    fun `errores por fila se exponen en el plan`() {
        val data = CsvImportData(
            format = CsvImportFormat.BITWARDEN,
            rows = listOf(row(title = "Válido", rowIndex = 1)),
            errors = listOf(CsvRowError(4, "Fila sin título"))
        )

        val plan = ImportMapper.fromCsv(data, emptyList(), emptyList(), true)

        assertEquals(1, plan.importableCount)
        assertTrue(plan.errorLines.any { it.contains("Fila 4") && it.contains("sin título") })
    }

    @Test
    fun `migración genera elementos TOTP y errores por entrada`() {
        val secret = ByteArray(20) { it.toByte() }
        val seed = Base32.encode(secret)
        val payload = MigrationPayloadData(
            entries = listOf(
                MigrationEntry("Emisor A", "cuenta-a", TotpPayload(secretBase32 = seed), null),
                MigrationEntry("Emisor HOTP", null, null, "HOTP no soportado (Atomic Pass usa TOTP)")
            ),
            version = 1,
            batchSize = 1,
            batchIndex = 0
        )

        val plan = ImportMapper.fromMigration(payload, emptyList(), true)

        assertEquals(1, plan.importableCount)
        assertEquals(1, plan.errorLines.size)
        val item = plan.itemsToImport[0]
        assertEquals("Emisor A", item.title)
        assertEquals("cuenta-a", item.username)
        assertEquals("SHA1", item.payload.totp!!.algorithm)
        assertNull(item.domain)
        assertNull(item.folderId)
    }

    @Test
    fun `duplicados de migración contra la bóveda`() {
        val secret = ByteArray(20) { it.toByte() }
        val existing = VaultItem(
            title = "Emisor A",
            username = "cuenta",
            payload = local.atomicpass.crypto.VaultPayload(
                totp = TotpPayload(secretBase32 = Base32.encode(secret))
            )
        )
        val payload = MigrationPayloadData(
            entries = listOf(
                MigrationEntry("Emisor A", "cuenta", TotpPayload(secretBase32 = Base32.encode(secret)), null)
            ),
            version = 1,
            batchSize = 1,
            batchIndex = 0
        )

        val plan = ImportMapper.fromMigration(payload, listOf(existing), true)

        assertEquals(0, plan.importableCount)
        assertEquals(1, plan.duplicateCount)
    }
}
