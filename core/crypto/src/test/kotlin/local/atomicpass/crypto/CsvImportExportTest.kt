package local.atomicpass.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Pruebas de importación y exportación CSV.
 *
 * Todas las muestras usan datos ficticios con los formatos reales
 * documentados por cada gestor.
 */
class CsvImportExportTest {

    private val bitwardenCsv = """
        folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp
        Trabajo,1,login,Twitter de prueba,,,0,twitter.ejemplo,usuario@correo.ejemplo,clave123,JBSWY3DPEHPK3PXP
        ,,login,Banco de prueba,"PIN: 1234",,0,https://banco.ejemplo/login,john,clave456,
        ,,note,Nota segura,"Esta es una nota de prueba.",,,,,
        ,,card,Tarjeta omitida,,,,,,,
        ,,login,,,,,,usuario-sin-titulo,,
        ,,login,Con TOTP roto,,,,,,,semillainvalida!
    """.trimIndent().replace("\n", "\r\n")

    private val protonCsv = """
        name,url,username,password,note,totp,folder,extra_fields
        Servicio A,https://a.ejemplo,usuario-a,clave-a,"nota de prueba",otpauth://totp/Prueba:yo?secret=JBSWY3DPEHPK3PXP&issuer=Prueba,Personal,k=v
        Servicio B,https://b.ejemplo,usuario-b,clave-b,,,,
    """.trimIndent()

    private val gpmCsv = """
        name,url,username,password,note
        Sitio uno,https://uno.ejemplo,pepe,clave-uno,nota uno
        Sitio dos,https://dos.ejemplo,ana,clave-dos,
    """.trimIndent()

    private val genericCsv = """
        title,website,user,pass,notes,otp,group
        Genérico,https://generico.ejemplo,usuario,clave-gen,,JBSWY3DPEHPK3PXP,Personal
    """.trimIndent()

    // -------------------------------------------------------------------
    // Importación: detección de formato
    // -------------------------------------------------------------------

    @Test
    fun `detecta Bitwarden y importa logins notas y favoritos`() {
        val data = CsvImporter.parse(bitwardenCsv.toByteArray(Charsets.UTF_8))

        assertEquals(CsvImportFormat.BITWARDEN, data.format)
        // Twitter, Banco, Nota y "Con TOTP roto" fallan → 3 válidas
        val titles = data.rows.map { it.title }
        assertTrue("Twitter de prueba" in titles)
        assertTrue("Banco de prueba" in titles)
        assertTrue("Nota segura" in titles)

        val twitter = data.rows.first { it.title == "Twitter de prueba" }
        assertTrue(twitter.favorite)
        assertEquals("Trabajo", twitter.folderName)
        assertEquals("clave123", twitter.password)
        assertNotNull(twitter.totp)
        assertEquals("JBSWY3DPEHPK3PXP", twitter.totp!!.secretBase32)

        // "card", fila sin título y TOTP inválido son errores visibles.
        assertEquals(3, data.errors.size)
    }

    @Test
    fun `detecta Proton Pass e importar totp como uri`() {
        val data = CsvImporter.parse(protonCsv.toByteArray(Charsets.UTF_8))

        assertEquals(CsvImportFormat.PROTON_PASS, data.format)
        assertEquals(2, data.rows.size)
        val a = data.rows.first { it.title == "Servicio A" }
        assertNotNull(a.totp)
        assertEquals(30, a.totp!!.periodSeconds)
        assertEquals("Personal", a.folderName)
        assertTrue(a.warnings.isNotEmpty()) // extra_fields omitidos
        assertNull(data.rows.first { it.title == "Servicio B" }.totp)
    }

    @Test
    fun `detecta Google Password Manager`() {
        val data = CsvImporter.parse(gpmCsv.toByteArray(Charsets.UTF_8))

        assertEquals(CsvImportFormat.GOOGLE_PASSWORD_MANAGER, data.format)
        assertEquals(2, data.rows.size)
        assertEquals("pepe", data.rows[0].username)
        assertEquals("clave-uno", data.rows[0].password)
        assertEquals("nota uno", data.rows[0].notes)
    }

    @Test
    fun `detecta CSV genérico con aliases`() {
        val data = CsvImporter.parse(genericCsv.toByteArray(Charsets.UTF_8))

        assertEquals(CsvImportFormat.GENERIC, data.format)
        assertEquals(1, data.rows.size)
        val row = data.rows[0]
        assertEquals("https://generico.ejemplo", row.url)
        assertEquals("usuario", row.username)
        assertEquals("clave-gen", row.password)
        assertEquals("Personal", row.folderName)
        assertNotNull(row.totp)
    }

    @Test
    fun `formato no reconocido se rechaza`() {
        val csv = "columna-rara,otra\nvalor1,valor2"
        assertThrows(IllegalArgumentException::class.java) {
            CsvImporter.parse(csv.toByteArray(Charsets.UTF_8))
        }
    }

    @Test
    fun `archivo vacío se rechaza`() {
        assertThrows(IllegalArgumentException::class.java) {
            CsvImporter.parse(ByteArray(0))
        }
    }

    // -------------------------------------------------------------------
    // Importación: validación por fila
    // -------------------------------------------------------------------

    @Test
    fun `totp uri inválido produce error de fila`() {
        val csv = """
            name,url,username,password,note,totp
            Servicio,https://a.ejemplo,u,clave,,otpauth://totp/x?secret=INVALIDO!!
        """.trimIndent()

        val data = CsvImporter.parse(csv.toByteArray(Charsets.UTF_8))

        assertTrue(data.rows.isEmpty())
        assertEquals(1, data.errors.size)
        assertTrue(data.errors[0].reason.contains("TOTP"))
    }

    @Test
    fun `filas totalmente vacías se ignoran sin error`() {
        val csv = "name,url,username,password,note\nSitio,https://a.ejemplo,u,clave,\n,,,\n"

        val data = CsvImporter.parse(csv.toByteArray(Charsets.UTF_8))

        assertEquals(1, data.rows.size)
        assertTrue(data.errors.isEmpty())
    }

    @Test
    fun `csv con BOM se acepta`() {
        val bom = "\uFEFF" + gpmCsv
        val data = CsvImporter.parse(bom.toByteArray(Charsets.UTF_8))
        assertEquals(CsvImportFormat.GOOGLE_PASSWORD_MANAGER, data.format)
        assertEquals(2, data.rows.size)
    }

    // -------------------------------------------------------------------
    // Exportación
    // -------------------------------------------------------------------

    private fun sampleExportRows() = listOf(
        CsvExportRow(
            folderName = "Trabajo",
            favorite = true,
            title = "Twitter de prueba",
            url = "https://twitter.ejemplo",
            username = "usuario@correo.ejemplo",
            password = "clave123",
            totp = TotpPayload(secretBase32 = "JBSWY3DPEHPK3PXP")
        ),
        CsvExportRow(
            title = "Nota segura",
            notes = "Esta es una nota de prueba."
        ),
        CsvExportRow(
            title = "Con fórmula",
            username = "=1+1",
            password = "-2+3"
        )
    )

    @Test
    fun `exportación usa esquema Bitwarden y neutraliza fórmulas`() {
        val csv = CsvExporter.export(sampleExportRows())

        assertTrue(csv.startsWith("folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp"))
        assertTrue(csv.contains("'=1+1"))
        assertTrue(csv.contains("'-2+3"))
        assertTrue(csv.contains(",note,Nota segura"))
        assertTrue(csv.contains(",login,Twitter de prueba"))
        // El TOTP viaja como URI con la semilla.
        assertTrue(csv.contains("otpauth://totp/Twitter%20de%20prueba?secret=JBSWY3DPEHPK3PXP"))
    }

    @Test
    fun `exportación e importación son de ida y vuelta`() {
        val rows = sampleExportRows()
        val csv = CsvExporter.export(rows)

        val data = CsvImporter.parse(csv.toByteArray(Charsets.UTF_8))
        assertEquals(CsvImportFormat.BITWARDEN, data.format)
        assertTrue(data.errors.isEmpty())
        assertEquals(rows.size, data.rows.size)

        for ((original, parsed) in rows.zip(data.rows)) {
            assertEquals(original.title, parsed.title)
            assertEquals(original.username.orEmpty(), parsed.username.orEmpty())
            assertEquals(original.password.orEmpty(), parsed.password.orEmpty())
            assertEquals(original.notes.orEmpty(), parsed.notes.orEmpty())
            assertEquals(original.folderName, parsed.folderName)
            assertEquals(original.favorite, parsed.favorite)
            if (original.totp != null) {
                assertNotNull(parsed.totp)
                assertEquals(original.totp!!.secretBase32, parsed.totp!!.secretBase32)
            }
        }
    }

    @Test
    fun `exportación respeta comillas y saltos de línea`() {
        val csv = CsvExporter.export(
            listOf(
                CsvExportRow(title = "Con \"comillas\"", notes = "línea1\nlínea2")
            )
        )

        val data = CsvImporter.parse(csv.toByteArray(Charsets.UTF_8))
        assertEquals(1, data.rows.size)
        assertEquals("Con \"comillas\"", data.rows[0].title)
        assertEquals("línea1\nlínea2", data.rows[0].notes)
    }
}
