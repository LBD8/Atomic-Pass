package local.atomicpass.crypto

// Esta prueba se mantuvo como documentación del objetivo Argon2id.
// Actualmente la derivación de claves usa PBKDF2WithHmacSHA256 (ver KdfTest).
// Cuando se resuelva la API de Bouncy Castle 1.87, se migrará a Argon2id.
import org.junit.Test

class Argon2idTest {

    @Test
    fun argon2idIsDocumentedGoal() {
        // Prueba de marcador: el objetivo es Argon2id.
        // Mientras tanto, KdfTest cubre PBKDF2WithHmacSHA256.
    }
}
