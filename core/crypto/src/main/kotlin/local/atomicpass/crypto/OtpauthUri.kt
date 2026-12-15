package local.atomicpass.crypto

import java.net.URLDecoder

/**
 * Resultado de una URI otpauth://totp validada.
 *
 * La semilla se mantiene en Base32 tal cual; su decodificación ocurre solo
 * en el momento de generar códigos.
 */
data class OtpauthTotp(
    val label: String,
    val issuer: String?,
    val secretBase32: String,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val periodSeconds: Int
)

/**
 * Parser estricto de URIs otpauth://totp (RFC 6238 + convención de Google).
 *
 * - Solo acepta el tipo "totp".
 * - Rechaza semillas inválidas, dígitos distintos de 6/8 y periodos fuera de
 *   rango (cuando están presentes en la URI).
 * - No registra ni devuelve la URI completa en mensajes de error.
 */
object OtpauthUri {

    private const val PREFIX = "otpauth://"

    fun parse(uri: String): OtpauthTotp {
        require(uri.length <= 512) { "URI demasiado larga" }
        require(uri.startsWith(PREFIX, ignoreCase = true)) {
            "No es una URI otpauth://"
        }

        val rest = uri.substring(PREFIX.length)
        val type = rest.substringBefore('/').trim().lowercase()
        require(type == "totp") { "Tipo otpauth no soportado" }

        val afterType = rest.substringAfter('/', missingDelimiterValue = "")
        val queryIndex = afterType.indexOf('?')
        if (queryIndex < 0) {
            throw IllegalArgumentException("URI sin parámetros")
        }

        val rawLabel = afterType.substring(0, queryIndex)
        val query = afterType.substring(queryIndex + 1)

        val params = HashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = decodeComponent(if (eq >= 0) pair.substring(0, eq) else pair)
            val value = decodeComponent(if (eq >= 0) pair.substring(eq + 1) else "")
            params[key] = value
        }

        val secretBase32 = params["secret"]
            ?: throw IllegalArgumentException("Falta el parámetro obligatorio 'secret'")
        Totp.validateSecret(secretBase32)

        val algorithm = try {
            OtpAlgorithm.fromName(params["algorithm"])
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Parámetro 'algorithm' inválido")
        }

        val digits = params["digits"]?.let {
            (it.toIntOrNull() ?: throw IllegalArgumentException("Parámetro 'digits' inválido"))
                .also { d ->
                    require(d == 6 || d == 8) { "Parámetro 'digits' inválido" }
                }
        } ?: 6

        val periodSeconds = params["period"]?.let {
            (it.toIntOrNull() ?: throw IllegalArgumentException("Parámetro 'period' inválido"))
                .also { p ->
                    require(p in Totp.MIN_PERIOD_SECONDS..Totp.MAX_PERIOD_SECONDS) {
                        "Parámetro 'period' inválido"
                    }
                }
        } ?: 30

        var label = decodeComponent(rawLabel)
        var issuer = params["issuer"]?.takeIf { it.isNotBlank() }

        // Etiqueta "Issuer:Account": extraer el emisor si no vino como
        // parámetro, o quitar el prefijo si coincide con el parámetro.
        val colon = label.indexOf(':')
        if (colon > 0) {
            val candidate = label.substring(0, colon).trim()
            when {
                issuer == null && candidate.isNotEmpty() -> {
                    issuer = candidate
                    label = label.substring(colon + 1).trim()
                }
                issuer != null && candidate == issuer -> {
                    label = label.substring(colon + 1).trim()
                }
                else -> {}
            }
        }
        require(label.isNotBlank()) { "Etiqueta vacía" }

        return OtpauthTotp(
            label = label,
            issuer = issuer,
            secretBase32 = secretBase32.replace(" ", "").replace("-", "").uppercase(),
            algorithm = algorithm,
            digits = digits,
            periodSeconds = periodSeconds
        )
    }

    private fun decodeComponent(value: String): String {
        return try {
            URLDecoder.decode(value, Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Componente URI inválido")
        }
    }
}
