package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordlistTest {

    @Test
    fun `carga la lista EFF completa y valida`() {
        val words = Wordlist.effLarge()
        assertEquals(7776, words.size)
        assertEquals(7776, words.distinct().size)
        // todas minúsculas o con guion interno
        assertTrue(words.all { it.matches(Regex("[a-z-]+")) })
        // primeras y últimas conocidas
        assertEquals("abacus", words.first())
        assertEquals("zoom", words.last())
    }

    @Test
    fun `las cuatro palabras con guion estan presentes`() {
        val words = Wordlist.effLarge()
        assertTrue("drop-down" in words)
        assertTrue("felt-tip" in words)
        assertTrue("t-shirt" in words)
        assertTrue("yo-yo" in words)
    }

    @Test
    fun `caché devuelve la misma instancia`() {
        val first = Wordlist.effLarge()
        val second = Wordlist.effLarge()
        assertEquals(first, second)
    }
}
