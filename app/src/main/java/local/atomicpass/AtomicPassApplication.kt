package local.atomicpass

import android.app.Application

/**
 * Clase Application de Atomic Pass.
 *
 * Carga la librería nativa de SQLCipher al iniciar el proceso. Esta carga es
 * obligatoria antes de usar cualquier base de datos cifrada con SQLCipher.
 */
class AtomicPassApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("sqlcipher")
    }
}
