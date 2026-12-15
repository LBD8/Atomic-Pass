package local.atomicpass.data.backup

import local.atomicpass.crypto.BackupData
import local.atomicpass.crypto.BackupFolder
import local.atomicpass.crypto.BackupItem
import local.atomicpass.crypto.TotpPayload
import local.atomicpass.crypto.VaultPayload
import local.atomicpass.domain.model.Folder
import local.atomicpass.domain.model.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del mapeador dominio ↔ respaldo con datos ficticios.
 */
class BackupDataMapperTest {

    @Test
    fun `mapeo de ida y vuelta conserva los datos`() {
        val folder = Folder(id = "f1", name = "Trabajo", sortOrder = 2, createdAt = 100L)
        val item = VaultItem(
            id = "i1",
            title = "Correo de prueba",
            domain = "correo.ejemplo",
            username = "usuario",
            folderId = "f1",
            isFavorite = true,
            isTrashed = false,
            createdAt = 100L,
            modifiedAt = 200L,
            payload = VaultPayload(
                password = "clave-ficticia",
                totp = TotpPayload(secretBase32 = "JBSWY3DPEHPK3PXP")
            )
        )

        val data = BackupDataMapper.toBackupData(
            items = listOf(item),
            folders = listOf(folder),
            vaultId = "default-vault",
            createdAt = 500L
        )
        val restoredFolders = BackupDataMapper.toDomainFolders(data)
        val restoredItems = BackupDataMapper.toDomainItems(data)

        assertEquals(listOf(folder), restoredFolders)
        assertEquals(listOf(item), restoredItems)
        assertEquals("default-vault", data.vaultId)
        assertEquals(500L, data.createdAt)
    }

    @Test
    fun `la vista previa resume los conteos`() {
        val data = BackupData(
            createdAt = 1000L,
            vaultId = "default-vault",
            folders = listOf(
                BackupFolder(id = "f1", name = "A"),
                BackupFolder(id = "f2", name = "B")
            ),
            items = listOf(
                BackupItem(id = "i1", title = "Uno", isFavorite = true),
                BackupItem(id = "i2", title = "Dos", isTrashed = true),
                BackupItem(id = "i3", title = "Tres")
            )
        )

        val preview = BackupDataMapper.toRestorePreview(data)

        assertEquals(3, preview.totalItems)
        assertEquals(2, preview.activeItems)
        assertEquals(1, preview.favoriteItems)
        assertEquals(1, preview.trashedItems)
        assertEquals(2, preview.folderCount)
        assertFalse(preview.hasWarnings)
    }

    @Test
    fun `elementos con carpeta inexistente generan aviso y quedan sin carpeta`() {
        val data = BackupData(
            createdAt = 1000L,
            vaultId = "default-vault",
            folders = emptyList(),
            items = listOf(
                BackupItem(id = "i1", title = "Uno", folderId = "carpeta-que-no-existe")
            )
        )

        val preview = BackupDataMapper.toRestorePreview(data)
        val items = BackupDataMapper.toDomainItems(data)

        assertEquals(1, preview.orphanItems)
        assertTrue(preview.hasWarnings)
        assertNull(items[0].folderId)
    }

    @Test
    fun `ids duplicados generan aviso`() {
        val data = BackupData(
            createdAt = 1000L,
            vaultId = "default-vault",
            folders = listOf(BackupFolder(id = "f1", name = "A")),
            items = listOf(
                BackupItem(id = "i1", title = "Uno"),
                BackupItem(id = "i1", title = "Duplicado")
            )
        )

        val preview = BackupDataMapper.toRestorePreview(data)

        assertEquals(1, preview.duplicateIds)
        assertTrue(preview.hasWarnings)
    }

    @Test
    fun `respaldo vacío produce vista previa válida sin avisos`() {
        val preview = BackupDataMapper.toRestorePreview(
            BackupData(createdAt = 0L, vaultId = "default-vault")
        )

        assertEquals(0, preview.totalItems)
        assertFalse(preview.hasWarnings)
    }
}
