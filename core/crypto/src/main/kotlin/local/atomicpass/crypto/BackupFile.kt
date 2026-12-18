package local.atomicpass.crypto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.SecureRandom

/**
 * Datos de una carpeta dentro de un respaldo.
 */
@Serializable
data class BackupFolder(
    val id: String,
    val name: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = 0
)

/**
 * Elemento de la bóveda dentro de un respaldo.
 *
 * El payload se reutiliza del formato versionado de campo ([VaultPayload]),
 * de modo que contraseñas y semillas TOTP viajan con la misma estructura que
 * la base de datos. Viajan en claro dentro del JSON, que a su vez va cifrado
 * con AES-256-GCM bajo la clave aleatoria del archivo.
 */
@Serializable
data class BackupItem(
    val id: String,
    val title: String = "",
    val domain: String? = null,
    val username: String? = null,
    val folderId: String? = null,
    val isFavorite: Boolean = false,
    val isTrashed: Boolean = false,
    /** Fase 8: autorización de subdominios para el autocompletado. */
    val allowSubdomains: Boolean = false,
    val createdAt: Long = 0,
    val modifiedAt: Long = 0,
    val payload: VaultPayload = VaultPayload()
)

/**
 * Contenido completo de un respaldo: carpetas y elementos de la bóveda.
 */
@Serializable
data class BackupData(
    val formatVersion: Int = FormatVersion.BACKUP_FILE,
    val createdAt: Long = 0,
    val vaultId: String = "",
    val folders: List<BackupFolder> = emptyList(),
    val items: List<BackupItem> = emptyList()
)

/**
 * Metadatos legibles sin descifrar (para vista previa del archivo).
 */
data class BackupFileHeader(
    val formatVersion: Int,
    val createdAt: Long,
    val vaultId: String
)

/**
 * Formato de archivo de respaldo versionado de Atomic Pass.
 *
 * Layout binario (v1):
 *
 * ```
 * magic       4 bytes  "APBK"
 * version     4 bytes  u32 big-endian (1)
 * headerLen   4 bytes  u32 big-endian
 * headerJson  UTF-8: {"createdAt": ..., "vaultId": "..."}
 * len1        4 bytes  u32 big-endian
 * blob1       clave de bóveda envuelta con la contraseña maestra
 *             (formato VaultKeyWrapper: salt + AES-GCM)
 * len2        4 bytes  u32 big-endian
 * blob2       DEK envuelta con la clave de bóveda (nonce + AES-GCM)
 * len3        4 bytes  u32 big-endian
 * blob3       payload JSON cifrado con la DEK (nonce + AES-GCM)
 * ```
 *
 * Cada archivo usa una clave aleatoria propia (DEK de 256 bits), de modo que
 * dos respaldos del mismo contenido no comparten material. La DEK se puede
 * desenvolver de dos formas:
 *
 * 1. Con la clave de bóveda en memoria (restauración rápida en un teléfono
 *    donde la bóveda está desbloqueada).
 * 2. Con la contraseña maestra, desenvolviendo primero la clave de bóveda
 *    incrustada en el archivo (restauración en un teléfono nuevo).
 *
 * Todos los AAD incluyen la cabecera, de modo que no se pueden intercambiar
 * bloques entre archivos distintos sin que falle la autenticación GCM.
 */
object BackupFileCodec {

    private val random = SecureRandom()

    /** Marca de inicio del archivo: "APBK" (Atomic Pass BacKup). */
    private val MAGIC = byteArrayOf(0x41, 0x50, 0x42, 0x4B)

    private const val U32_BYTES = 4
    private const val HEADER_PREFIX_BYTES = U32_BYTES * 3
    private val MIN_FILE_BYTES =
        MAGIC.size + U32_BYTES * 2 + 2 + U32_BYTES * 3

    private const val DEK_SIZE_BYTES = 32

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Codifica un respaldo completo.
     *
     * @param data contenido de la bóveda (ya serializable).
     * @param vaultKey clave de bóveda actual, para envolver la DEK.
     * @param wrappedVaultKeyWithPassword clave de bóveda envuelta con la
     *   contraseña maestra (blob almacenado por la app). Se incrusta tal cual
     *   para permitir la restauración en otro teléfono.
     */
    fun encode(
        data: BackupData,
        vaultKey: ByteArray,
        wrappedVaultKeyWithPassword: ByteArray
    ): ByteArray {
        require(data.formatVersion == FormatVersion.BACKUP_FILE) {
            "Versión de respaldo desconocida: ${data.formatVersion}"
        }
        require(wrappedVaultKeyWithPassword.isNotEmpty()) {
            "Falta la clave de bóveda envuelta con contraseña"
        }

        val header = HeaderJson(createdAt = data.createdAt, vaultId = data.vaultId)
        val headerBytes = json.encodeToString(HeaderJson.serializer(), header)
            .toByteArray(Charsets.UTF_8)

        // Clave aleatoria propia de este archivo.
        val dek = ByteArray(DEK_SIZE_BYTES).also(random::nextBytes)
        try {
            val dekAad = dekAad(headerBytes)
            val dekWrapped = AesGcm.encrypt(vaultKey, dek, dekAad)

            val payloadJson = json.encodeToString(BackupData.serializer(), data)
                .toByteArray(Charsets.UTF_8)
            val payloadAad = payloadAad(headerBytes)
            val payloadEncrypted = AesGcm.encrypt(dek, payloadJson, payloadAad)

            return buildFile(headerBytes, wrappedVaultKeyWithPassword, dekWrapped, payloadEncrypted)
        } finally {
            dek.fill(0)
        }
    }

    /**
     * Lee la cabecera sin descifrar nada. Útil para mostrar fecha e id de
     * bóveda antes de pedir la contraseña.
     *
     * Acepta v1 (respaldo de bóveda) y v2 (exportación cifrada con
     * contraseña independiente).
     *
     * Lanza excepción si el archivo no es un respaldo válido o su versión es
     * desconocida.
     */
    fun readHeader(bytes: ByteArray): BackupFileHeader {
        val (version, headerBytes) = parsePreamble(bytes)
        val header = json.decodeFromString(HeaderJson.serializer(), headerBytes.toString(Charsets.UTF_8))
        return BackupFileHeader(
            formatVersion = version,
            createdAt = header.createdAt,
            vaultId = header.vaultId
        )
    }

    /**
     * Descifra el respaldo con la clave de bóveda actual (ruta rápida).
     *
     * Solo funciona si el respaldo proviene de la misma bóveda. Lanza
     * excepción si la clave no corresponde o el archivo está manipulado.
     */
    fun decryptWithVaultKey(bytes: ByteArray, vaultKey: ByteArray): BackupData {
        val parsed = parseFile(bytes)
        val dek = try {
            AesGcm.decrypt(vaultKey, parsed.blobs.dekWrapped, dekAad(parsed.headerBytes))
        } catch (e: Exception) {
            throw IllegalArgumentException(
                "La clave de bóveda no corresponde a este respaldo", e
            )
        }
        return decryptPayload(dek, parsed.headerBytes, parsed.blobs)
    }

    /**
     * Descifra el respaldo con la contraseña maestra (restauración en otro
     * teléfono). Desenvuelve primero la clave de bóveda incrustada y con ella
     * la DEK del archivo.
     *
     * La contraseña se borra de memoria al terminar.
     */
    fun decryptWithPassword(bytes: ByteArray, password: CharArray): BackupData {
        val parsed = parseFile(bytes)
        val vaultKey = try {
            unwrapVaultKeyWithPassword(
                WrappedVaultKey(
                    version = FormatVersion.VAULT_KEY_WRAPPER,
                    wrappedWithPassword = parsed.blobs.vaultKeyWrappedWithPassword,
                    wrappedWithKeystore = null
                ),
                password,
                parsed.header.vaultId
            )
        } catch (e: Exception) {
            throw IllegalArgumentException("Contraseña maestra incorrecta", e)
        }
        try {
            val dek = try {
                AesGcm.decrypt(vaultKey, parsed.blobs.dekWrapped, dekAad(parsed.headerBytes))
            } catch (e: Exception) {
                throw IllegalArgumentException("Respaldo manipulado o incompatible", e)
            }
            return decryptPayload(dek, parsed.headerBytes, parsed.blobs)
        } finally {
            vaultKey.fill(0)
        }
    }

    // -----------------------------------------------------------------------
    // Internos
    // -----------------------------------------------------------------------

    @Serializable
    private data class HeaderJson(
        val createdAt: Long = 0,
        val vaultId: String = ""
    )

    private class Blobs(
        val vaultKeyWrappedWithPassword: ByteArray,
        val dekWrapped: ByteArray,
        val payloadEncrypted: ByteArray
    )

    private class ParsedFile(
        val header: BackupFileHeader,
        val headerBytes: ByteArray,
        val blobs: Blobs
    )

    private fun dekAad(headerBytes: ByteArray): ByteArray =
        ("atomic-pass:backup:${FormatVersion.BACKUP_FILE}:dek").toByteArray() + headerBytes

    private fun payloadAad(headerBytes: ByteArray): ByteArray =
        ("atomic-pass:backup:${FormatVersion.BACKUP_FILE}:payload").toByteArray() + headerBytes

    private fun buildFile(
        headerBytes: ByteArray,
        blob1: ByteArray,
        blob2: ByteArray,
        blob3: ByteArray
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream(
            HEADER_PREFIX_BYTES + MAGIC.size + headerBytes.size +
                blob1.size + blob2.size + blob3.size + U32_BYTES * 3
        )
        out.write(MAGIC)
        out.writeU32(FormatVersion.BACKUP_FILE)
        out.writeU32(headerBytes.size)
        out.write(headerBytes)
        out.writeU32(blob1.size)
        out.write(blob1)
        out.writeU32(blob2.size)
        out.write(blob2)
        out.writeU32(blob3.size)
        out.write(blob3)
        return out.toByteArray()
    }

    private fun java.io.ByteArrayOutputStream.writeU32(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun readU32(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    /** Valida magic + versión y devuelve (versión, headerJson). */
    private fun parsePreamble(bytes: ByteArray): Pair<Int, ByteArray> {
        require(bytes.size >= MIN_FILE_BYTES) { "Archivo demasiado corto" }
        require(bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            "No es un archivo de respaldo de Atomic Pass"
        }
        val version = readU32(bytes, MAGIC.size)
        require(version == FormatVersion.BACKUP_FILE || version == FormatVersion.EXPORT_FILE) {
            "Versión de respaldo desconocida: $version"
        }
        val headerLen = readU32(bytes, MAGIC.size + U32_BYTES)
        require(headerLen in 2..(bytes.size - HEADER_PREFIX_BYTES - U32_BYTES)) {
            "Cabecera inválida"
        }
        val headerStart = HEADER_PREFIX_BYTES
        val headerBytes = bytes.copyOfRange(headerStart, headerStart + headerLen)
        return Pair(version, headerBytes)
    }

    /** Separa los tres blobs de longitud prefijada tras la cabecera. */
    private fun parseBlobs(bytes: ByteArray): Blobs {
        val headerLen = readU32(bytes, MAGIC.size + U32_BYTES)
        var offset = HEADER_PREFIX_BYTES + headerLen

        fun readBlob(): ByteArray {
            require(offset + U32_BYTES <= bytes.size) { "Archivo truncado" }
            val len = readU32(bytes, offset)
            offset += U32_BYTES
            require(len > 0 && offset + len <= bytes.size) { "Archivo truncado o corrupto" }
            val blob = bytes.copyOfRange(offset, offset + len)
            offset += len
            return blob
        }

        val blob1 = readBlob()
        val blob2 = readBlob()
        val blob3 = readBlob()
        require(offset == bytes.size) { "Datos adicionales al final del archivo" }
        return Blobs(blob1, blob2, blob3)
    }

    private fun parseFile(bytes: ByteArray): ParsedFile {
        val header = readHeader(bytes)
        val (_, headerBytes) = parsePreamble(bytes)
        val blobs = parseBlobs(bytes)
        return ParsedFile(header, headerBytes, blobs)
    }

    private fun decryptPayload(
        dek: ByteArray,
        headerBytes: ByteArray,
        blobs: Blobs
    ): BackupData {
        try {
            val plaintext = try {
                AesGcm.decrypt(dek, blobs.payloadEncrypted, payloadAad(headerBytes))
            } catch (e: Exception) {
                throw IllegalArgumentException("Respaldo manipulado o corrupto", e)
            }
            val data = json.decodeFromString(
                BackupData.serializer(),
                plaintext.toString(Charsets.UTF_8)
            )
            require(data.formatVersion == FormatVersion.BACKUP_FILE) {
                "Versión de contenido desconocida: ${data.formatVersion}"
            }
            return data
        } finally {
            dek.fill(0)
        }
    }

    // -----------------------------------------------------------------------
    // Exportación manual cifrada (APBK v2, fase 7)
    // -----------------------------------------------------------------------
    //
    // Layout binario (v2):
    //
    // ```
    // magic       4 bytes  "APBK"
    // version     4 bytes  u32 big-endian (2)
    // headerLen   4 bytes  u32 big-endian
    // headerJson  UTF-8: {"createdAt": ..., "vaultId": "..."}
    // len1        4 bytes  u32 big-endian
    // blob1       DEK envuelta con la contraseña de exportación
    //             (salt + AES-GCM; KDF PBKDF2 con parámetros por defecto)
    // len2        4 bytes  u32 big-endian
    // blob2       payload JSON cifrado con la DEK (nonce + AES-GCM)
    // ```
    //
    // Diferencias con v1:
    // - No hay clave de bóveda ni blob de Keystore: el archivo solo se abre
    //   con la contraseña de exportación elegida por el usuario, que puede
    //   ser distinta de la maestra (decisión aprobada).
    // - Es autosuficiente: la sal viaja dentro del blob, así que la
    //   restauración funciona en cualquier dispositivo sin depender de la
    //   bóveda local.

    /**
     * Codifica una exportación cifrada con [password] independiente.
     *
     * La contraseña se borra de memoria al terminar (misma convención que
     * la envoltura con contraseña maestra).
     */
    fun encodeExport(data: BackupData, password: CharArray): ByteArray {
        require(data.formatVersion == FormatVersion.BACKUP_FILE) {
            "Versión de respaldo desconocida: ${data.formatVersion}"
        }

        val header = HeaderJson(createdAt = data.createdAt, vaultId = data.vaultId)
        val headerBytes = json.encodeToString(HeaderJson.serializer(), header)
            .toByteArray(Charsets.UTF_8)

        val dek = ByteArray(DEK_SIZE_BYTES).also(random::nextBytes)
        try {
            val payloadJson = json.encodeToString(BackupData.serializer(), data)
                .toByteArray(Charsets.UTF_8)
            val payloadEncrypted = AesGcm.encrypt(
                dek, payloadJson, exportPayloadAad(headerBytes)
            )

            // DEK envuelta con la contraseña de exportación. Se usa la misma
            // construcción KDF+HKDF que la envoltura de la clave de bóveda,
            // con dominio propio para que los blobs no sean intercambiables.
            val salt = Kdf.generateSalt(Kdf.defaultParams.saltLength)
            val derivedKey = Kdf.derive(password, salt, Kdf.defaultParams)
            try {
                val wrapKey = Hkdf.derive(derivedKey, salt, EXPORT_KDF_INFO, 32)
                try {
                    val dekWrapped = AesGcm.encrypt(
                        wrapKey, dek, exportDekAad(headerBytes)
                    )
                    return buildExportFile(
                        headerBytes, salt + dekWrapped, payloadEncrypted
                    )
                } finally {
                    wrapKey.fill(0)
                }
            } finally {
                derivedKey.fill(0)
            }
        } finally {
            dek.fill(0)
            Kdf.erase(password)
        }
    }

    /**
     * Descifra una exportación APBK v2 con su contraseña independiente.
     *
     * La contraseña se borra de memoria al terminar; quien necesite
     * reutilizarla debe pasar una copia (la UI clona antes de cada intento).
     */
    fun decryptWithExportPassword(bytes: ByteArray, password: CharArray): BackupData {
        val parsed = parsePreamble(bytes)
        require(parsed.first == FormatVersion.EXPORT_FILE) {
            "No es una exportación cifrada"
        }
        val headerBytes = parsed.second
        val blobs = parseExportBlobs(bytes)
        try {
            val salt = blobs.dekWrapped.copyOfRange(0, Kdf.defaultParams.saltLength)
            val derivedKey = Kdf.derive(password, salt, Kdf.defaultParams)
            try {
                val wrapKey = Hkdf.derive(derivedKey, salt, EXPORT_KDF_INFO, 32)
                try {
                    val wrappedContent = blobs.dekWrapped.copyOfRange(
                        Kdf.defaultParams.saltLength, blobs.dekWrapped.size
                    )
                    val dek = try {
                        AesGcm.decrypt(wrapKey, wrappedContent, exportDekAad(headerBytes))
                    } catch (e: Exception) {
                        throw IllegalArgumentException("Contraseña de exportación incorrecta", e)
                    }
                    return decryptExportPayload(dek, headerBytes, blobs.payloadEncrypted)
                } finally {
                    wrapKey.fill(0)
                }
            } finally {
                derivedKey.fill(0)
            }
        } finally {
            Kdf.erase(password)
        }
    }

    private val EXPORT_KDF_INFO = "atomic-pass/export/v2".toByteArray()

    private fun exportDekAad(headerBytes: ByteArray): ByteArray =
        ("atomic-pass:export:${FormatVersion.EXPORT_FILE}:dek").toByteArray() + headerBytes

    private fun exportPayloadAad(headerBytes: ByteArray): ByteArray =
        ("atomic-pass:export:${FormatVersion.EXPORT_FILE}:payload").toByteArray() + headerBytes

    private class ExportBlobs(val dekWrapped: ByteArray, val payloadEncrypted: ByteArray)

    private fun buildExportFile(
        headerBytes: ByteArray,
        dekWrapped: ByteArray,
        payloadEncrypted: ByteArray
    ): ByteArray {
        val out = java.io.ByteArrayOutputStream(
            HEADER_PREFIX_BYTES + MAGIC.size + headerBytes.size +
                dekWrapped.size + payloadEncrypted.size + U32_BYTES * 2
        )
        out.write(MAGIC)
        out.writeU32(FormatVersion.EXPORT_FILE)
        out.writeU32(headerBytes.size)
        out.write(headerBytes)
        out.writeU32(dekWrapped.size)
        out.write(dekWrapped)
        out.writeU32(payloadEncrypted.size)
        out.write(payloadEncrypted)
        return out.toByteArray()
    }

    /** Separa los dos blobs de longitud prefijada de un archivo v2. */
    private fun parseExportBlobs(bytes: ByteArray): ExportBlobs {
        val headerLen = readU32(bytes, MAGIC.size + U32_BYTES)
        var offset = HEADER_PREFIX_BYTES + headerLen

        fun readBlob(): ByteArray {
            require(offset + U32_BYTES <= bytes.size) { "Archivo truncado" }
            val len = readU32(bytes, offset)
            offset += U32_BYTES
            require(len > 0 && offset + len <= bytes.size) { "Archivo truncado o corrupto" }
            val blob = bytes.copyOfRange(offset, offset + len)
            offset += len
            return blob
        }

        val blob1 = readBlob()
        val blob2 = readBlob()
        require(offset == bytes.size) { "Datos adicionales al final del archivo" }
        return ExportBlobs(blob1, blob2)
    }

    private fun decryptExportPayload(
        dek: ByteArray,
        headerBytes: ByteArray,
        payloadEncrypted: ByteArray
    ): BackupData {
        try {
            val plaintext = try {
                AesGcm.decrypt(dek, payloadEncrypted, exportPayloadAad(headerBytes))
            } catch (e: Exception) {
                throw IllegalArgumentException("Archivo manipulado o corrupto", e)
            }
            val data = json.decodeFromString(
                BackupData.serializer(),
                plaintext.toString(Charsets.UTF_8)
            )
            require(data.formatVersion == FormatVersion.BACKUP_FILE) {
                "Versión de contenido desconocida: ${data.formatVersion}"
            }
            return data
        } finally {
            dek.fill(0)
        }
    }
}
