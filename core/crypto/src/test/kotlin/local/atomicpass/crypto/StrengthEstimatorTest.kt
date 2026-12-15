package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Test

class StrengthEstimatorTest {

    @Test
    fun `passwordBits coincide con la formula longitud * log2(pool)`() {
        val opts = PasswordOptions(length = 16)
        val bits = StrengthEstimator.passwordBits(opts)
        val pool = PasswordGenerator.classesOf(opts).sumOf { it.size }
        val expected = 16.0 * kotlin.math.log2(pool.toDouble())
        assertEquals(expected, bits, 1e-10)
    }

    @Test
    fun `passphraseBits cuenta palabras y digito`() {
        val bits = StrengthEstimator.passphraseBits(5, 7776, true)
        val expected = 5.0 * kotlin.math.log2(7776.0) + kotlin.math.log2(10.0)
        assertEquals(expected, bits, 1e-10)
    }

    @Test
    fun `estimateBits detecta clases presentes`() {
        // solo minúsculas
        assertEquals(10.0 * kotlin.math.log2(26.0), StrengthEstimator.estimateBits("abcdefghij"), 1e-10)
        // minúsculas + dígitos
        assertEquals(10.0 * kotlin.math.log2(36.0), StrengthEstimator.estimateBits("abc123def4"), 1e-10)
        // todas las clases
        assertEquals(
            10.0 * kotlin.math.log2((26 + 26 + 10 + 33).toDouble()),
            StrengthEstimator.estimateBits("aB1!aB1!aB"), 1e-10
        )
        // vacía
        assertEquals(0.0, StrengthEstimator.estimateBits(""), 1e-10)
    }

    @Test
    fun `strengthOf bandas correctas`() {
        assertEquals(Strength.VERY_WEAK, StrengthEstimator.strengthOf(29.0))
        assertEquals(Strength.WEAK, StrengthEstimator.strengthOf(30.0))
        assertEquals(Strength.WEAK, StrengthEstimator.strengthOf(54.0))
        assertEquals(Strength.REASONABLE, StrengthEstimator.strengthOf(55.0))
        assertEquals(Strength.REASONABLE, StrengthEstimator.strengthOf(74.0))
        assertEquals(Strength.STRONG, StrengthEstimator.strengthOf(75.0))
        assertEquals(Strength.STRONG, StrengthEstimator.strengthOf(99.0))
        assertEquals(Strength.EXCELLENT, StrengthEstimator.strengthOf(100.0))
        assertEquals(Strength.EXCELLENT, StrengthEstimator.strengthOf(150.0))
    }
}
