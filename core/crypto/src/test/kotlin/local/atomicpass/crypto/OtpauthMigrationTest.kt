package local.atomicpass.crypto

import com.google.protobuf.CodedOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64

/**
 * Pruebas del decodificador de migración de Google Authenticator.
 *
 * Los payloads de prueba se escriben con CodedOutputStream (runtime
 * Protobuf real) usando el esquema público, de modo que el test verifica
 * la compatibilidad con lo que genera la app de Google.
 *
 * Todas las semillas y nombres son ficticios.
 */
class OtpauthMigrationTest {

    private fun otpParameters(
        secret: ByteArray,
        name: String,
        issuer: String,
        type: Int,
        counter: Int = 0,
        digits: Int = 1,
        algorithm: Int = 1
    ): ByteArray {
        val bos = ByteArrayOutputStream()
        val cos = CodedOutputStream.newInstance(bos)
        cos.writeByteArray(1, secret)
        cos.writeString(2, name)
        cos.writeString(3, issuer)
        cos.writeInt32(4, type)
        cos.writeInt32(5, counter)
        cos.writeInt32(6, digits)
        cos.writeInt32(7, algorithm)
        cos.flush()
        return bos.toByteArray()
    }

    private fun payload(
        entries: List<ByteArray>,
        version: Int = 1,
        batchSize: Int = 1,
        batchIndex: Int = 0
    ): ByteArray {
        val bos = ByteArrayOutputStream()
        val cos = CodedOutputStream.newInstance(bos)
        for (entry in entries) {
            cos.writeTag(1, 2) // field 1, wire type length-delimited
            cos.writeRawVarint32(entry.size)
            cos.writeRawBytes(entry)
        }
        cos.writeInt32(2, version)
        cos.writeInt32(3, batchSize)
        cos.writeInt32(4, batchIndex)
        cos.flush()
        return bos.toByteArray()
    }

    private fun toUri(payloadBytes: ByteArray): String {
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes)
        return "otpauth-migration://offline?data=$b64"
    }

    @Test
    fun `uri con una entrada TOTP se decodifica completa`() {
        val secret = ByteArray(20) { (it * 7 + 3).toByte() }
        val uri = toUri(
            payload(listOf(otpParameters(secret, "usuario@correo.ejemplo", "Servicio de prueba", 2)))
        )

        val result = OtpauthMigration.parseUri(uri)

        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertNull(entry.error)
        assertEquals("Servicio de prueba", entry.title)
        assertEquals("usuario@correo.ejemplo", entry.username)
        val totp = entry.totp
        assertNotNull(totp)
        assertEquals("SHA1", totp!!.algorithm)
        assertEquals(6, totp.digits)
        assertEquals(30, totp.periodSeconds)
        assertTrue(Base32.decode(totp.secretBase32).contentEquals(secret))
    }

    @Test
    fun `varias entradas con algoritmos y dígitos distintos`() {
        val secretA = ByteArray(20) { it.toByte() }
        val secretB = ByteArray(32) { (it + 1).toByte() }
        val secretC = ByteArray(20) { (it + 2).toByte() }
        val uri = toUri(
            payload(
                listOf(
                    otpParameters(secretA, "a@ejemplo", "Emisor A", 2),
                    otpParameters(secretB, "b@ejemplo", "Emisor B", 2, digits = 2, algorithm = 3),
                    otpParameters(secretC, "c@ejemplo", "Emisor C", 2, digits = 1, algorithm = 2)
                )
            )
        )

        val result = OtpauthMigration.parseUri(uri)

        assertEquals(3, result.entries.size)
        assertEquals("SHA1", result.entries[0].totp!!.algorithm)
        assertEquals("SHA512", result.entries[1].totp!!.algorithm)
        assertEquals(8, result.entries[1].totp!!.digits)
        assertEquals("SHA256", result.entries[2].totp!!.algorithm)
    }

    @Test
    fun `entrada HOTP se informa como error y no se importa`() {
        val secret = ByteArray(20) { it.toByte() }
        val uri = toUri(
            payload(
                listOf(
                    otpParameters(secret, "hotp@ejemplo", "Emisor HOTP", 1, counter = 5)
                )
            )
        )

        val result = OtpauthMigration.parseUri(uri)

        assertEquals(1, result.entries.size)
        val entry = result.entries[0]
        assertNull(entry.totp)
        assertNotNull(entry.error)
        assertTrue(entry.error!!.contains("HOTP"))
    }

    @Test
    fun `semilla demasiado corta se informa como error`() {
        val shortSecret = ByteArray(6) { it.toByte() }
        val uri = toUri(payload(listOf(otpParameters(shortSecret, "x@ejemplo", "Emisor", 2))))

        val result = OtpauthMigration.parseUri(uri)

        assertNull(result.entries[0].totp)
        assertNotNull(result.entries[0].error)
    }

    @Test
    fun `issuer vacío se extrae de la etiqueta Emisor cuenta`() {
        val secret = ByteArray(20) { it.toByte() }
        val uri = toUri(
            payload(listOf(otpParameters(secret, "Emisor Prueba:cuenta@ejemplo", "", 2)))
        )

        val result = OtpauthMigration.parseUri(uri)

        val entry = result.entries[0]
        assertNull(entry.error)
        assertEquals("Emisor Prueba", entry.title)
        assertEquals("cuenta@ejemplo", entry.username)
    }

    @Test
    fun `lotes exportan tamaño e índice`() {
        val secret = ByteArray(20) { it.toByte() }
        val bytes = payload(
            listOf(otpParameters(secret, "a@ejemplo", "E", 2)),
            batchSize = 3,
            batchIndex = 1
        )

        val result = OtpauthMigration.parsePayload(bytes)

        assertEquals(3, result.batchSize)
        assertEquals(1, result.batchIndex)
    }

    @Test
    fun `versión desconocida se rechaza`() {
        val bytes = payload(emptyList(), version = 7)

        assertThrows(IllegalArgumentException::class.java) {
            OtpauthMigration.parsePayload(bytes)
        }
    }

    @Test
    fun `payload malformado se rechaza`() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthMigration.parsePayload(byteArrayOf(0x0A, 0x7F)) // longitud sin datos
        }
    }

    @Test
    fun `uri sin parámetro data se rechaza`() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthMigration.parseUri("otpauth-migration://offline?otro=1")
        }
    }

    @Test
    fun `uri de otro esquema se rechaza`() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthMigration.parseUri("otpauth://totp/Ejemplo?secret=JBSWY3DPEHPK3PXP")
        }
    }

    @Test
    fun `datos base64url con relleno y sin relleno se aceptan`() {
        val secret = ByteArray(20) { it.toByte() }
        val bytes = payload(listOf(otpParameters(secret, "a@ejemplo", "E", 2)))
        val padded = "otpauth-migration://offline?data=" +
            Base64.getUrlEncoder().encodeToString(bytes)
        val unpadded = "otpauth-migration://offline?data=" +
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        val fromPadded = OtpauthMigration.parseUri(padded)
        val fromUnpadded = OtpauthMigration.parseUri(unpadded)

        assertEquals(fromPadded.entries, fromUnpadded.entries)
        assertNull(fromUnpadded.entries[0].error)
    }
}
