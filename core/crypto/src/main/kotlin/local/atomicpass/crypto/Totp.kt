package local.atomicpass.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Algoritmos HMAC soportados por TOTP (RFC 6238).
 */
enum class OtpAlgorithm(val macAlgorithm: String) {
    SHA1("HmacSHA1"),
    SHA256("HmacSHA256"),
    SHA512("HmacSHA512");

    companion object {
        /**
         * Acepta "SHA1"/"SHA-1", "SHA256"/"SHA-256" y "SHA512"/"SHA-512".
         * Devuelve [IllegalArgumentException] para cualquier otro valor.
         */
        fun fromName(name: String?): OtpAlgorithm {
            return when (name?.trim()?.uppercase()?.replace("-", "")) {
                null, "" -> SHA1
                "SHA1" -> SHA1
                "SHA256" -> SHA256
                "SHA512" -> SHA512
                else -> throw IllegalArgumentException("Algoritmo TOTP no soportado: $name")
            }
        }
    }
}

/**
 * TOTP según RFC 6238 (basado en HOTP, RFC 4226).
 *
 * Reglas estrictas de la fase:
 * - Semilla de al menos 80 bits (10 bytes).
 * - 6 u 8 dígitos.
 * - Periodo entre 15 y 300 segundos.
 * - Nunca se genera un código con parámetros inválidos.
 */
object Totp {

    const val MIN_SECRET_BYTES = 10 // 80 bits
    const val MIN_PERIOD_SECONDS = 15
    const val MAX_PERIOD_SECONDS = 300

    /**
     * Decodifica y valida una semilla en Base32.
     * Lanza excepción si es inválida o demasiado corta.
     */
    fun validateSecret(base32: String): ByteArray {
        val secret = Base32.decode(base32)
        require(secret.size >= MIN_SECRET_BYTES) {
            "Semilla demasiado corta: ${secret.size} bytes (mínimo $MIN_SECRET_BYTES)"
        }
        return secret
    }

    /**
     * HOTP (RFC 4226) con [counter] big-endian de 64 bits y truncado dinámico.
     */
    fun hotp(
        secret: ByteArray,
        counter: Long,
        algorithm: OtpAlgorithm,
        digits: Int
    ): String {
        require(secret.size >= MIN_SECRET_BYTES) { "Semilla demasiado corta" }
        require(digits == 6 || digits == 8) { "Dígitos no soportados: $digits" }

        val mac = Mac.getInstance(algorithm.macAlgorithm)
        mac.init(SecretKeySpec(secret, algorithm.macAlgorithm))

        val message = ByteArray(8)
        for (i in 0 until 8) {
            message[i] = (counter shr ((7 - i) * 8)).toByte()
        }

        val digest = mac.doFinal(message)

        // Truncado dinámico (RFC 4226, sección 5.3)
        val offset = digest[digest.size - 1].toInt() and 0x0F
        val binary = ((digest[offset].toInt() and 0x7F) shl 24) or
            ((digest[offset + 1].toInt() and 0xFF) shl 16) or
            ((digest[offset + 2].toInt() and 0xFF) shl 8) or
            (digest[offset + 3].toInt() and 0xFF)

        var modulus = 1L
        repeat(digits) { modulus *= 10L }
        return (binary % modulus).toString().padStart(digits, '0')
    }

    /**
     * TOTP (RFC 6238): HOTP con contador = piso(tiempo / periodo).
     */
    fun totp(
        secret: ByteArray,
        timeMillis: Long,
        periodSeconds: Int,
        algorithm: OtpAlgorithm,
        digits: Int
    ): String {
        require(periodSeconds in MIN_PERIOD_SECONDS..MAX_PERIOD_SECONDS) {
            "Periodo fuera de rango: $periodSeconds"
        }
        val counter = timeMillis / 1000L / periodSeconds
        return hotp(secret, counter, algorithm, digits)
    }

    /**
     * Segundos que faltan para que expire el código actual.
     */
    fun remainingSeconds(timeMillis: Long, periodSeconds: Int): Int {
        val seconds = (timeMillis / 1000L) % periodSeconds
        return (periodSeconds - seconds).toInt()
    }
}
