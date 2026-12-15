package local.atomicpass.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class Base32Test {

    private fun ascii(value: String) = value.toByteArray(Charsets.US_ASCII)

    /**
     * Vectores RFC 4648 (sección 10). encode() no añade relleno; los
     * vectores con relleno se validan por decodificación.
     */
    @Test
    fun encodesRfc4648Vectors() {
        assertEquals("", Base32.encode(ascii("")))
        assertEquals("MY", Base32.encode(ascii("f")))
        assertEquals("MZXQ", Base32.encode(ascii("fo")))
        assertEquals("MZXW6", Base32.encode(ascii("foo")))
        assertEquals("MZXW6YQ", Base32.encode(ascii("foob")))
        assertEquals("MZXW6YTB", Base32.encode(ascii("fooba")))
        assertEquals("MZXW6YTBOI", Base32.encode(ascii("foobar")))
    }

    @Test
    fun decodesRfc4648VectorsWithPadding() {
        assertEquals("f", String(Base32.decode("MY======"), Charsets.US_ASCII))
        assertEquals("fo", String(Base32.decode("MZXQ===="), Charsets.US_ASCII))
        assertEquals("foo", String(Base32.decode("MZXW6==="), Charsets.US_ASCII))
        assertEquals("foob", String(Base32.decode("MZXW6YQ="), Charsets.US_ASCII))
        assertEquals("fooba", String(Base32.decode("MZXW6YTB"), Charsets.US_ASCII))
        assertEquals("foobar", String(Base32.decode("MZXW6YTBOI======"), Charsets.US_ASCII))
    }

    @Test
    fun roundTripArbitraryBytes() {
        for (size in 1..40) {
            val bytes = ByteArray(size) { it.toByte() }
            val encoded = Base32.encode(bytes)
            assertArrayEquals(bytes, Base32.decode(encoded))
        }
    }

    @Test
    fun acceptsVisualSeparators() {
        val bytes = ascii("foobar")
        assertArrayEquals(bytes, Base32.decode("MZXW6 YTB OI"))
        assertArrayEquals(bytes, Base32.decode("MZXW6-YTB-OI"))
    }

    /**
     * Decisión: se acepta minúsculas normalizando a mayúsculas antes de
     * validar, para tolerar semillas pegadas desde otros gestores.
     */
    @Test
    fun acceptsLowercaseByNormalization() {
        assertEquals(
            "foobar",
            String(Base32.decode("mzxw6ytboi"), Charsets.US_ASCII)
        )
    }

    @Test
    fun rejectsInvalidCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            Base32.decode("MZXW6YTBO1") // '1' no pertenece al alfabeto
        }
    }

    @Test
    fun rejectsInvalidPaddingPosition() {
        assertThrows(IllegalArgumentException::class.java) {
            Base32.decode("MZXW=6YTBOI")
        }
    }

    @Test
    fun rejectsImpossibleLength() {
        assertThrows(IllegalArgumentException::class.java) {
            Base32.decode("M") // 1 carácter: longitud imposible
        }
    }
}
