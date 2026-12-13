package local.atomicpass.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test

class KdfTest {

    @Test
    fun sameInputsProduceSameKey() {
        val password = "contraseña-maestra-prueba".toCharArray()
        val salt = Kdf.generateSalt()

        val key1 = Kdf.derive(password, salt)
        val key2 = Kdf.derive(password, salt)

        assertArrayEquals(key1, key2)
    }

    @Test
    fun differentSaltProducesDifferentKey() {
        val password = "contraseña-maestra-prueba".toCharArray()
        val salt1 = ByteArray(16) { 0x01.toByte() }
        val salt2 = ByteArray(16) { 0x02.toByte() }

        val key1 = Kdf.derive(password, salt1)
        val key2 = Kdf.derive(password, salt2)

        assertFalse(key1.contentEquals(key2))
    }

    @Test
    fun differentPasswordProducesDifferentKey() {
        val password1 = "contrasena-uno".toCharArray()
        val password2 = "contrasena-dos".toCharArray()
        val salt = ByteArray(16) { 0xCD.toByte() }

        val key1 = Kdf.derive(password1, salt)
        val key2 = Kdf.derive(password2, salt)

        assertFalse(key1.contentEquals(key2))
    }

    @Test
    fun outputLengthMatchesKeyLength() {
        val password = "pw".toCharArray()
        val salt = ByteArray(16) { 0xEF.toByte() }
        val params = KdfParams(iterations = 1000, keyLength = 16)

        val key = Kdf.derive(password, salt, params)

        assertEquals(16, key.size)
    }

    @Test
    fun generateSaltProducesExpectedLength() {
        val salt = Kdf.generateSalt(32)
        assertEquals(32, salt.size)
    }

    @Test
    fun eraseClearsPassword() {
        val password = "secreto".toCharArray()
        Kdf.erase(password)
        for (c in password) {
            assertEquals(' ', c)
        }
    }
}
