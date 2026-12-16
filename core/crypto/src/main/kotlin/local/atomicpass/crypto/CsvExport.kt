package local.atomicpass.crypto

import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVPrinter

/**
 * Fila neutra de exportación CSV (sin dependencias del modelo de la app).
 */
data class CsvExportRow(
    val folderName: String? = null,
    val favorite: Boolean = false,
    val title: String,
    val notes: String? = null,
    val url: String? = null,
    val username: String? = null,
    val password: String? = null,
    val totp: TotpPayload? = null
)

/**
 * Exportador CSV de la bóveda.
 *
 * - El esquema de columnas es el de Bitwarden (folder,favorite,type,name,
 *   notes,fields,reprompt,login_uri,login_username,login_password,
 *   login_totp), de modo que el archivo se pueda importar también en
 *   otros gestores y reimportar en Atomic Pass.
 * - Los valores que empiezan por =,+,-,@, TAB o CR se prefijan con un
 *   apóstrofo (neutralización de fórmulas, OWASP CSV injection). El
 *   importador de Atomic Pass quita ese prefijo al reimportar.
 * - Los elementos sin contraseña ni TOTP pero con notas se exportan como
 *   tipo "note".
 *
 * El resultado es texto plano SIN cifrar: quien lo llame debe exigir
 * confirmación fuerte al usuario antes de escribirlo a disco.
 */
object CsvExporter {

    private val HEADER = arrayOf(
        "folder", "favorite", "type", "name", "notes", "fields",
        "reprompt", "login_uri", "login_username", "login_password", "login_totp"
    )

    fun export(rows: List<CsvExportRow>): String {
        val out = StringBuilder()
        CSVPrinter(out, CSVFormat.DEFAULT).use { printer ->
            printer.printRecord(*HEADER)
            for (row in rows) {
                val isNoteOnly = row.password.isNullOrBlank() && row.totp == null
                printer.printRecord(
                    *arrayOf(
                        neutralize(row.folderName.orEmpty()),
                        if (row.favorite) "1" else "",
                        if (isNoteOnly) "note" else "login",
                        neutralize(row.title),
                        neutralize(row.notes.orEmpty()),
                        "", // fields (sin campos personalizados en el modelo actual)
                        "0", // reprompt
                        neutralize(row.url.orEmpty()),
                        neutralize(row.username.orEmpty()),
                        neutralize(row.password.orEmpty()),
                        neutralize(row.totp?.let { totpUri(it, row.title) }.orEmpty())
                    )
                )
            }
        }
        return out.toString()
    }

    /**
     * Prefija con apóstrofo los valores que una hoja de cálculo podría
     * interpretar como fórmula.
     */
    private fun neutralize(value: String): String {
        if (value.isEmpty()) return value
        val first = value[0]
        return if (first == '=' || first == '+' || first == '-' || first == '@' ||
            first == '\t' || first == '\r'
        ) {
            "'$value"
        } else {
            value
        }
    }

    /**
     * URI otpauth:// con los parámetros no por defecto explícitos, para no
     * perder algoritmo, dígitos ni periodo al reimportar.
     */
    private fun totpUri(totp: TotpPayload, title: String): String {
        val sb = StringBuilder("otpauth://totp/")
        // URLEncoder usa '+' para espacio; en URIs otpauth se espera %20.
        sb.append(java.net.URLEncoder.encode(title, "UTF-8").replace("+", "%20"))
        val params = ArrayList<String>()
        params.add("secret=" + java.net.URLEncoder.encode(totp.secretBase32, "UTF-8"))
        if (totp.algorithm != "SHA1") params.add("algorithm=" + totp.algorithm)
        if (totp.digits != 6) params.add("digits=" + totp.digits)
        if (totp.periodSeconds != 30) params.add("period=" + totp.periodSeconds)
        sb.append('?').append(params.joinToString("&"))
        return sb.toString()
    }
}
