package local.atomicpass.crypto

/**
 * Listas de palabras para frases de contraseña.
 *
 * La lista incorporada es la **EFF Large Wordlist** (7776 palabras, 12,92 bits
 * de entropía por palabra), obra de la Electronic Frontier Foundation y
 * publicada bajo licencia CC BY 3.0 US:
 * https://www.eff.org/es/dice
 *
 * El archivo se empaqueta con la app (sin descargas ni red) y se carga desde
 * el classpath. Las palabras van en minúsculas; cuatro entradas contienen un
 * guion interno (p. ej. "t-shirt").
 */
object Wordlist {

    private const val RESOURCE_PATH = "/local/atomicpass/crypto/eff_large_wordlist.txt"

    private const val EXPECTED_WORDS = 7776

    @Volatile
    private var cached: List<String>? = null

    /**
     * Devuelve la lista EFF grande, cargada una sola vez y validada.
     * Lanza [IllegalStateException] si el recurso falta o está alterado.
     */
    fun effLarge(): List<String> {
        return cached ?: synchronized(this) {
            cached ?: load().also { cached = it }
        }
    }

    private fun load(): List<String> {
        val stream = Wordlist::class.java.getResourceAsStream(RESOURCE_PATH)
            ?: throw IllegalStateException("Lista de palabras no encontrada: $RESOURCE_PATH")

        val words = stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() }.map { line ->
                val tokens = line.trim().split(Regex("\\s+"))
                if (tokens.size != 2) {
                    throw IllegalStateException("Formato de lista inválido: ${tokens.size} columnas")
                }
                val word = tokens[1]
                if (!word.matches(Regex("[a-z-]+"))) {
                    throw IllegalStateException("Palabra con formato inesperado en la lista")
                }
                word
            }.toList()
        }

        if (words.size != EXPECTED_WORDS) {
            throw IllegalStateException(
                "Lista incompleta: ${words.size} palabras (se esperaban $EXPECTED_WORDS)"
            )
        }
        if (words.distinct().size != words.size) {
            throw IllegalStateException("La lista contiene palabras duplicadas")
        }
        return words
    }
}
