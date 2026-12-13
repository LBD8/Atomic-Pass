package local.atomicpass.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class AesGcmTest {

    @Test
    fun encryptAndDecryptRoundTrip() {
        val key = ByteArray(32) { 0x42.toByte() }
        val plaintext = "Hola mundo Atomic Pass".toByteArray(Charsets.UTF_8)
        val aad = "vault:123:export:v1".toByteArray(Charsets.UTF_8)

        val ciphertext = AesGcm.encrypt(key, plaintext, aad)
        val decrypted = AesGcm.decrypt(key, ciphertext, aad)

        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun differentNonceProducesDifferentCiphertext() {
        val key = ByteArray(32) { 0x07.toByte() }
        val plaintext = "mismo texto".toByteArray(Charsets.UTF_8)
        val aad = byteArrayOf(1.toByte(), 2.toByte(), 3.toByte())

        val first = AesGcm.encrypt(key, plaintext, aad)
        val second = AesGcm.encrypt(key, plaintext, aad)

        assertFalse(first.contentEquals(second))
    }

    @Test
    fun wrongKeyFails() {
        val key1 = ByteArray(32) { 0x11.toByte() }
        val key2 = ByteArray(32) { 0x22.toByte() }
        val plaintext = "secreto".toByteArray(Charsets.UTF_8)
        val aad = byteArrayOf(9.toByte())

        val ciphertext = AesGcm.encrypt(key1, plaintext, aad)

        try {
            AesGcm.decrypt(key2, ciphertext, aad)
            fail("Descifrar con clave incorrecta debería fallar")
        } catch (e: javax.crypto.AEADBadTagException) {
            // esperado
        }
    }

    @Test
    fun tamperedCiphertextFails() {
        val key = ByteArray(32) { 0x33.toByte() }
        val plaintext = "datos sensibles".toByteArray(Charsets.UTF_8)
        val aad = byteArrayOf()

        val ciphertext = AesGcm.encrypt(key, plaintext, aad)
        val tampered = ciphertext.copyOf()
        val lastIndex = tampered.size - 1
        tampered[lastIndex] = (tampered[lastIndex].toInt() xor 0xFF).toByte()

        try {
            AesGcm.decrypt(key, tampered, aad)
            fail("Texto cifrado manipulado debería fallar")
        } catch (e: javax.crypto.AEADBadTagException) {
            // esperado
        }
    }

    @Test
    fun wrongAadFails() {
        val key = ByteArray(32) { 0x44.toByte() }
        val plaintext = "texto".toByteArray(Charsets.UTF_8)
        val aad1 = "contexto-1".toByteArray(Charsets.UTF_8)
        val aad2 = "contexto-2".toByteArray(Charsets.UTF_8)

        val ciphertext = AesGcm.encrypt(key, plaintext, aad1)

        try {
            AesGcm.decrypt(key, ciphertext, aad2)
            fail("AAD incorrecto debería fallar")
        } catch (e: javax.crypto.AEADBadTagException) {
            // esperado
        }
    }

    @Test
    fun emptyPlaintextWorks() {
        val key = ByteArray(32) { 0x55.toByte() }
        val plaintext = ByteArray(0)
        val aad = byteArrayOf()

        val ciphertext = AesGcm.encrypt(key, plaintext, aad)
        val decrypted = AesGcm.decrypt(key, ciphertext, aad)

        assertArrayEquals(plaintext, decrypted)
    }
}
