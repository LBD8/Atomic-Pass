package local.atomicpass.crypto

/**
 * Codificación Base32 estricta (RFC 4648, alfabeto A-Z y 2-7).
 *
 * Se usa para semillas TOTP. Acepta espacios y guiones como separadores
 * visuales y relleno '=' opcional al final; rechaza cualquier otro carácter.
 */
object Base32 {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /**
     * Decodifica [input] en Base32 estricto.
     *
     * Lanza [IllegalArgumentException] si la entrada contiene caracteres
     * inválidos, relleno mal colocado o una longitud imposible.
     */
    fun decode(input: String): ByteArray {
        val clean = input.trim()
            .replace(" ", "")
            .replace("-", "")
            .uppercase()

        require(clean.isNotEmpty()) { "Semilla vacía" }

        // El relleno '=' solo puede estar al final y solo hasta completar un bloque.
        val paddingStart = clean.indexOf('=')
        val data = if (paddingStart >= 0) {
            val padding = clean.substring(paddingStart)
            require(padding.all { it == '=' }) { "Relleno '=' mal colocado" }
            require((padding.length + paddingStart) % 8 == 0) { "Longitud de relleno inválida" }
            clean.substring(0, paddingStart)
        } else {
            clean
        }

        // Longitudes válidas sin relleno: 0,2,4,5,7 mod 8.
        val remainder = data.length % 8
        require(remainder != 1 && remainder != 3 && remainder != 6) {
            "Longitud Base32 inválida"
        }

        var bits = 0
        var value = 0
        val output = ArrayList<Byte>((data.length * 5) / 8)

        for (c in data) {
            val index = ALPHABET.indexOf(c)
            require(index >= 0) { "Carácter Base32 inválido: '$c'" }

            value = (value shl 5) or index
            bits += 5
            if (bits >= 8) {
                output.add(((value shr (bits - 8)) and 0xFF).toByte())
                bits -= 8
            }
        }

        return output.toByteArray()
    }

    /**
     * Codifica [bytes] en Base32 sin relleno, en mayúsculas.
     */
    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        val builder = StringBuilder((bytes.size * 8 + 4) / 5)
        var bits = 0
        var value = 0

        for (b in bytes) {
            value = (value shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                builder.append(ALPHABET[(value shr (bits - 5)) and 0x1F])
                bits -= 5
            }
        }
        if (bits > 0) {
            builder.append(ALPHABET[(value shl (5 - bits)) and 0x1F])
        }

        return builder.toString()
    }
}
