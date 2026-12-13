package local.atomicpass.security

import android.content.Context
import android.util.Base64
import local.atomicpass.crypto.AesGcm
import local.atomicpass.crypto.FormatVersion
import local.atomicpass.crypto.Hkdf
import local.atomicpass.crypto.Kdf
import local.atomicpass.crypto.KdfParams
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
 * - El desbloqueo con contraseña maestra (Argon2id/PBKDF2)
 * - El desbloqueo con biometría (Android Keystore)
 * - El acceso a la base de datos SQLCipher
 * - El bloqueo automático al salir o por inactividad
 *
 * Nunca guarda la contraseña maestra ni la clave de bóveda en disco.
 * Cuando la app se bloquea, la VK se elimina de memoria.
 */
object VaultManager {

    private const val LOCK_TIMEOUT_MINUTES = 5

    private val random = SecureRandom()

    @Volatile
    private var vaultKey: ByteArray? = null

    @Volatile
    private var wrappedWithKeystore: ByteArray? = null

    @Volatile
    private var wrappedWithPassword: ByteArray? = null

    @Volatile
    private var lastUnlockTime: Long = 0

    @Volatile
    private var databaseHelper: VaultDatabaseHelper? = null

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
     * Inicializa el gestor con el contexto de la app.
     * Carga los wrappers almacenados si existen.
     */
    fun initialize(context: Context, vaultId: String) {
        val storedWrappers = loadStoredWrappers(context)
        wrappedWithPassword = storedWrappers.first
        wrappedWithKeystore = storedWrappers.second

        databaseHelper = null
        state = if (wrappedWithPassword != null || wrappedWithKeystore != null) {
            State.LOCKED
        } else {
            State.LOCKED // Aún no hay bóveda creada
        }
    }

    /**
     * Crea una nueva bóveda con la contraseña maestra.
     * Genera una clave de bóveda aleatoria y la envuelve con PBKDF2 + Keystore.
     */
    fun createVault(
        context: Context,
        masterPassword: CharArray,
        vaultId: String
    ): Boolean {
        return try {
            // 1. Generar clave de bóveda aleatoria
            val newVaultKey = ByteArray(32)
            random.nextBytes(newVaultKey)

            // 2. Envolver con contraseña maestra (PBKDF2)
            val wrappedPassword = wrapVaultKeyWithPassword(
                newVaultKey,
                masterPassword,
                vaultId
            )

            // 3. Asegurar que existe la clave biométrica en Keystore
            if (!KeystoreHelper.ensureKeyExists(context)) {
                return false
            }

            // 4. Envolver con Keystore (biometría)
            val encryptedVaultKey = KeystoreHelper.encryptWithKeystore(context, newVaultKey)
                ?: return false

            // 5. Guardar wrappers
            saveWrappers(
                context,
                wrappedWithPassword = wrappedPassword.wrappedWithPassword,
                wrappedWithKeystore = encryptedVaultKey
            )

            // 6. Desbloquear inmediatamente
            vaultKey = newVaultKey
            lastUnlockTime = System.currentTimeMillis()
            state = State.UNLOCKED

            // 7. Inicializar base de datos
            initializeDatabase(context, newVaultKey)

            true
        } catch (e: Exception) {
            false
        } finally {
            Kdf.erase(masterPassword)
        }
    }

    /**
     * Desbloquea la bóveda con contraseña maestra.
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
                local.atomicpass.crypto.WrappedVaultKey(
                    version = FormatVersion.VAULT_KEY_WRAPPER,
                    wrappedWithPassword = wrapped,
                    wrappedWithKeystore = null
                ),
                masterPassword,
                vaultId
            )

            vaultKey = newVaultKey
            lastUnlockTime = System.currentTimeMillis()
            state = State.UNLOCKED

            initializeDatabase(context, newVaultKey)

            true
        } catch (e: Exception) {
            false
        } finally {
            Kdf.erase(masterPassword)
        }
    }

    /**
     * Desbloquea la bóveda con biometría.
     * La llamada debe hacerse después de que BiometricPrompt retorne éxito.
     */
    fun unlockWithBiometrics(context: Context): Boolean {
        return try {
            val encryptedKey = wrappedWithKeystore
                ?: return false

            val decryptedKey = KeystoreHelper.decryptWithKeystore(context, encryptedKey)
                ?: return false

            vaultKey = decryptedKey
            lastUnlockTime = System.currentTimeMillis()
            state = State.UNLOCKED

            initializeDatabase(context, decryptedKey)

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

            true
        } finally {
            Kdf.erase(oldPassword)
            Kdf.erase(newPassword)
        }
    }

    /**
     * Bloquea la bóveda. Limpia la clave de memoria y cierra la base de datos.
     */
    fun lock() {
        vaultKey = null
        databaseHelper = null
        lastUnlockTime = 0
        state = State.LOCKED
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
     * Obtiene el helper de la base de datos SQLCipher.
     * Lanza excepción si está bloqueada.
     */
    fun getDatabaseHelper(context: Context): VaultDatabaseHelper {
        require(isUnlocked()) { "La bóveda está bloqueada" }
        return databaseHelper!!
    }

    /**
     * Verifica si hay una bóveda creada (tiene wrappers almacenados).
     */
    fun hasVault(): Boolean {
        return wrappedWithPassword != null || wrappedWithKeystore != null
    }

    // -----------------------------------------------------------------------
    // Operaciones privadas de persistencia de wrappers
    // -----------------------------------------------------------------------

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

    private fun initializeDatabase(context: Context, dbKey: ByteArray) {
        databaseHelper = VaultDatabaseHelper.getInstance(context, dbKey)
    }
}
