package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OtpauthUriTest {

    private val seed = Base32.encode(ByteArray(20) { (it + 1).toByte() })

    @Test
    fun parsesMinimalUriWithDefaults() {
        val result = OtpauthUri.parse("otpauth://totp/Cuenta?secret=$seed")
        assertEquals("Cuenta", result.label)
        assertEquals(null, result.issuer)
        assertEquals(seed, result.secretBase32)
        assertEquals(OtpAlgorithm.SHA1, result.algorithm)
        assertEquals(6, result.digits)
        assertEquals(30, result.periodSeconds)
    }

    @Test
    fun parsesFullUri() {
        val uri = "otpauth://totp/Ejemplo:usuario@ejemplo.com?secret=$seed" +
            "&issuer=Ejemplo&algorithm=SHA256&digits=8&period=60"
        val result = OtpauthUri.parse(uri)
        assertEquals("usuario@ejemplo.com", result.label)
        assertEquals("Ejemplo", result.issuer)
        assertEquals(OtpAlgorithm.SHA256, result.algorithm)
        assertEquals(8, result.digits)
        assertEquals(60, result.periodSeconds)
    }

    @Test
    fun issuerFromLabelPrefixWhenMissing() {
        val result = OtpauthUri.parse("otpauth://totp/Ejemplo:usuario?secret=$seed")
        assertEquals("Ejemplo", result.issuer)
        assertEquals("usuario", result.label)
    }

    @Test
    fun decodesUrlEncodedLabel() {
        val result = OtpauthUri.parse(
            "otpauth://totp/${"Mi%20Cuenta"}?secret=$seed&issuer=Mi%20Sitio"
        )
        assertEquals("Mi Cuenta", result.label)
        assertEquals("Mi Sitio", result.issuer)
    }

    @Test
    fun rejectsNonOtpauthUri() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("https://malicioso.com/totp?secret=$seed")
        }
    }

    @Test
    fun rejectsHotpType() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("otpauth://hotp/Cuenta?secret=$seed&counter=0")
        }
    }

    @Test
    fun rejectsMissingSecret() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("otpauth://totp/Cuenta")
        }
    }

    @Test
    fun rejectsInvalidSeed() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("otpauth://totp/Cuenta?secret=MZXW6YTB") // demasiado corta
        }
    }

    @Test
    fun rejectsInvalidDigits() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("otpauth://totp/Cuenta?secret=$seed&digits=7")
        }
    }

    @Test
    fun rejectsInvalidPeriod() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("otpauth://totp/Cuenta?secret=$seed&period=5")
        }
    }

    @Test
    fun rejectsInvalidAlgorithm() {
        assertThrows(IllegalArgumentException::class.java) {
            OtpauthUri.parse("otpauth://totp/Cuenta?secret=$seed&algorithm=MD5")
        }
    }
}
