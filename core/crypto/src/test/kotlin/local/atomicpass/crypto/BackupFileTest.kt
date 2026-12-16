package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Pruebas del formato de respaldo cifrado versionado.
 *
 * Todos los datos son ficticios: dominios inventados, contraseñas de prueba
 * y semillas TOTP generadas para la prueba.
 */
class BackupFileTest {

    private fun sampleVaultKey(): ByteArray = ByteArray(32) { it.toByte() }

    private fun sampleData(createdAt: Long = 1_700_000_000_000): BackupData {
        return BackupData(
            formatVersion = FormatVersion.BACKUP_FILE,
            createdAt = createdAt,
            vaultId = "default-vault",
            folders = listOf(
                BackupFolder(id = "folder-1", name = "Trabajo", sortOrder = 0, createdAt = createdAt),
                BackupFolder(id = "folder-2", name = "Personal", sortOrder = 1, createdAt = createdAt)
            ),
            items = listOf(
                BackupItem(
                    id = "item-1",
                    title = "Correo de prueba",
                    domain = "correo.ejemplo",
                    username = "usuario@correo.ejemplo",
                    folderId = "folder-1",
                    isFavorite = true,
                    isTrashed = false,
                    createdAt = createdAt,
                    modifiedAt = createdAt + 1000,
                    payload = VaultPayload(password = "contraseña-ficticia-123")
                ),
                BackupItem(
                    id = "item-2",
                    title = "Banco de prueba",
                    domain = "banco.ejemplo",
                    username = "usuario2",
                    folderId = null,
                    isFavorite = false,
                    isTrashed = true,
                    createdAt = createdAt,
                    modifiedAt = createdAt + 2000,
                    payload = VaultPayload(
                        password = "otra-contraseña-ficticia",
                        totp = TotpPayload(
                            secretBase32 = "JBSWY3DPEHPK3PXP",
                            algorithm = "SHA256",
                            digits = 8,
                            periodSeconds = 60
                        )
                    )
                )
            )
        )
    }

    /** Crea un archivo de respaldo como lo haría la app: VK + blob envuelto. */
    private fun encodedFile(
        data: BackupData = sampleData(),
        vaultKey: ByteArray = sampleVaultKey(),
        password: CharArray = "contraseña-maestra-de-prueba".toCharArray()
    ): Pair<ByteArray, ByteArray> {
        val wrapped = wrapVaultKeyWithPassword(vaultKey, password.copyOf(), data.vaultId)
        val file = BackupFileCodec.encode(data, vaultKey, wrapped.wrappedWithPassword)
        return Pair(file, vaultKey)
    }

    @Test
    fun `ida y vuelta con clave de bóveda`() {
        val data = sampleData()
        val (file, vaultKey) = encodedFile(data)

        val decoded = BackupFileCodec.decryptWithVaultKey(file, vaultKey)

        assertEquals(data, decoded)
    }

    @Test
    fun `ida y vuelta con contraseña maestra`() {
        val data = sampleData()
        val password = "contraseña-maestra-de-prueba".toCharArray()
        val (file, _) = encodedFile(data, password = password.copyOf())

        val decoded = BackupFileCodec.decryptWithPassword(file, password.copyOf())

        assertEquals(data, decoded)
    }

    @Test
    fun `la cabecera se lee sin descifrar`() {
        val data = sampleData(createdAt = 1_765_000_000_000)
        val (file, _) = encodedFile(data)

        val header = BackupFileCodec.readHeader(file)

        assertEquals(FormatVersion.BACKUP_FILE, header.formatVersion)
        assertEquals(data.createdAt, header.createdAt)
        assertEquals(data.vaultId, header.vaultId)
    }

    @Test
    fun `contraseña incorrecta rechazada`() {
        val (file, _) = encodedFile()

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.decryptWithPassword(file, "contraseña-errónea".toCharArray())
        }
    }

    @Test
    fun `clave de bóveda incorrecta rechazada`() {
        val (file, _) = encodedFile()
        val otherKey = ByteArray(32) { (it + 100).toByte() }

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.decryptWithVaultKey(file, otherKey)
        }
    }

    @Test
    fun `archivo manipulado en el payload rechazado`() {
        val (file, vaultKey) = encodedFile()
        val tampered = file.copyOf()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 0x01).toByte()

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.decryptWithVaultKey(tampered, vaultKey)
        }
    }

    @Test
    fun `cabecera manipulada rechazada al descifrar`() {
        val (file, vaultKey) = encodedFile()
        val tampered = file.copyOf()
        // Alterar un byte de la cabecera JSON (tras los 12 bytes de prefijo).
        tampered[20] = (tampered[20].toInt() xor 0x01).toByte()

        assertThrows(Exception::class.java) {
            BackupFileCodec.decryptWithVaultKey(tampered, vaultKey)
        }
    }

    @Test
    fun `archivo truncado rechazado`() {
        val (file, vaultKey) = encodedFile()
        val truncated = file.copyOfRange(0, file.size - 10)

        assertThrows(Exception::class.java) {
            BackupFileCodec.decryptWithVaultKey(truncated, vaultKey)
        }
    }

    @Test
    fun `magic incorrecto rechazado`() {
        val (file, vaultKey) = encodedFile()
        val tampered = file.copyOf()
        tampered[0] = 0x00

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.readHeader(tampered)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.decryptWithVaultKey(tampered, vaultKey)
        }
    }

    @Test
    fun `versión desconocida rechazada`() {
        val (file, _) = encodedFile()
        val tampered = file.copyOf()
        // version está en bytes 4..7; poner un valor futuro.
        tampered[7] = 0x7F

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.readHeader(tampered)
        }
    }

    @Test
    fun `cada archivo usa nonce y clave propios`() {
        val data = sampleData()
        val vaultKey = sampleVaultKey()
        val wrapped = wrapVaultKeyWithPassword(
            vaultKey,
            "prueba".toCharArray(),
            data.vaultId
        )

        val file1 = BackupFileCodec.encode(data, vaultKey, wrapped.wrappedWithPassword)
        val file2 = BackupFileCodec.encode(data, vaultKey, wrapped.wrappedWithPassword)

        assertNotEquals(file1.toList(), file2.toList())
    }

    @Test
    fun `respaldo vacío permitido y round trip`() {
        val data = BackupData(
            formatVersion = FormatVersion.BACKUP_FILE,
            createdAt = 123L,
            vaultId = "default-vault"
        )
        val (file, vaultKey) = encodedFile(data)

        val decoded = BackupFileCodec.decryptWithVaultKey(file, vaultKey)

        assertEquals(data, decoded)
    }

    // -------------------------------------------------------------------
    // Exportación cifrada con contraseña independiente (APBK v2)
    // -------------------------------------------------------------------

    private fun exportPassword(): CharArray = "contraseña-de-exportación-ficticia".toCharArray()

    @Test
    fun `exportación v2 round trip con contraseña independiente`() {
        val data = sampleData()

        val file = BackupFileCodec.encodeExport(data, exportPassword().copyOf())

        assertEquals(FormatVersion.EXPORT_FILE, BackupFileCodec.readHeader(file).formatVersion)
        val decoded = BackupFileCodec.decryptWithExportPassword(file, exportPassword().copyOf())
        assertEquals(data, decoded)
    }

    @Test
    fun `exportación v2 rechaza contraseña incorrecta`() {
        val file = BackupFileCodec.encodeExport(sampleData(), exportPassword().copyOf())

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.decryptWithExportPassword(file, "otra-contraseña".toCharArray())
        }
    }

    @Test
    fun `exportación v2 rechaza payload manipulado`() {
        val file = BackupFileCodec.encodeExport(sampleData(), exportPassword().copyOf())
        val tampered = file.copyOf()
        val last = tampered.size - 1
        tampered[last] = (tampered[last].toInt() xor 0x01).toByte()

        assertThrows(IllegalArgumentException::class.java) {
            BackupFileCodec.decryptWithExportPassword(tampered, exportPassword().copyOf())
        }
    }

    @Test
    fun `exportación v2 rechaza truncado`() {
        val file = BackupFileCodec.encodeExport(sampleData(), exportPassword().copyOf())
        val truncated = file.copyOfRange(0, file.size - 8)

        assertThrows(Exception::class.java) {
            BackupFileCodec.decryptWithExportPassword(truncated, exportPassword().copyOf())
        }
    }

    @Test
    fun `exportación v2 es independiente de la bóveda y de cada llamada`() {
        val data = sampleData()
        val file1 = BackupFileCodec.encodeExport(data, exportPassword().copyOf())
        val file2 = BackupFileCodec.encodeExport(data, exportPassword().copyOf())

        // Claves aleatorias propias: dos exportaciones del mismo contenido
        // no comparten bytes.
        assertNotEquals(file1.toList(), file2.toList())
        // La cabecera sigue siendo legible sin descifrar.
        assertEquals(data.createdAt, BackupFileCodec.readHeader(file1).createdAt)
    }
}
