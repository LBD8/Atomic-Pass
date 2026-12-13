package local.atomicpass.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Ayudante de Android Keystore para la clave biométrica de Atomic Pass.
 *
 * Genera y guarda una clave AES-256-GCM en Android Keystore que requiere
 * autenticación biométrica fuerte (BIOMETRIC_STRONG) en cada uso.
 *
 * Si el dispositivo tiene StrongBox, la clave se protege en el chip de seguridad.
 * Si se cambian las huellas registradas, la clave se invalida y hay que
 * reenvelopar con la contraseña maestra.
 */
object KeystoreHelper {

    private const val KEY_ALIAS = "atomic_pass_biometric_key_v1"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"

    private const val GCM_IV_LENGTH = 12 // 96 bits
    private const val GCM_TAG_LENGTH_BITS = 128

    /**
     * Genera una nueva clave biométrica en Android Keystore si no existe.
     * Lanza excepción si el dispositivo no soporta las opciones requeridas.
     */
    fun ensureKeyExists(context: Context): Boolean {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)

            if (keyStore.containsAlias(KEY_ALIAS)) {
                true
            } else {
                generateBiometricKey(context)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Genera la clave biométrica con los parámetros de seguridad requeridos.
     */
    private fun generateBiometricKey(context: Context) {
        val keyGen = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER
        )

        val specBuilder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).apply {
            setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            setUserAuthenticationRequired(true)

            // Solo biometría fuerte (Clase 3). No acepta PIN/patrón como sustituto.
            setUserAuthenticationParameters(
                0, // duración 0 = autenticación requerida en cada uso
                KeyProperties.AUTH_BIOMETRIC_STRONG
            )

            // Invalidar si cambian las huellas registradas
            setInvalidatedByBiometricEnrollment(true)

            // StrongBox si el dispositivo lo ofrece
            setIsStrongBoxBacked(true)
        }

        keyGen.init(specBuilder.build())
        keyGen.generateKey()
    }

    /**
     * Obtiene la clave secreta del Keystore.
     * Solo se puede usar después de autenticación biométrica exitosa.
     */
    fun getSecretKey(context: Context): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)
            keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Cifra [plaintext] con la clave de Keystore.
     * Requiere que el usuario se haya autenticado biométricamente recientemente.
     */
    fun encryptWithKeystore(context: Context, plaintext: ByteArray): ByteArray? {
        val secretKey = getSecretKey(context) ?: return null

        val iv = ByteArray(GCM_IV_LENGTH)
        java.security.SecureRandom().nextBytes(iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)
        val ciphertext = cipher.doFinal(plaintext)

        return iv + ciphertext
    }

    /**
     * Descifra [ivPlusCiphertext] con la clave de Keystore.
     */
    fun decryptWithKeystore(context: Context, ivPlusCiphertext: ByteArray): ByteArray? {
        val secretKey = getSecretKey(context) ?: return null

        if (ivPlusCiphertext.size <= GCM_IV_LENGTH) return null

        val iv = ivPlusCiphertext.copyOfRange(0, GCM_IV_LENGTH)
        val ciphertext = ivPlusCiphertext.copyOfRange(GCM_IV_LENGTH, ivPlusCiphertext.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)

        return try {
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Elimina la clave biométrica del Keystore.
     * Se usa al cerrar sesión o al cambiar la contraseña maestra.
     */
    fun deleteKey(context: Context) {
        try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)
            keyStore.deleteEntry(KEY_ALIAS)
        } catch (e: Exception) {
            // Ignorar si no existe
        }
    }

    /**
     * Verifica si existe una clave biométrica configurada.
     */
    fun hasKey(context: Context): Boolean {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)
            keyStore.containsAlias(KEY_ALIAS)
        } catch (e: Exception) {
            false
        }
    }
}
