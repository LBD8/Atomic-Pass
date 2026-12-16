package local.atomicpass.crypto

import org.apache.commons.csv.CSVFormat
import org.apache.commons.csv.CSVParser
import java.io.IOException
import java.io.StringReader

/**
 * Fila válida de un CSV de importación, ya normalizada.
 */
data class CsvImportRow(
    /** Número de fila del archivo (1-based, sin contar la cabecera). */
    val rowIndex: Int,
    val title: String,
    val url: String?,
    val username: String?,
    val password: String?,
    val notes: String?,
    val folderName: String?,
    val favorite: Boolean,
    /** TOTP ya validado, o null si la fila no tiene. */
    val totp: TotpPayload?,
    /** Avisos no bloqueantes (p. ej., campos personalizados omitidos). */
    val warnings: List<String>
)

/**
 * Error de una fila concreta: se muestra en la vista previa y la fila no
 * se importa (nunca se guardan datos a medias).
 */
data class CsvRowError(val rowIndex: Int, val reason: String)

enum class CsvImportFormat {
    BITWARDEN,
    PROTON_PASS,
    GOOGLE_PASSWORD_MANAGER,
    GENERIC
}

/**
 * Resultado del parseo de un CSV: filas válidas y errores por fila.
 */
data class CsvImportData(
    val format: CsvImportFormat,
    val rows: List<CsvImportRow>,
    val errors: List<CsvRowError>
)

/**
 * Importador de CSV desde otros gestores de contraseñas.
 *
 * Formatos reconocidos por cabecera (verificados en su documentación):
 * - Bitwarden: folder,favorite,type,name,notes,fields,reprompt,
 *   login_uri,login_username,login_password,login_totp
 * - Proton Pass: name,url,username,password,note,totp,folder,…
 * - Google Password Manager: name,url,username,password,note
 * - CSV genérico: cabeceras habituales (title/name, url/website,
 *   username/user, password, notes, totp/otp, folder/group).
 *
 * Cada fila se valida de forma independiente: una fila inválida se
 * informa en [CsvImportData.errors] y no se importa; el resto sí.
 * La importación final en la app es transaccional.
 */
object CsvImporter {

    private const val MAX_ROWS = 10_000

    private val titleColumns = setOf("name", "title")
    private val urlColumns = setOf(
        "url", "login_uri", "website", "web site", "uri", "domain", "hostname"
    )
    private val usernameColumns = setOf(
        "username", "login_username", "user name", "user", "email", "login"
    )
    private val passwordColumns = setOf("password", "login_password", "pass")
    private val notesColumns = setOf("note", "notes")
    private val totpColumns = setOf("totp", "otp", "login_totp", "authenticator")
    private val folderColumns = setOf("folder", "group", "grouping", "category", "collection")
    private val favoriteColumns = setOf("favorite", "fav")

    /**
     * Parsea un archivo CSV completo (UTF-8, con o sin BOM).
     *
     * Lanza [IllegalArgumentException] si el formato no se reconoce o el
     * CSV está malformado (comillas sin cerrar, etc.).
     */
    fun parse(bytes: ByteArray): CsvImportData {
        var text = bytes.toString(Charsets.UTF_8)
        // BOM UTF-8
        if (text.isNotEmpty() && text[0] == '\uFEFF') text = text.substring(1)
        require(text.isNotBlank()) { "El archivo está vacío" }

        val records = try {
            CSVParser(StringReader(text), CSVFormat.DEFAULT).use { parser ->
                parser.records
            }
        } catch (e: IOException) {
            throw IllegalArgumentException("CSV malformado", e)
        }
        require(records.isNotEmpty()) { "El CSV no tiene cabecera" }

        val header = records[0].map { normalizeCell(it) }
        val format = detectFormat(header)
        val columns = header.withIndex().associate { (i, name) -> name to i }

        val rows = ArrayList<CsvImportRow>()
        val errors = ArrayList<CsvRowError>()

        for (dataIndex in 1 until records.size) {
            if (rows.size + errors.size >= MAX_ROWS) {
                throw IllegalArgumentException("El archivo tiene demasiadas filas (máximo $MAX_ROWS)")
            }
            val record = records[dataIndex]
            fun cell(column: String?): String {
                val idx = column?.let { columns[it] } ?: return ""
                if (idx >= record.size()) return ""
                return unneutralize(normalizeCell(record.get(idx)))
            }

            val type = cell("type")
            if (format == CsvImportFormat.BITWARDEN &&
                type.isNotBlank() && type !in setOf("login", "note")
            ) {
                errors.add(
                    CsvRowError(
                        dataIndex,
                        "Tipo «$type» no soportado (solo logins y notas)"
                    )
                )
                continue
            }

            val title = cell(titleColumns.firstOrNull { it in columns })
            val url = cell(urlColumns.firstOrNull { it in columns }).ifBlank { null }
            val username = cell(usernameColumns.firstOrNull { it in columns }).ifBlank { null }
            val password = cell(passwordColumns.firstOrNull { it in columns }).ifBlank { null }
            val notes = cell(notesColumns.firstOrNull { it in columns }).ifBlank { null }
            val totpRaw = cell(totpColumns.firstOrNull { it in columns }).ifBlank { null }
            val folderName = cell(folderColumns.firstOrNull { it in columns }).ifBlank { null }
            val favoriteRaw = cell(favoriteColumns.firstOrNull { it in columns })

            val warnings = ArrayList<String>()
            if (format == CsvImportFormat.BITWARDEN && cell("fields").isNotBlank()) {
                warnings.add("Campos personalizados omitidos")
            }
            if (format == CsvImportFormat.PROTON_PASS && cell("extra_fields").isNotBlank()) {
                warnings.add("Campos extra omitidos")
            }

            // Fila totalmente vacía: se ignora sin error.
            if (title.isBlank() && url == null && username == null &&
                password == null && notes == null && totpRaw == null
            ) {
                continue
            }
            if (title.isBlank()) {
                errors.add(CsvRowError(dataIndex, "Fila sin título"))
                continue
            }

            // Una fila con TOTP inválido no se importa (datos completos o
            // nada): el error queda visible en la vista previa.
            var totp: TotpPayload? = null
            if (totpRaw != null) {
                totp = try {
                    parseTotpField(totpRaw)
                } catch (e: Exception) {
                    errors.add(CsvRowError(dataIndex, "TOTP inválido: ${e.message}"))
                    continue
                }
            }

            rows.add(
                CsvImportRow(
                    rowIndex = dataIndex,
                    title = title,
                    url = url,
                    username = username,
                    password = password,
                    notes = notes,
                    folderName = folderName,
                    favorite = favoriteRaw == "1" || favoriteRaw.equals("true", ignoreCase = true),
                    totp = totp,
                    warnings = warnings
                )
            )
        }

        return CsvImportData(format = format, rows = rows, errors = errors)
    }

    // -------------------------------------------------------------------
    // Internos
    // -------------------------------------------------------------------

    private fun normalizeCell(value: String): String {
        val trimmed = value.trim()
        return if (trimmed == "null") "" else trimmed
    }

    /**
     * Quita el prefijo de neutralización de fórmulas añadido por
     * [CsvExporter] (apóstrofo antes de =,+,-,@, TAB o CR) para que
     * reimportar un CSV propio devuelva los valores originales.
     */
    private fun unneutralize(value: String): String {
        if (value.length >= 2 && value[0] == '\'' &&
            value[1] in charArrayOf('=', '+', '-', '@', '\t', '\r')
        ) {
            return value.substring(1)
        }
        return value
    }

    /**
     * Convierte el valor TOTP de la fila (URI otpauth:// o semilla Base32
     * en claro) en [TotpPayload] validado.
     */
    private fun parseTotpField(raw: String): TotpPayload {
        if (raw.startsWith("otpauth://", ignoreCase = true)) {
            val parsed = OtpauthUri.parse(raw)
            return TotpPayload(
                secretBase32 = parsed.secretBase32,
                algorithm = parsed.algorithm.name,
                digits = parsed.digits,
                periodSeconds = parsed.periodSeconds
            )
        }
        val decoded = Base32.decode(raw)
        require(decoded.size >= 10) { "semilla demasiado corta" }
        return TotpPayload(
            secretBase32 = Base32.encode(decoded),
            algorithm = "SHA1",
            digits = 6,
            periodSeconds = 30
        )
    }

    /**
     * Detecta el formato por las cabeceras. Orden importante: Bitwarden
     * (login_*), luego Proton (totp/folder junto a url/note), luego
     * Google Password Manager (name,url,username,password,note), y por
     * último el genérico con aliases.
     */
    private fun detectFormat(header: List<String>): CsvImportFormat {
        val columns = header.toSet()
        if ("login_password" in columns || "login_totp" in columns) {
            return CsvImportFormat.BITWARDEN
        }
        if ("totp" in columns && urlColumns.any { it in columns }) {
            return CsvImportFormat.PROTON_PASS
        }
        if ("name" in columns && "url" in columns && "username" in columns &&
            "password" in columns && "note" in columns
        ) {
            return CsvImportFormat.GOOGLE_PASSWORD_MANAGER
        }
        val hasTitle = titleColumns.any { it in columns }
        val hasSecret = passwordColumns.any { it in columns } || usernameColumns.any { it in columns }
        if (hasTitle && hasSecret) {
            return CsvImportFormat.GENERIC
        }
        throw IllegalArgumentException(
            "Formato CSV no reconocido. Se admiten Bitwarden, Proton Pass, " +
                "Google Password Manager y CSV genérico con cabeceras habituales."
        )
    }
}
