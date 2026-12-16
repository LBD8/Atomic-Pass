package local.atomicpass.crypto

import com.google.protobuf.CodedInputStream

/**
 * Entrada de un código QR de migración de Google Authenticator
 * (otpauth-migration://offline?data=...).
 *
 * [totp] es null cuando la entrada no se puede importar; en ese caso
 * [error] explica el motivo (HOTP no soportado, semilla inválida, etc.).
 * Las entradas con error se listan en la vista previa y NO se importan.
 */
data class MigrationEntry(
    val title: String,
    val username: String?,
    val totp: TotpPayload?,
    val error: String?
)

/**
 * Contenido decodificado de un QR de migración.
 *
 * Google Authenticator divide exportaciones grandes en varios QR
 * (lotes). [batchSize] y [batchIndex] permiten avisar al usuario de que
 * faltan códigos por escanear.
 */
data class MigrationPayloadData(
    val entries: List<MigrationEntry>,
    val version: Int,
    val batchSize: Int,
    val batchIndex: Int
)

/**
 * Decodificador del formato de migración de Google Authenticator.
 *
 * El payload es un mensaje Protobuf con el esquema público conocido:
 *
 * ```
 * message MigrationPayload {
 *   message OtpParameters {
 *     bytes  secret    = 1;
 *     string name      = 2;   // "Emisor:cuenta" o "cuenta"
 *     string issuer    = 3;
 *     int32  type      = 4;   // 1=HOTP, 2=TOTP
 *     uint32 counter   = 5;
 *     int32  digits    = 6;   // 1=6, 2=8
 *     int32  algorithm = 7;   // 1=SHA1, 2=SHA256, 3=SHA512
 *   }
 *   repeated OtpParameters otp_parameters = 1;
 *   int32 version = 2;      // siempre 1
 *   int32 batch_size = 3;
 *   int32 batch_index = 4;
 *   int32 batch_id = 5;
 * }
 * ```
 *
 * Se usa el runtime Protobuf Lite (CodedInputStream) para leer varints y
 * campos de longitud prefijada con la semántica oficial (incluido el
 * salto de campos desconocidos), sin codegen: el esquema es fijo y está
 * descrito aquí. No se implementa criptografía propia; la validación de
 * semillas reutiliza las mismas reglas que [OtpauthUri].
 */
object OtpauthMigration {

    private const val URI_PREFIX = "otpauth-migration://"
    private const val VERSION = 1
    private const val TYPE_HOTP = 1
    private const val TYPE_TOTP = 2
    private const val DIGITS_SIX = 1
    private const val DIGITS_EIGHT = 2
    private const val ALG_SHA1 = 1
    private const val ALG_SHA256 = 2
    private const val ALG_SHA512 = 3

    /** Semilla mínima de 80 bits, igual que en OtpauthUri. */
    private const val MIN_SECRET_BYTES = 10

    /** Límite defensivo para entradas patológicas. */
    private const val MAX_ENTRIES = 1000

    /**
     * Decodifica una URI otpauth-migration:// completa y valida cada
     * entrada. Los errores por entrada se devuelven en [MigrationEntry.error];
     * solo un URI o payload malformado lanza excepción.
     */
    fun parseUri(uri: String): MigrationPayloadData {
        require(uri.startsWith(URI_PREFIX, ignoreCase = true)) {
            "No es una URI de migración de Google Authenticator"
        }
        val dataParam = extractDataParam(uri)
        val bytes = decodeBase64Url(dataParam)
        return parsePayload(bytes)
    }

    /**
     * Decodifica el payload Protobuf directamente (útil en pruebas).
     */
    fun parsePayload(bytes: ByteArray): MigrationPayloadData {
        val entries = ArrayList<MigrationEntry>()
        var version = VERSION
        var batchSize = 1
        var batchIndex = 0

        val cis = CodedInputStream.newInstance(bytes)
        try {
            while (!cis.isAtEnd) {
                val tag = cis.readTag()
                when (tag ushr 3) {
                    1 -> {
                        val child = readLengthDelimited(cis)
                        if (entries.size >= MAX_ENTRIES) {
                            throw IllegalArgumentException("Demasiadas entradas en el QR")
                        }
                        entries.add(parseOtpParameters(child))
                    }
                    2 -> version = cis.readInt32()
                    3 -> batchSize = cis.readInt32()
                    4 -> batchIndex = cis.readInt32()
                    5 -> cis.readInt32() // batch_id: no se usa
                    else -> cis.skipField(tag)
                }
            }
        } catch (e: Exception) {
            throw IllegalArgumentException("Payload de migración malformado", e)
        }

        require(version == VERSION) {
            "Versión de migración desconocida: $version"
        }
        return MigrationPayloadData(
            entries = entries,
            version = version,
            batchSize = batchSize.coerceAtLeast(1),
            batchIndex = batchIndex.coerceAtLeast(0)
        )
    }

    // -------------------------------------------------------------------
    // Internos
    // -------------------------------------------------------------------

    /** Lee un submensaje delimitado por longitud con pushLimit/popLimit. */
    private fun readLengthDelimited(cis: CodedInputStream): ByteArray {
        val size = cis.readRawVarint32()
        val oldLimit = cis.pushLimit(size)
        val bytes = cis.readRawBytes(size)
        cis.popLimit(oldLimit)
        return bytes
    }

    private fun parseOtpParameters(child: ByteArray): MigrationEntry {
        var secret: ByteArray? = null
        var name = ""
        var issuer = ""
        var type = 0
        var digits = 0
        var algorithm = 0

        val cis = CodedInputStream.newInstance(child)
        try {
            while (!cis.isAtEnd) {
                val tag = cis.readTag()
                when (tag ushr 3) {
                    1 -> secret = cis.readBytes().toByteArray()
                    2 -> name = cis.readString()
                    3 -> issuer = cis.readString()
                    4 -> type = cis.readEnum()
                    5 -> cis.readUInt32() // counter (HOTP): no se usa
                    6 -> digits = cis.readEnum()
                    7 -> algorithm = cis.readEnum()
                    else -> cis.skipField(tag)
                }
            }
        } catch (e: Exception) {
            return MigrationEntry(name, null, null, "Entrada malformada en el QR")
        }

        // Etiqueta: "Emisor:cuenta" o "cuenta". Si el campo issuer viene
        // vacío, se intenta extraerlo del prefijo de la etiqueta.
        var effectiveIssuer = issuer
        var account = name
        if (effectiveIssuer.isBlank() && name.contains(':')) {
            val idx = name.indexOf(':')
            effectiveIssuer = name.substring(0, idx).trim()
            account = name.substring(idx + 1).trim()
        }
        if (effectiveIssuer.isNotBlank() && account.isBlank()) account = effectiveIssuer

        val title = if (effectiveIssuer.isNotBlank()) effectiveIssuer else account
        val username = if (effectiveIssuer.isNotBlank() && account != effectiveIssuer) account else null

        if (title.isBlank()) {
            return MigrationEntry(name, null, null, "Entrada sin nombre")
        }
        if (type == TYPE_HOTP) {
            return MigrationEntry(title, username, null, "HOTP no soportado (Atomic Pass usa TOTP)")
        }
        if (type != TYPE_TOTP) {
            return MigrationEntry(title, username, null, "Tipo de código desconocido")
        }

        val secretBytes = secret
        if (secretBytes == null || secretBytes.size < MIN_SECRET_BYTES) {
            return MigrationEntry(title, username, null, "Semilla demasiado corta")
        }

        val mappedAlgorithm = when (algorithm) {
            0, ALG_SHA1 -> "SHA1"
            ALG_SHA256 -> "SHA256"
            ALG_SHA512 -> "SHA512"
            else -> return MigrationEntry(title, username, null, "Algoritmo no soportado")
        }

        val mappedDigits = when (digits) {
            0, DIGITS_SIX -> 6
            DIGITS_EIGHT -> 8
            else -> return MigrationEntry(title, username, null, "Número de dígitos no soportado")
        }

        // Google Authenticator siempre usa periodos de 30 s (no viaja en el
        // payload), el único periodo soportado por la app por defecto.
        return MigrationEntry(
            title = title,
            username = username,
            totp = TotpPayload(
                secretBase32 = Base32.encode(secretBytes),
                algorithm = mappedAlgorithm,
                digits = mappedDigits,
                periodSeconds = 30
            ),
            error = null
        )
    }

    /** Extrae el parámetro "data" de la query y desescapa %XX si procede. */
    private fun extractDataParam(uri: String): String {
        val queryStart = uri.indexOf('?')
        require(queryStart >= 0) { "La URI de migración no tiene parámetros" }
        val query = uri.substring(queryStart + 1)
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            if (pair.substring(0, eq).equals("data", ignoreCase = true)) {
                val raw = pair.substring(eq + 1)
                return if (raw.contains('%')) percentDecode(raw) else raw
            }
        }
        throw IllegalArgumentException("Falta el parámetro data en la URI de migración")
    }

    private fun percentDecode(value: String): String {
        val out = java.io.ByteArrayOutputStream(value.length)
        var i = 0
        val bytes = value.toByteArray(Charsets.US_ASCII)
        while (i < bytes.size) {
            if (bytes[i] == '%'.code.toByte() && i + 2 < bytes.size) {
                val hex = String(bytes, i + 1, 2, Charsets.US_ASCII)
                val code = hex.toIntOrNull(16)
                if (code != null && code >= 0) {
                    out.write(code)
                    i += 3
                    continue
                }
            }
            out.write(bytes[i].toInt())
            i++
        }
        return out.toString(Charsets.UTF_8)
    }

    /**
     * Base64 con alfabeto URL-safe, con o sin relleno.
     */
    private fun decodeBase64Url(value: String): ByteArray {
        val normalized = value.trim().replace('-', '+').replace('_', '/')
        require(normalized.length % 4 != 1) { "Datos del QR inválidos (longitud base64)" }
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return try {
            java.util.Base64.getDecoder().decode(padded)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Datos del QR inválidos (base64)", e)
        }
    }
}
