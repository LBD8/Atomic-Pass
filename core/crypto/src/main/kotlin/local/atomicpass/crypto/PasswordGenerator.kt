package local.atomicpass.crypto

import java.security.SecureRandom
import java.util.Random

/**
 * Opciones de generación de contraseñas.
 *
 * @param length longitud deseada, entre [PasswordGenerator.MIN_LENGTH] y
 *   [PasswordGenerator.MAX_LENGTH].
 * @param avoidAmbiguous excluye caracteres que se confunden a simple vista
 *   (l, 1, I, O, 0, o) para facilitar la lectura manual.
 */
data class PasswordOptions(
    val length: Int = 16,
    val lowercase: Boolean = true,
    val uppercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val avoidAmbiguous: Boolean = false
) {
    init {
        require(length in PasswordGenerator.MIN_LENGTH..PasswordGenerator.MAX_LENGTH) {
            "Longitud fuera de rango: $length"
        }
    }
}

/**
 * Opciones de generación de frases de contraseña.
 *
 * La capitalización y el separador son transformaciones deterministas y
 * conocidas por un atacante: no añaden entropía (la entropía proviene de la
 * elección aleatoria de palabras de la lista).
 *
 * @param wordCount número de palabras, entre [PasswordGenerator.MIN_WORDS] y
 *   [PasswordGenerator.MAX_WORDS].
 * @param separator texto entre palabras (puede ser vacío).
 * @param capitalizeWords pone la primera letra de cada palabra en mayúscula.
 * @param appendNumber añade un dígito aleatorio al final (log2(10) bits).
 */
data class PassphraseOptions(
    val wordCount: Int = 5,
    val separator: String = "-",
    val capitalizeWords: Boolean = true,
    val appendNumber: Boolean = false
) {
    init {
        require(wordCount in PasswordGenerator.MIN_WORDS..PasswordGenerator.MAX_WORDS) {
            "Número de palabras fuera de rango: $wordCount"
        }
    }
}

/**
 * Generador de contraseñas y frases de contraseña con aleatoriedad del
 * sistema ([SecureRandom] por defecto).
 *
 * Reglas de la fase:
 * - No se implementa criptografía propia: la única fuente de aleatoriedad es
 *   el [Random] inyectado (en producción, `SecureRandom`).
 * - Selección uniforme: `Random.nextInt(bound)` de la plataforma ya usa
 *   rechazo interno, sin sesgo por módulo.
 * - Cada clase de caracteres activada aporta al menos un carácter: se elige
 *   uno por clase, se rellena el resto con el alfabeto unión y se baraja con
 *   Fisher–Yates, de modo que la posición de los garantizados es aleatoria.
 * - La reproducibilidad solo existe en pruebas, inyectando un PRNG sembrado.
 */
class PasswordGenerator(private val random: Random = SecureRandom()) {

    /**
     * Genera una contraseña según [options].
     *
     * @throws IllegalArgumentException si no hay ninguna clase activada.
     */
    fun generatePassword(options: PasswordOptions): String {
        val classes = classesOf(options)
        require(classes.isNotEmpty()) {
            "Debe activarse al menos un tipo de carácter"
        }

        val union = classes.flatten()
        val chars = CharArray(options.length)

        // Un carácter garantizado de cada clase activada.
        classes.forEachIndexed { index, charsOfClass ->
            chars[index] = charsOfClass[random.nextInt(charsOfClass.size)]
        }
        // Resto desde el alfabeto unión.
        for (i in classes.size until options.length) {
            chars[i] = union[random.nextInt(union.size)]
        }

        shuffle(chars)
        return String(chars)
    }

    /**
     * Genera una frase de contraseña a partir de [words] (lista no vacía)
     * según [options].
     */
    fun generatePassphrase(options: PassphraseOptions, words: List<String>): String {
        require(words.isNotEmpty()) { "La lista de palabras no puede estar vacía" }

        val builder = StringBuilder()
        repeat(options.wordCount) { index ->
            val word = words[random.nextInt(words.size)]
            builder.append(
                if (options.capitalizeWords) {
                    word.replaceFirstChar { it.uppercaseChar() }
                } else {
                    word
                }
            )
            if (index < options.wordCount - 1 && options.separator.isNotEmpty()) {
                builder.append(options.separator)
            }
        }
        if (options.appendNumber) {
            builder.append('0' + random.nextInt(10))
        }
        return builder.toString()
    }

    /** Barajado Fisher–Yates con la fuente de aleatoriedad inyectada. */
    private fun shuffle(chars: CharArray) {
        for (i in chars.size - 1 downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
    }

    companion object {

        const val MIN_LENGTH = 8
        const val MAX_LENGTH = 64
        const val MIN_WORDS = 3
        const val MAX_WORDS = 10

        /** Caracteres que se confunden a simple vista en muchas fuentes. */
        private const val AMBIGUOUS = "Il1O0o"

        val LOWERCASE: List<Char> = "abcdefghijklmnopqrstuvwxyz".toList()
        val UPPERCASE: List<Char> = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".toList()
        val DIGITS: List<Char> = "0123456789".toList()

        /** 24 símbolos comunes, sin comillas ni espacio para evitar errores de pegado. */
        val SYMBOLS: List<Char> = "!@#$%^&*()-_=+[]{};:,.?/".toList()

        /** Clases activadas por [options], con ambigüos excluidos si procede. */
        fun classesOf(options: PasswordOptions): List<List<Char>> {
            fun take(enabled: Boolean, base: List<Char>): List<Char> =
                if (!enabled) {
                    emptyList()
                } else if (options.avoidAmbiguous) {
                    base.filter { it !in AMBIGUOUS }
                } else {
                    base
                }

            return listOf(
                take(options.lowercase, LOWERCASE),
                take(options.uppercase, UPPERCASE),
                take(options.digits, DIGITS),
                take(options.symbols, SYMBOLS)
            ).filter { it.isNotEmpty() }
        }
    }
}
