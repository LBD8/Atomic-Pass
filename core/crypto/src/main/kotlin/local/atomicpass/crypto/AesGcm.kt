package local.atomicpass.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado autenticado AES-256-GCM.
 *
 * Cada operación usa un nonce aleatorio nuevo de 96 bits y una etiqueta de
 * autenticación de 128 bits. Los [associatedData] vinculan el texto cifrado a
 * su identificador y versión, de modo que un atacante no pueda mover un bloque
 * cifrado entre distintos registros.
 *
 * Cualquier alteración del texto cifrado o del AAD provoca una excepción al
 * descifrar; nunca se devuelve contenido manipulado.
 */
object AesGcm {

    private val random = SecureRandom()

    private const val KEY_BITS = 256
    private const val NONCE_BITS = 96
    private const val TAG_BITS = 128

    /**
     * Cifra [plaintext] con [key] y [associatedData].
     *
     * Devuelve `nonce + ciphertext` (el nonce va al principio para poder leerlo
     * al descifrar sin pasar por una base de datos externa).
     */
    fun encrypt(key: ByteArray, plaintext: ByteArray, associatedData: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BITS / 8)
        random.nextBytes(nonce)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(TAG_BITS, nonce)
        val secretKey = SecretKeySpec(key, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)
        cipher.updateAAD(associatedData)
        val ciphertext = cipher.doFinal(plaintext)

        return nonce + ciphertext
    }

    /**
     * Descifra [noncePlusCiphertext] con [key] y [associatedData].
     *
     * Espera el formato producido por [encrypt]: nonce (12 bytes) + ciphertext.
     * Lanza excepción si el nonce, el cifrado o la etiqueta de autenticación no
     * son válidos.
     */
    fun decrypt(key: ByteArray, noncePlusCiphertext: ByteArray, associatedData: ByteArray): ByteArray {
        if (noncePlusCiphertext.size <= NONCE_BITS / 8) {
            throw IllegalArgumentException("Cifrado demasiado corto: falta nonce o texto cifrado")
        }

        val nonce = noncePlusCiphertext.copyOfRange(0, NONCE_BITS / 8)
        val ciphertext = noncePlusCiphertext.copyOfRange(NONCE_BITS / 8, noncePlusCiphertext.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(TAG_BITS, nonce)
        val secretKey = SecretKeySpec(key, "AES")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        cipher.updateAAD(associatedData)
        return cipher.doFinal(ciphertext)
    }
}
