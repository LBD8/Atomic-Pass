package local.atomicpass.crypto

/**
 * Versión del formato de contenedores cifrados de Atomic Pass.
 *
 * Permite reconocer archivos antiguos y rechazar formatos desconocidos
 * sin intentar abrirlos con una versión incompatible.
 */
object FormatVersion {
    const val VAULT_KEY_WRAPPER = 1
    const val PAYLOAD = 1
    const val BACKUP_FILE = 1
    const val EXPORT_FILE = 1
}
