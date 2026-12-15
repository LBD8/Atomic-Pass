package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class VaultPayloadTest {

    @Test
    fun roundTripWithoutTotp() {
        val payload = VaultPayload(password = "secreto-de-prueba")
        val decoded = VaultPayloadCodec.decode(VaultPayloadCodec.encode(payload))
        assertEquals(payload, decoded)
        assertNull(decoded.totp)
    }

    @Test
    fun roundTripWithTotp() {
        val payload = VaultPayload(
            password = "secreto-de-prueba",
            totp = TotpPayload(
                secretBase32 = "MZXW6YTBOI======",
                algorithm = "SHA256",
                digits = 8,
                periodSeconds = 60
            )
        )
        val decoded = VaultPayloadCodec.decode(VaultPayloadCodec.encode(payload))
        assertEquals(payload, decoded)
        assertEquals("SHA256", decoded.totp?.algorithm)
        assertEquals(8, decoded.totp?.digits)
    }

    @Test
    fun decodesLegacyPlainPassword() {
        val legacy = "contraseña-antigua".toByteArray(Charsets.UTF_8)
        val payload = VaultPayloadCodec.decodeLegacy(legacy)
        assertEquals("contraseña-antigua", payload.password)
        assertNull(payload.totp)
    }

    @Test
    fun rejectsInvalidJson() {
        assertThrows(Exception::class.java) {
            VaultPayloadCodec.decode("no-es-json".toByteArray(Charsets.UTF_8))
        }
    }

    @Test
    fun rejectsUnknownVersion() {
        val json = "{\"version\":99,\"password\":\"x\"}"
        assertThrows(IllegalArgumentException::class.java) {
            VaultPayloadCodec.decode(json.toByteArray(Charsets.UTF_8))
        }
    }

    @Test
    fun ignoresUnknownFields() {
        // Compatibilidad hacia adelante: campos futuros se ignoran.
        val json = "{\"version\":1,\"password\":\"abc\",\"campo_futuro\":42}"
        val decoded = VaultPayloadCodec.decode(json.toByteArray(Charsets.UTF_8))
        assertEquals("abc", decoded.password)
    }
}
