package local.atomicpass.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import java.security.ProviderException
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
 * Las claves con autenticación en cada uso solo pueden usarse dentro de un
 * [androidx.biometric.BiometricPrompt.CryptoObject]: esta clase únicamente
 * prepara [Cipher] inicializados; el `doFinal` se ejecuta en el callback de
 * autenticación exitosa.
 *
 * Si el dispositivo tiene StrongBox, la clave se protege en el chip de
 * seguridad. Si no, se genera sin StrongBox en lugar de fallar.
 * Si se cambian las huellas registradas, la clave se invalida y hay que
 * reenvelopar con la contraseña maestra.
 */
object KeystoreHelper {

    private const val KEY_ALIAS = "atomic_pass_biometric_key_v1"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"

    const val GCM_IV_LENGTH = 12 // 96 bits
    private const val GCM_TAG_LENGTH_BITS = 128

    /**
     * Genera una nueva clave biométrica en Android Keystore si no existe.
     * Devuelve false si el dispositivo no permite generarla.
     */
    fun ensureKeyExists(context: Context): Boolean {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)

            if (keyStore.containsAlias(KEY_ALIAS)) {
                true
            } else {
                generateBiometricKey()
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Genera la clave biométrica con los parámetros de seguridad requeridos.
     * Si el dispositivo no tiene StrongBox, reintenta sin él.
     */
    private fun generateBiometricKey() {
        try {
            generateKey(useStrongBox = true)
        } catch (e: StrongBoxUnavailableException) {
            generateKey(useStrongBox = false)
        } catch (e: ProviderException) {
            generateKey(useStrongBox = false)
        }
    }

    private fun generateKey(useStrongBox: Boolean) {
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
            if (useStrongBox) {
                setIsStrongBoxBacked(true)
            }
        }

        keyGen.init(specBuilder.build())
        keyGen.generateKey()
    }

    /**
     * Obtiene la clave secreta del Keystore.
     */
    private fun getSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)
            keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Prepara un [Cipher] en modo cifrado con IV aleatorio, listo para usarse
     * como [androidx.biometric.BiometricPrompt.CryptoObject].
     * Devuelve null si la clave no existe o está invalidada.
     */
    fun newEncryptCipher(): Cipher? {
        return try {
            val secretKey = getSecretKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Prepara un [Cipher] en modo descifrado con el [iv] almacenado, listo
     * para usarse como [androidx.biometric.BiometricPrompt.CryptoObject].
     * Devuelve null si la clave no existe o está invalidada.
     */
    fun newDecryptCipher(iv: ByteArray): Cipher? {
        return try {
            val secretKey = getSecretKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey,
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )
            cipher
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Elimina la clave biométrica del Keystore.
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
