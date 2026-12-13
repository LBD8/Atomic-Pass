package local.atomicpass.crypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters

/**
 * Derivación de claves con HKDF-SHA-256.
 *
 * Separa dominios mediante etiquetas (info) para que una misma clave maestra
 * produzca claves independientes para distintos fines (base de datos, contenido,
 * respaldo, exportación).
 */
object Hkdf {

    /**
     * Deriva [lengthBytes] bytes a partir de [ikm] (clave de entrada),
     * [salt] y [info] (etiqueta de dominio).
     */
    fun derive(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        lengthBytes: Int
    ): ByteArray {
        val hkdf = HKDFBytesGenerator(SHA256Digest())
        val parameters = HKDFParameters(salt, ikm, info)
        hkdf.init(parameters)
        val output = ByteArray(lengthBytes)
        hkdf.generateBytes(output, 0, lengthBytes)
        return output
    }
}
