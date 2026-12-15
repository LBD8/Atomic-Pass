package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TotpTest {

    private val rfcSecret = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    /**
     * Vectores oficiales de HOTP (RFC 4226, apéndice D).
     */
    @Test
    fun hotpMatchesRfc4226Vectors() {
        val expected = listOf(
            755224L, 287082L, 359152L, 969429L, 338314L,
            254676L, 287922L, 162583L, 399871L, 520489L
        )
        expected.forEachIndexed { counter, code ->
            val result = Totp.hotp(
                secret = rfcSecret,
                counter = counter.toLong(),
                algorithm = OtpAlgorithm.SHA1,
                digits = 6
            )
            assertEquals("%06d".format(code), result)
        }
    }

    /**
     * Vectores oficiales de TOTP SHA-1 (RFC 6238, apéndice B), 8 dígitos.
     */
    @Test
    fun totpSha1MatchesRfc6238Vectors() {
        val times = listOf(
            59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L
        )
        val expected = listOf(
            "94287082", "07081804", "14050471", "89005924", "69279037", "65353130"
        )
        times.forEachIndexed { index, timeSeconds ->
            val result = Totp.totp(
                secret = rfcSecret,
                timeMillis = timeSeconds * 1000L,
                periodSeconds = 30,
                algorithm = OtpAlgorithm.SHA1,
                digits = 8
            )
            assertEquals(expected[index], result)
        }
    }

    /**
     * Vectores oficiales de TOTP SHA-256 (RFC 6238, apéndice B), 8 dígitos.
     */
    @Test
    fun totpSha256MatchesRfc6238Vectors() {
        val secret = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)
        val times = listOf(
            59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L
        )
        val expected = listOf(
            "46119246", "68084774", "67062674", "91819424", "90698825", "77737706"
        )
        times.forEachIndexed { index, timeSeconds ->
            val result = Totp.totp(
                secret = secret,
                timeMillis = timeSeconds * 1000L,
                periodSeconds = 30,
                algorithm = OtpAlgorithm.SHA256,
                digits = 8
            )
            assertEquals(expected[index], result)
        }
    }

    /**
     * Vectores oficiales de TOTP SHA-512 (RFC 6238, apéndice B), 8 dígitos.
     */
    @Test
    fun totpSha512MatchesRfc6238Vectors() {
        val secret = "1234567890123456789012345678901234567890123456789012345678901234"
            .toByteArray(Charsets.US_ASCII)
        val times = listOf(
            59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L
        )
        val expected = listOf(
            "90693936", "25091201", "99943326", "93441116", "38618901", "47863826"
        )
        times.forEachIndexed { index, timeSeconds ->
            val result = Totp.totp(
                secret = secret,
                timeMillis = timeSeconds * 1000L,
                periodSeconds = 30,
                algorithm = OtpAlgorithm.SHA512,
                digits = 8
            )
            assertEquals(expected[index], result)
        }
    }

    /**
     * Negativa: no se genera código con semilla inválida.
     */
    @Test
    fun rejectsShortSecret() {
        assertThrows(IllegalArgumentException::class.java) {
            Totp.hotp("12345678".toByteArray(), 0L, OtpAlgorithm.SHA1, 6)
        }
    }

    /**
     * Negativa: solo se permiten 6 u 8 dígitos.
     */
    @Test
    fun rejectsInvalidDigitCount() {
        assertThrows(IllegalArgumentException::class.java) {
            Totp.hotp(rfcSecret, 0L, OtpAlgorithm.SHA1, 7)
        }
    }

    /**
     * Negativa: periodo fuera de rango rechazado.
     */
    @Test
    fun rejectsInvalidPeriod() {
        assertThrows(IllegalArgumentException::class.java) {
            Totp.totp(rfcSecret, 1000L, 5, OtpAlgorithm.SHA1, 6)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Totp.totp(rfcSecret, 1000L, 999, OtpAlgorithm.SHA1, 6)
        }
    }

    /**
     * La semilla validada por Base32 se acepta con separadores visuales.
     */
    @Test
    fun validateSecretAcceptsVisualSeparators() {
        val seed = Base32.encode(ByteArray(20) { it.toByte() })
        val withSeparators = seed.chunked(4).joinToString(" ")
        assertEquals(20, Totp.validateSecret(withSeparators).size)
    }

    /**
     * Negativa: semilla Base32 con caracteres inválidos se rechaza.
     */
    @Test
    fun validateSecretRejectsInvalidCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            Totp.validateSecret("1234567890ABCDEF01!@#$")
        }
    }
}
