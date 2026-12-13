package local.atomicpass.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class VaultKeyWrapperTest {

    @Test
    fun wrapAndUnwrapRoundTrip() {
        val vaultId = "vault-test-1"
        val vaultKey = ByteArray(32) { 0x7E.toByte() }
        val passwordForWrap = "contraseña-de-prueba-ficticia".toCharArray()
        val passwordForUnwrap = "contraseña-de-prueba-ficticia".toCharArray()

        val wrapped = wrapVaultKeyWithPassword(vaultKey, passwordForWrap, vaultId)
        val unwrapped = unwrapVaultKeyWithPassword(wrapped, passwordForUnwrap, vaultId)

        assertArrayEquals(vaultKey, unwrapped)
    }

    @Test
    fun wrongPasswordFails() {
        val vaultId = "vault-test-2"
        val vaultKey = ByteArray(32) { 0x8F.toByte() }
        val correctPassword = "contrasena-correcta".toCharArray()
        val wrongPassword = "contrasena-incorrecta".toCharArray()

        val wrapped = wrapVaultKeyWithPassword(vaultKey, correctPassword, vaultId)

        try {
            unwrapVaultKeyWithPassword(wrapped, wrongPassword, vaultId)
            fail("Contraseña incorrecta debería fallar")
        } catch (e: javax.crypto.AEADBadTagException) {
            // esperado
        } finally {
            Kdf.erase(correctPassword)
            Kdf.erase(wrongPassword)
        }
    }

    @Test
    fun tamperedWrappedKeyFails() {
        val vaultId = "vault-test-3"
        val vaultKey = ByteArray(32) { 0x9A.toByte() }
        val password = "contrasena-prueba".toCharArray()

        val wrapped = wrapVaultKeyWithPassword(vaultKey, password, vaultId)
        val tamperedPayload = wrapped.wrappedWithPassword.copyOf()
        val lastIndex = tamperedPayload.size - 1
        tamperedPayload[lastIndex] = (tamperedPayload[lastIndex].toInt() xor 0xFF).toByte()
        val tampered = wrapped.copy(wrappedWithPassword = tamperedPayload)

        try {
            unwrapVaultKeyWithPassword(tampered, password, vaultId)
            fail("Contenido manipulado debería fallar")
        } catch (e: javax.crypto.AEADBadTagException) {
            // esperado
        } finally {
            Kdf.erase(password)
        }
    }

    @Test
    fun unknownVersionFails() {
        val vaultId = "vault-test-4"
        val vaultKey = ByteArray(32) { 0xA1.toByte() }
        val password = "contrasena-prueba".toCharArray()

        val wrapped = wrapVaultKeyWithPassword(vaultKey, password, vaultId)
        val unknownVersion = wrapped.copy(version = 999)

        try {
            unwrapVaultKeyWithPassword(unknownVersion, password, vaultId)
            fail("Versión desconocida debería fallar")
        } catch (e: IllegalArgumentException) {
            // esperado: versión desconocida se rechaza antes de GCM
        } finally {
            Kdf.erase(password)
        }
    }
}
