package local.atomicpass.crypto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Parámetros TOTP de un elemento de la bóveda.
 */
@Serializable
data class TotpPayload(
    val secretBase32: String,
    val algorithm: String = "SHA1",
    val digits: Int = 6,
    val periodSeconds: Int = 30
)

/**
 * Contenido secreto versionado de un elemento de la bóveda.
 *
 * Este objeto vive en memoria solo mientras la bóveda está desbloqueada.
 * En disco se guarda cifrado a nivel de campo con AES-GCM (clave derivada
 * de la clave de bóveda) además del cifrado global de SQLCipher.
 */
@Serializable
data class VaultPayload(
    val version: Int = FormatVersion.PAYLOAD,
    val password: String = "",
    val totp: TotpPayload? = null,
    // Fase 7: notas (necesarias para importar desde otros gestores sin
    // perder datos). Campo opcional con valor por defecto: los payloads
    // antiguos sin "notes" se decodifican igual (ignoreUnknownKeys) y los
    // nuevos con "notes" son ignorados por versiones anteriores.
    val notes: String = ""
)

/**
 * Codificador/decodificador del payload versionado.
 *
 * - [decode] rechaza versiones desconocidas.
 * - Campos desconocidos en el JSON se ignoran para compatibilidad hacia adelante.
 */
object VaultPayloadCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(payload: VaultPayload): ByteArray {
        return json.encodeToString(VaultPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
    }

    /**
     * Decodifica JSON versionado. Lanza excepción en JSON inválido o
     * versión desconocida.
     */
    fun decode(bytes: ByteArray): VaultPayload {
        val text = bytes.toString(Charsets.UTF_8)
        val payload = json.decodeFromString(VaultPayload.serializer(), text)
        require(payload.version == FormatVersion.PAYLOAD) {
            "Versión de payload desconocida: ${payload.version}"
        }
        return payload
    }

    /**
     * Interpreta filas antiguas (anteriores al formato JSON): el payload era
     * la contraseña en UTF-8 plano.
     */
    fun decodeLegacy(bytes: ByteArray): VaultPayload {
        return VaultPayload(
            version = FormatVersion.PAYLOAD,
            password = bytes.toString(Charsets.UTF_8)
        )
    }
}
