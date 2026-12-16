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

    /**
     * Formato de exportación manual cifrada (fase 7): APBK v2 con la DEK
     * envuelta directamente con una contraseña independiente (distinta de
     * la maestra). El archivo es autosuficiente: la sal y los parámetros
     * KDF viajan dentro, así que se restaura en cualquier dispositivo.
     */
    const val EXPORT_FILE = 2
}
