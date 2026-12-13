package local.atomicpass.crypto

/**
 * Contenedor versiónado de una clave de bóveda envuelta.
 *
 * La clave de bóveda (VK) nunca se guarda en claro. Se envuelve de dos formas:
 * 1. con una clave derivada de la contraseña maestra mediante PBKDF2 (objetivo: Argon2id);
 * 2. con una clave de Android Keystore (implementada en el módulo app).
 *
 * Este archivo solo define el formato y la envoltura criptográfica pura.
 */
data class WrappedVaultKey(
    val version: Int,
    val wrappedWithPassword: ByteArray, // nonce + PBKDF2(password) → AES-GCM(VK)
    val wrappedWithKeystore: ByteArray? = null // nonce + AES-GCM(Keystore key → VK)
)

/**
 * Envuelve [vaultKey] con una clave derivada de [password] mediante PBKDF2.
 *
 * Devuelve un [WrappedVaultKey] listo para guardarse. El nonce es aleatorio y
 * los AAD vinculan el contenido al identificador de bóveda y a la versión.
 *
 * [password] se borra de memoria tan pronto como se deriva la clave.
 */
fun wrapVaultKeyWithPassword(
    vaultKey: ByteArray,
    password: CharArray,
    vaultId: String,
    params: KdfParams = Kdf.defaultParams
): WrappedVaultKey {
    val salt = Kdf.generateSalt(params.saltLength)

    try {
        val derivedKey = Kdf.derive(password, salt, params)
        val dbKey = Hkdf.derive(derivedKey, salt, "atomic-pass/database/v1".toByteArray(), 32)

        val aad = "atomic-pass:vault:$vaultId:wrapper:v1".toByteArray()
        val wrapped = AesGcm.encrypt(dbKey, vaultKey, aad)

        return WrappedVaultKey(
            version = FormatVersion.VAULT_KEY_WRAPPER,
            wrappedWithPassword = salt + wrapped,
            wrappedWithKeystore = null
        )
    } finally {
        Kdf.erase(password)
    }
}

/**
 * Desenvuelve [wrapped] usando [password].
 *
 * Lanza excepción si la contraseña es incorrecta o si el contenedor ha sido
 * manipulado (fallo de autenticación GCM).
 *
 * [password] se borra de memoria tan pronto como se deriva la clave.
 */
fun unwrapVaultKeyWithPassword(
    wrapped: WrappedVaultKey,
    password: CharArray,
    vaultId: String,
    params: KdfParams = Kdf.defaultParams
): ByteArray {
    require(wrapped.version == FormatVersion.VAULT_KEY_WRAPPER) {
        "Formato de envoltura desconocido: ${wrapped.version}"
    }

    val payload = wrapped.wrappedWithPassword
    val salt = payload.copyOfRange(0, params.saltLength)

    try {
        val derivedKey = Kdf.derive(password, salt, params)
        val dbKey = Hkdf.derive(derivedKey, salt, "atomic-pass/database/v1".toByteArray(), 32)

        val aad = "atomic-pass:vault:$vaultId:wrapper:v1".toByteArray()
        val wrappedContent = payload.copyOfRange(params.saltLength, payload.size)

        return AesGcm.decrypt(dbKey, wrappedContent, aad)
    } finally {
        Kdf.erase(password)
    }
}
