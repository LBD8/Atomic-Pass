package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del generador de contraseñas y frases de contraseña.
 *
 * La reproducibilidad solo existe aquí: las pruebas inyectan un PRNG
 * sembrado. En producción el generador usa SecureRandom sin semilla.
 */
class PasswordGeneratorTest {

    private val ambiguous = setOf('I', 'l', '1', 'O', '0', 'o')

    // ------------------------------------------------------------------
    // Contraseñas: reproducibilidad controlada
    // ------------------------------------------------------------------

    @Test
    fun `misma semilla produce la misma secuencia`() {
        val options = PasswordOptions(length = 16)
        val first = PasswordGenerator(java.util.Random(42L)).generatePassword(options)
        val second = PasswordGenerator(java.util.Random(42L)).generatePassword(options)
        assertEquals(first, second)
    }

    @Test
    fun `semillas distintas producen valores distintos`() {
        val options = PasswordOptions(length = 16)
        val first = PasswordGenerator(java.util.Random(1L)).generatePassword(options)
        val second = PasswordGenerator(java.util.Random(2L)).generatePassword(options)
        assertFalse(first == second)
    }

    // ------------------------------------------------------------------
    // Contraseñas: longitud y contenido
    // ------------------------------------------------------------------

    @Test
    fun `respeta la longitud pedida en los extremos`() {
        val generator = PasswordGenerator(java.util.Random(7L))
        for (length in intArrayOf(
            PasswordGenerator.MIN_LENGTH,
            16,
            PasswordGenerator.MAX_LENGTH
        )) {
            val value = generator.generatePassword(PasswordOptions(length = length))
            assertEquals(length, value.length)
        }
    }

    @Test
    fun `solo usa caracteres del alfabeto activado`() {
        val generator = PasswordGenerator(java.util.Random(9L))
        val options = PasswordOptions(
            length = 32,
            lowercase = true,
            uppercase = false,
            digits = true,
            symbols = false
        )
        val allowed = (PasswordGenerator.LOWERCASE + PasswordGenerator.DIGITS).toSet()
        repeat(200) {
            val value = generator.generatePassword(options)
            assertTrue(value.all { it in allowed })
        }
    }

    @Test
    fun `cada clase activada aparece al menos una vez`() {
        val generator = PasswordGenerator(java.util.Random(11L))
        val options = PasswordOptions(length = 12)
        val lower = PasswordGenerator.LOWERCASE.toSet()
        val upper = PasswordGenerator.UPPERCASE.toSet()
        val digits = PasswordGenerator.DIGITS.toSet()
        val symbols = PasswordGenerator.SYMBOLS.toSet()
        repeat(500) {
            val value = generator.generatePassword(options)
            assertTrue("sin minúscula: $value", value.any { it in lower })
            assertTrue("sin mayúscula: $value", value.any { it in upper })
            assertTrue("sin dígito: $value", value.any { it in digits })
            assertTrue("sin símbolo: $value", value.any { it in symbols })
        }
    }

    @Test
    fun `evitar ambiguos excluye l1IO0o`() {
        val generator = PasswordGenerator(java.util.Random(13L))
        val options = PasswordOptions(length = 64, avoidAmbiguous = true)
        repeat(200) {
            val value = generator.generatePassword(options)
            assertFalse(value.any { it in ambiguous })
        }
    }

    @Test
    fun `sin clases activadas se rechaza`() {
        val generator = PasswordGenerator(java.util.Random(17L))
        val options = PasswordOptions(
            length = 16,
            lowercase = false,
            uppercase = false,
            digits = false,
            symbols = false
        )
        try {
            generator.generatePassword(options)
            throw AssertionError("Se esperaba IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Comportamiento esperado.
        }
    }

    @Test
    fun `longitud fuera de rango se rechaza`() {
        try {
            PasswordOptions(length = PasswordGenerator.MIN_LENGTH - 1)
            throw AssertionError("Se esperaba IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Comportamiento esperado.
        }
        try {
            PasswordOptions(length = PasswordGenerator.MAX_LENGTH + 1)
            throw AssertionError("Se esperaba IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Comportamiento esperado.
        }
    }

    // ------------------------------------------------------------------
    // Contraseñas: ausencia de sesgo grueso
    // ------------------------------------------------------------------

    /**
     * Con 4000 contraseñas de 64 caracteres minúsculos (256 000 muestras
     * sobre 26 símbolos), cada símbolo debe aparecer cerca de su valor
     * esperado. `Random.nextInt(bound)` de la plataforma ya es uniforme; esta
     * prueba vigila regresiones en el uso que hacemos de él.
     */
    @Test
    fun `distribucion de caracteres sin sesgo grueso`() {
        val generator = PasswordGenerator(java.util.Random(2026L))
        val options = PasswordOptions(
            length = 64,
            lowercase = true,
            uppercase = false,
            digits = false,
            symbols = false
        )
        val counts = HashMap<Char, Int>(26)
        repeat(4000) {
            generator.generatePassword(options).forEach { c ->
                counts[c] = (counts[c] ?: 0) + 1
            }
        }

        assertEquals("deben salir los 26 símbolos", 26, counts.size)
        val expected = 4000.0 * 64 / 26
        val tolerance = expected * 0.10
        for (c in PasswordGenerator.LOWERCASE) {
            val observed = counts[c]!!.toDouble()
            assertTrue(
                "sesgo en '$c': $observed (esperado ~$expected)",
                kotlin.math.abs(observed - expected) <= tolerance
            )
        }
    }

    // ------------------------------------------------------------------
    // Frases de contraseña
    // ------------------------------------------------------------------

    private val sampleWords = listOf(
        "abacus", "abdomen", " cranial ".trim(), "bicicleta", "dardo",
        "efimero", "gato", "halcon", "isolado", "jardin"
    )

    @Test
    fun `frase usa el numero de palabras pedido y la lista dada`() {
        val generator = PasswordGenerator(java.util.Random(23L))
        val options = PassphraseOptions(wordCount = 5, separator = "-", capitalizeWords = false)
        repeat(100) {
            val phrase = generator.generatePassphrase(options, sampleWords)
            val words = phrase.split("-")
            assertEquals(5, words.size)
            assertTrue(words.all { it in sampleWords })
        }
    }

    @Test
    fun `frase con separador vacio concatena palabras`() {
        val generator = PasswordGenerator(java.util.Random(29L))
        val options = PassphraseOptions(wordCount = 4, separator = "")
        val phrase = generator.generatePassphrase(options, sampleWords)
        assertEquals(4, phrase.length / sampleWords.first().length) // palabras iguales de largo
        assertFalse(phrase.contains('-'))
    }

    @Test
    fun `frase capitalizada empieza cada palabra por mayuscula`() {
        val generator = PasswordGenerator(java.util.Random(31L))
        val options = PassphraseOptions(wordCount = 4, separator = ".", capitalizeWords = true)
        val phrase = generator.generatePassphrase(options, sampleWords)
        phrase.split(".").forEach { word ->
            assertTrue(word.first().isUpperCase())
            assertEquals(word.lowercase(), word.first().lowercaseChar() + word.drop(1))
        }
    }

    @Test
    fun `frase sin capitalizar mantiene minusculas`() {
        val generator = PasswordGenerator(java.util.Random(37L))
        val options = PassphraseOptions(wordCount = 3, capitalizeWords = false)
        val phrase = generator.generatePassphrase(options, sampleWords)
        assertTrue(phrase.none { it.isUpperCase() })
    }

    @Test
    fun `frase con digito termina en un solo digito`() {
        val generator = PasswordGenerator(java.util.Random(41L))
        val options = PassphraseOptions(wordCount = 3, appendNumber = true)
        val phrase = generator.generatePassphrase(options, sampleWords)
        val last = phrase.last()
        assertTrue(last.isDigit())
        assertFalse(phrase.dropLast(1).lastOrNull()?.isDigit() == true)
    }

    @Test
    fun `numero de palabras fuera de rango se rechaza`() {
        try {
            PassphraseOptions(wordCount = PasswordGenerator.MIN_WORDS - 1)
            throw AssertionError("Se esperaba IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Comportamiento esperado.
        }
        try {
            PassphraseOptions(wordCount = PasswordGenerator.MAX_WORDS + 1)
            throw AssertionError("Se esperaba IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Comportamiento esperado.
        }
    }

    @Test
    fun `lista de palabras vacia se rechaza`() {
        val generator = PasswordGenerator(java.util.Random(43L))
        try {
            generator.generatePassphrase(PassphraseOptions(), emptyList())
            throw AssertionError("Se esperaba IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // Comportamiento esperado.
        }
    }

    // ------------------------------------------------------------------
    // Clases de caracteres
    // ------------------------------------------------------------------

    @Test
    fun `conjuntos de caracteres tienen el tamano esperado`() {
        assertEquals(26, PasswordGenerator.LOWERCASE.size)
        assertEquals(26, PasswordGenerator.UPPERCASE.size)
        assertEquals(10, PasswordGenerator.DIGITS.size)
        assertEquals(24, PasswordGenerator.SYMBOLS.size)
    }

    @Test
    fun `evitar ambiguos reduce los conjuntos correctamente`() {
        val options = PasswordOptions(
            length = 16,
            avoidAmbiguous = true
        )
        val classes = PasswordGenerator.classesOf(options)
        assertEquals(4, classes.size)
        assertTrue(classes.all { chars -> chars.none { it in ambiguous } })
        assertEquals(24 + 24 + 8 + 24, classes.sumOf { it.size })
    }
}
