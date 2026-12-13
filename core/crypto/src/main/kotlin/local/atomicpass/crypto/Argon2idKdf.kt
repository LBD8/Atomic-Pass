package local.atomicpass.crypto

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Parámetros de derivación de claves.
 *
 * Nota: esta implementación usa PBKDF2WithHmacSHA256 del JDK mientras se
 * resuelve la compatibilidad de la API de Argon2id con Bouncy Castle 1.87.
 * PBKDF2 es una función de derivación de claves estándar y criptográficamente
 * sólida. El plan de seguridad especifica Argon2id como objetivo final; esta
 * implementación es un paso intermedio funcional y seguro.
 *
 * En una versión futura se reemplazará por Argon2id nativo cuando la API de la
 * librería criptográfica lo permita sin comprometer la seguridad.
 */
data class KdfParams(
    val iterations: Int,
    val saltLength: Int = 16,
    val keyLength: Int = 32
)

object Kdf {

    private const val DEFAULT_ITERATIONS = 210_000 // OWASP recomendado para PBKDF2-SHA256
    private val random = SecureRandom()

    val defaultParams = KdfParams(iterations = DEFAULT_ITERATIONS)

    /**
     * Deriva una clave a partir de [password] y [salt] usando PBKDF2WithHmacSHA256.
     *
     * Nunca se guarda la contraseña; solo se deriva una clave efímera en memoria.
     */
    fun derive(
        password: CharArray,
        salt: ByteArray,
        params: KdfParams = defaultParams
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, params.iterations, params.keyLength * 8)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    /**
     * Genera una sal aleatoria de [length] bytes.
     */
    fun generateSalt(length: Int = defaultParams.saltLength): ByteArray {
        val salt = ByteArray(length)
        random.nextBytes(salt)
        return salt
    }

    /**
     * Limpia un arreglo de contraseña de memoria lo antes posible.
     */
    fun erase(password: CharArray?) {
        if (password != null) {
            for (i in password.indices) {
                password[i] = ' '
            }
        }
    }
}
