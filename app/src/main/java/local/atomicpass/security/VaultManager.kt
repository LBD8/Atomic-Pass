package local.atomicpass.security

import android.content.Context
import android.util.Base64
import javax.crypto.Cipher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import local.atomicpass.crypto.FormatVersion
import local.atomicpass.crypto.Kdf
import local.atomicpass.crypto.WrappedVaultKey
import local.atomicpass.crypto.unwrapVaultKeyWithPassword
import local.atomicpass.crypto.wrapVaultKeyWithPassword
import local.atomicpass.db.VaultDatabaseHelper
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * Gestor principal de la bóveda de Atomic Pass.
 *
 * Coordina:
 * - La clave de bóveda (VK) en memoria
 * - La creación de la bóveda en el primer arranque
 * - El desbloqueo con contraseña maestra (Argon2id/PBKDF2)
 * - El desbloqueo con biometría (Android Keystore + CryptoObject)
 * - El acceso a la base de datos SQLCipher
 * - El bloqueo automático al salir o por inactividad
 *
 * Nunca guarda la contraseña maestra ni la clave de bóveda en disco.
 * Cuando la app se bloquea, la VK se elimina de memoria y la base de
 * datos se cierra.
 */
object VaultManager {

    /** Identificador de la única bóveda de la app (decisión fase 2). */
    const val DEFAULT_VAULT_ID = "default-vault"

    private const val LOCK_TIMEOUT_MINUTES = 5

    private val random = SecureRandom()

    @Volatile
    private var vaultKey: ByteArray? = null

    @Volatile
    private var wrappedWithPassword: ByteArray? = null

    @Volatile
    private var wrappedWithKeystore: ByteArray? = null

    @Volatile
    private var lastUnlockTime: Long = 0

    @Volatile
    private var databaseHelper: VaultDatabaseHelper? = null

    // Sesión pendiente de creación (mientras el usuario se autentica con biometría)
    @Volatile
    private var pendingVaultKey: ByteArray? = null

    @Volatile
    private var pendingWrappedPassword: ByteArray? = null

    @Volatile
    private var pendingVaultId: String? = null

    /**
     * Estado actual de la bóveda.
     */
    enum class State {
        LOCKED,        // Nunca se ha desbloqueado o se bloqueó
        UNLOCKED,      // Desbloqueada y lista para usar
        LOCKING,       // En proceso de bloqueo
    }

    @Volatile
    private var state: State = State.LOCKED

    /**
     * Estado observable de desbloqueo para la interfaz.
     */
    private val _unlockState = MutableStateFlow(false)
    val unlockState: StateFlow<Boolean> = _unlockState.asStateFlow()

    /**
     * Inicializa el gestor con el contexto de la app.
     * Carga los wrappers almacenados si existen.
     */
    fun initialize(context: Context, vaultId: String) {
        val storedWrappers = loadStoredWrappers(context)
        wrappedWithPassword = storedWrappers.first
        wrappedWithKeystore = storedWrappers.second

        databaseHelper = null
        state = State.LOCKED
        _unlockState.value = false
    }

    /**
     * Verifica si hay una bóveda creada (tiene wrappers almacenados).
     */
    fun hasVault(): Boolean {
        return wrappedWithPassword != null || wrappedWithKeystore != null
    }

    // -----------------------------------------------------------------------
    // Creación de bóveda (primer arranque)
    // -----------------------------------------------------------------------

    /**
     * Prepara la creación de la bóveda:
     * 1. Genera la clave de bóveda aleatoria.
     * 2. La envuelve con la contraseña maestra (PBKDF2).
     * 3. Prepara un Cipher de Keystore para envolverla con biometría.
     *
     * Devuelve el [Cipher] para usar como CryptoObject en BiometricPrompt.
     * Devuelve null si algo falla (en ese caso no queda nada a medio crear).
     * La contraseña se borra de memoria dentro de la envoltura.
     */
    fun beginCreateVault(
        context: Context,
        masterPassword: CharArray,
        vaultId: String
    ): Cipher? {
        if (hasVault()) {
            Kdf.erase(masterPassword)
            return null
        }
        try {
            val newKey = ByteArray(32).also(random::nextBytes)
            pendingVaultKey = newKey

            val wrapped = wrapVaultKeyWithPassword(newKey, masterPassword, vaultId)

            if (!KeystoreHelper.ensureKeyExists(context)) {
                cancelPendingCreation()
                return null
            }

            val cipher = KeystoreHelper.newEncryptCipher()
            if (cipher == null) {
                cancelPendingCreation()
                return null
            }

            pendingWrappedPassword = wrapped.wrappedWithPassword
            pendingVaultId = vaultId
            return cipher
        } catch (e: Exception) {
            cancelPendingCreation()
            return null
        }
    }

    /**
     * Completa la creación tras una autenticación biométrica exitosa con el
     * [Cipher] entregado como CryptoObject.
     *
     * Cifra la clave de bóveda con Keystore, guarda ambos wrappers y deja la
     * bóveda desbloqueada.
     */
    fun completeCreateVault(context: Context, cipher: Cipher): Boolean {
        val key = pendingVaultKey
        val wrapped = pendingWrappedPassword
        val vaultId = pendingVaultId
        if (key == null || wrapped == null || vaultId == null) {
            return false
        }
        return try {
            val encrypted = cipher.doFinal(key)
            val keystoreWrapped = cipher.iv + encrypted

            saveWrappers(context, wrapped, keystoreWrapped)
            wrappedWithPassword = wrapped
            wrappedWithKeystore = keystoreWrapped

            // Copia activa: la pendiente se borra en el finally.
            val activeKey = key.copyOf()
            markUnlocked(activeKey)
            initializeDatabase(context, activeKey)
            true
        } catch (e: Exception) {
            false
        } finally {
            cancelPendingCreation()
        }
    }

    /**
     * Descarta una creación pendiente y borra su material de memoria.
     */
    fun cancelPendingCreation() {
        pendingVaultKey?.fill(0)
        pendingVaultKey = null
        pendingWrappedPassword = null
        pendingVaultId = null
    }

    // -----------------------------------------------------------------------
    // Desbloqueo
    // -----------------------------------------------------------------------

    /**
     * Desbloquea la bóveda con contraseña maestra.
     * La contraseña se borra de memoria durante el desenvuelto.
     */
    fun unlockWithPassword(
        context: Context,
        masterPassword: CharArray,
        vaultId: String
    ): Boolean {
        return try {
            val wrapped = wrappedWithPassword
                ?: return false

            val newVaultKey = unwrapVaultKeyWithPassword(
                WrappedVaultKey(
                    version = FormatVersion.VAULT_KEY_WRAPPER,
                    wrappedWithPassword = wrapped,
                    wrappedWithKeystore = null
                ),
                masterPassword,
                vaultId
            )

            markUnlocked(newVaultKey)
            initializeDatabase(context, newVaultKey)

            true
        } catch (e: Exception) {
            false
        } finally {
            Kdf.erase(masterPassword)
        }
    }

    /**
     * Verdadero si existe un wrapper de Keystore utilizable para el
     * desbloqueo biométrico (usado por la UI para mostrar/ocultar el botón).
     */
    fun canBiometricUnlock(): Boolean = beginBiometricUnlock() != null

    /**
     * Prepara el desbloqueo biométrico: devuelve el [Cipher] en modo
     * descifrado para usar como CryptoObject en BiometricPrompt.
     * Devuelve null si no hay wrapper de Keystore o la clave está invalidada.
     */
    fun beginBiometricUnlock(): Cipher? {
        val encrypted = wrappedWithKeystore ?: return null
        if (encrypted.size <= KeystoreHelper.GCM_IV_LENGTH) return null

        val iv = encrypted.copyOfRange(0, KeystoreHelper.GCM_IV_LENGTH)
        return KeystoreHelper.newDecryptCipher(iv)
    }

    /**
     * Completa el desbloqueo biométrico tras una autenticación exitosa con el
     * [Cipher] entregado como CryptoObject.
     */
    fun completeBiometricUnlock(context: Context, cipher: Cipher): Boolean {
        val encrypted = wrappedWithKeystore ?: return false
        return try {
            val ciphertext = encrypted.copyOfRange(
                KeystoreHelper.GCM_IV_LENGTH,
                encrypted.size
            )
            val key = cipher.doFinal(ciphertext)

            markUnlocked(key)
            initializeDatabase(context, key)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Cambia la contraseña maestra.
     * Requiere que la bóveda esté desbloqueada.
     */
    fun changeMasterPassword(
        context: Context,
        vaultId: String,
        oldPassword: CharArray,
        newPassword: CharArray
    ): Boolean {
        return try {
            require(state == State.UNLOCKED) { "La bóveda debe estar desbloqueada" }
            require(vaultKey != null) { "No hay clave de bóveda en memoria" }

            // Reenvelopar con la nueva contraseña
            val wrappedPassword = wrapVaultKeyWithPassword(
                vaultKey!!,
                newPassword,
                vaultId
            )

            saveWrappers(
                context,
                wrappedWithPassword = wrappedPassword.wrappedWithPassword,
                wrappedWithKeystore = wrappedWithKeystore
            )
            wrappedWithPassword = wrappedPassword.wrappedWithPassword

            true
        } finally {
            Kdf.erase(oldPassword)
            Kdf.erase(newPassword)
        }
    }

    // -----------------------------------------------------------------------
    // Bloqueo
    // -----------------------------------------------------------------------

    /**
     * Bloquea la bóveda. Limpia la clave de memoria y cierra la base de datos.
     */
    fun lock() {
        cancelPendingCreation()
        vaultKey?.fill(0)
        vaultKey = null
        databaseHelper = null
        lastUnlockTime = 0
        state = State.LOCKED
        _unlockState.value = false
        VaultDatabaseHelper.closeInstance()
    }

    /**
     * Verifica si la bóveda está desbloqueada y lista para usar.
     */
    fun isUnlocked(): Boolean {
        if (state != State.UNLOCKED || vaultKey == null) {
            return false
        }

        // Verificar inactividad
        val now = System.currentTimeMillis()
        val inactiveMinutes = TimeUnit.MILLISECONDS.toMinutes(now - lastUnlockTime)
        if (inactiveMinutes >= LOCK_TIMEOUT_MINUTES) {
            lock()
            return false
        }

        return true
    }

    /**
     * Obtiene la clave de bóveda si está desbloqueada.
     * Lanza excepción si está bloqueada.
     */
    fun getVaultKey(): ByteArray {
        require(isUnlocked()) { "La bóveda está bloqueada" }
        return vaultKey!!
    }

    /**
     * Copia del blob «clave de bóveda envuelta con la contraseña maestra»
     * (PBKDF2 + AES-GCM), para incrustarlo en los archivos de respaldo.
     *
     * Permite restaurar el respaldo en otro teléfono solo con la contraseña
     * maestra, sin necesidad de conocerla al crear el respaldo.
     * Devuelve null si la bóveda está bloqueada.
     */
    fun getPasswordWrappedVaultKeyBlob(): ByteArray? {
        if (!isUnlocked()) return null
        return wrappedWithPassword?.copyOf()
    }

    /**
     * Obtiene el helper de la base de datos SQLCipher.
     * Lanza excepción si está bloqueada.
     */
    fun getDatabaseHelper(context: Context): VaultDatabaseHelper {
        require(isUnlocked()) { "La bóveda está bloqueada" }
        return databaseHelper ?: initializeDatabase(context, vaultKey!!)
    }

    /**
     * Variante sin excepción para procesos en segundo plano (autocompletado):
     * devuelve null si la bóveda está bloqueada, sin revelar el motivo.
     */
    fun getDatabaseHelperIfUnlocked(context: Context): VaultDatabaseHelper? {
        if (!isUnlocked() || vaultKey == null) return null
        return databaseHelper ?: initializeDatabase(context, vaultKey!!)
    }

    // -----------------------------------------------------------------------
    // Operaciones privadas
    // -----------------------------------------------------------------------

    private fun markUnlocked(key: ByteArray) {
        vaultKey = key
        lastUnlockTime = System.currentTimeMillis()
        state = State.UNLOCKED
        _unlockState.value = true
    }

    private fun initializeDatabase(context: Context, dbKey: ByteArray): VaultDatabaseHelper {
        val helper = VaultDatabaseHelper.getInstance(context, dbKey)
        databaseHelper = helper
        return helper
    }

    private fun loadStoredWrappers(context: Context): Pair<ByteArray?, ByteArray?> {
        val prefs = context.getSharedPreferences("atomic_pass_vault", Context.MODE_PRIVATE)
        val passwordB64 = prefs.getString("wrapped_with_password", null)
        val keystoreB64 = prefs.getString("wrapped_with_keystore", null)
        return Pair(
            passwordB64?.let { Base64.decode(it, Base64.DEFAULT) },
            keystoreB64?.let { Base64.decode(it, Base64.DEFAULT) }
        )
    }

    private fun saveWrappers(
        context: Context,
        wrappedWithPassword: ByteArray?,
        wrappedWithKeystore: ByteArray?
    ) {
        val prefs = context.getSharedPreferences("atomic_pass_vault", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        wrappedWithPassword?.let { editor.putString("wrapped_with_password", Base64.encodeToString(it, Base64.DEFAULT)) }
        wrappedWithKeystore?.let { editor.putString("wrapped_with_keystore", Base64.encodeToString(it, Base64.DEFAULT)) }
        editor.apply()
    }
}
