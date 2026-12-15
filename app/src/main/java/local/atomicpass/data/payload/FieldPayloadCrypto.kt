package local.atomicpass.data.payload

import local.atomicpass.crypto.AesGcm
import local.atomicpass.crypto.Hkdf

/**
 * Cifrado a nivel de campo para el payload de los elementos.
 *
 * La clave de campo se deriva de la clave de bóveda con HKDF y una etiqueta
 * de dominio propia, de modo que una fuga de la clave de la base de datos
 * SQLCipher no exponga los secretos. El AAD vincula cada blob a su elemento,
 * impidiendo que un payload se mueva entre registros.
 *
 * Formato: nonce (12) + ciphertext + etiqueta (AES-GCM).
 */
object FieldPayloadCrypto {

    private const val INFO = "atomic-pass/field/payload/v1"
    private val SALT = ByteArray(32) // derivación determinista desde la clave de bóveda

    private fun aad(itemId: String): ByteArray =
        "atomic-pass/item/$itemId".toByteArray(Charsets.UTF_8)

    fun encrypt(vaultKey: ByteArray, itemId: String, plaintext: ByteArray): ByteArray {
        val key = Hkdf.derive(vaultKey, SALT, INFO.toByteArray(Charsets.UTF_8), 32)
        try {
            return AesGcm.encrypt(key, plaintext, aad(itemId))
        } finally {
            key.fill(0)
        }
    }

    /**
     * Descifra el blob. Lanza excepción si el contenido o el AAD no
     * corresponden (elemento distinto, contenido manipulado).
     */
    fun decrypt(vaultKey: ByteArray, itemId: String, blob: ByteArray): ByteArray {
        val key = Hkdf.derive(vaultKey, SALT, INFO.toByteArray(Charsets.UTF_8), 32)
        try {
            return AesGcm.decrypt(key, blob, aad(itemId))
        } finally {
            key.fill(0)
        }
    }
}
