package local.atomicpass.crypto

import kotlin.math.log2

/**
 * Bandas cualitativas de fortaleza derivadas de bits de entropía estimados.
 *
 * Los umbrales son heurísticos y didácticos: el objetivo es orientar al
 * usuario, no certificar resistencia frente a un atacante concreto.
 */
enum class Strength {
    VERY_WEAK,
    WEAK,
    REASONABLE,
    STRONG,
    EXCELLENT
}

/**
 * Estimador de entropía para el generador.
 *
 * - Para contraseñas generadas: longitud × log2(tamaño del alfabeto real
 *   usado). Es una estimación directa de cómo se generó el valor.
 * - Para frases: palabras × log2(tamaño de la lista) más el dígito final si
 *   se activa. La capitalización y el separador son conocidos y no cuentan.
 * - Para cadenas arbitrarias (escritas a mano): heurística de pool de
 *   caracteres; siempre se presenta al usuario como estimación, nunca como
 *   medición exacta.
 *
 * No se implementa criptografía propia: solo aritmética de logaritmos.
 */
object StrengthEstimator {

    /** Pool asignado a caracteres no alfanuméricos en la heurística. */
    private const val OTHER_POOL = 33 // ASCII imprimible − alfanuméricos

    /**
     * Entropía estimada de una contraseña generada con [options].
     */
    fun passwordBits(options: PasswordOptions): Double {
        val size = PasswordGenerator.classesOf(options).sumOf { it.size }
        return if (size <= 1) 0.0 else options.length * log2(size.toDouble())
    }

    /**
     * Entropía estimada de una frase generada con [wordCount] palabras de una
     * lista de [wordlistSize] entradas y dígito final según [appendNumber].
     */
    fun passphraseBits(wordCount: Int, wordlistSize: Int, appendNumber: Boolean): Double {
        require(wordlistSize > 1) { "Lista de palabras demasiado pequeña" }
        var bits = wordCount * log2(wordlistSize.toDouble())
        if (appendNumber) {
            bits += log2(10.0)
        }
        return bits
    }

    /**
     * Estimación grosera para una cadena arbitraria, por tipo de carácter
     * presente. Una cadena vacía o sin clases cuenta como 0 bits.
     */
    fun estimateBits(value: String): Double {
        if (value.isEmpty()) return 0.0

        var pool = 0
        if (value.any { it in 'a'..'z' }) pool += 26
        if (value.any { it in 'A'..'Z' }) pool += 26
        if (value.any { it.isDigit() }) pool += 10
        if (value.any { !it.isLetterOrDigit() }) pool += OTHER_POOL

        return if (pool == 0) 0.0 else value.length * log2(pool.toDouble())
    }

    /**
     * Banda cualitativa para [bits] de entropía.
     * Umbrales: <30 muy débil, <55 débil, <75 razonable, <100 fuerte.
     */
    fun strengthOf(bits: Double): Strength {
        return when {
            bits < 30 -> Strength.VERY_WEAK
            bits < 55 -> Strength.WEAK
            bits < 75 -> Strength.REASONABLE
            bits < 100 -> Strength.STRONG
            else -> Strength.EXCELLENT
        }
    }
}
