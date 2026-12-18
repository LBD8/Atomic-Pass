package local.atomicpass.domain.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de la coincidencia estricta del autocompletado (fase 8).
 * El objetivo de seguridad: nunca sugerir credenciales ante dominios
 * parecidos o paquetes no autorizados.
 */
class AutofillMatcherTest {

    // -------------------------------------------------------------------
    // Normalización de hosts
    // -------------------------------------------------------------------

    @Test
    fun `normalizacion de hosts`() {
        assertEquals("ejemplo.com", AutofillDomainMatcher.normalizeHost("ejemplo.com"))
        assertEquals("ejemplo.com", AutofillDomainMatcher.normalizeHost("WWW.Ejemplo.com"))
        assertEquals("ejemplo.com", AutofillDomainMatcher.normalizeHost("https://www.ejemplo.com/login"))
        assertEquals("ejemplo.com", AutofillDomainMatcher.normalizeHost("https://ejemplo.com:8443/x"))
        assertEquals("banco.ejemplo.com", AutofillDomainMatcher.normalizeHost("banco.ejemplo.com"))
        assertNull(AutofillDomainMatcher.normalizeHost(""))
        assertNull(AutofillDomainMatcher.normalizeHost(null))
    }

    // -------------------------------------------------------------------
    // Coincidencia de dominio
    // -------------------------------------------------------------------

    @Test
    fun `coincidencia exacta de dominio`() {
        assertTrue(
            AutofillDomainMatcher.matchesDomain("ejemplo.com", "https://ejemplo.com/login")
        )
        assertTrue(
            AutofillDomainMatcher.matchesDomain("https://www.ejemplo.com", "ejemplo.com")
        )
    }

    @Test
    fun `subdominio no autorizado se rechaza`() {
        // La decisión aprobada: subdominios solo si el usuario los autoriza
        // para esa entrada.
        assertFalse(
            AutofillDomainMatcher.matchesDomain("ejemplo.com", "portal.ejemplo.com")
        )
    }

    @Test
    fun `subdominio autorizado se acepta`() {
        assertTrue(
            AutofillDomainMatcher.matchesDomain("ejemplo.com", "portal.ejemplo.com", true)
        )
        // Nietos incluidos (es un subdominio transitivo).
        assertTrue(
            AutofillDomainMatcher.matchesDomain("ejemplo.com", "a.b.ejemplo.com", true)
        )
    }

    @Test
    fun `dominio parecido y suplantacion se rechazan`() {
        // Defensa anti-phishing: nada de sufijos parciales ni TLD distinto.
        assertFalse(AutofillDomainMatcher.matchesDomain("banco.com", "banco.com.evil.com"))
        assertFalse(AutofillDomainMatcher.matchesDomain("banco.com", "evbanco.com"))
        assertFalse(AutofillDomainMatcher.matchesDomain("banco.com", "banco.org"))
        assertFalse(AutofillDomainMatcher.matchesDomain("banco.com", "notbanco.com"))
    }

    @Test
    fun `entrada sin dominio nunca coincide por web`() {
        assertFalse(AutofillDomainMatcher.matchesDomain(null, "ejemplo.com"))
        assertFalse(AutofillDomainMatcher.matchesDomain("ejemplo.com", null))
    }

    // -------------------------------------------------------------------
    // Matcher completo
    // -------------------------------------------------------------------

    private fun candidate(
        id: String,
        domain: String?,
        subdomains: Boolean = false
    ) = AutofillCandidate(
        itemId = id,
        title = id,
        username = "usuario-$id",
        itemDomain = domain,
        isSubdomainAllowed = subdomains
    )

    @Test
    fun `navegador con dominio exacto sugiere el elemento`() {
        val request = AutofillRequest(
            callerPackage = "com.android.chrome",
            isKnownBrowser = true,
            webDomain = "ejemplo.com"
        )
        val result = AutofillMatcher.filter(
            request,
            listOf(candidate("a", "ejemplo.com"), candidate("b", "otro.com")),
            emptyList()
        )
        assertEquals(listOf("a"), result.map { it.itemId })
    }

    @Test
    fun `navegador sin dominio web detectado no sugiere nada`() {
        val request = AutofillRequest(
            callerPackage = "com.android.chrome",
            isKnownBrowser = true,
            webDomain = null
        )
        val result = AutofillMatcher.filter(
            request,
            listOf(candidate("a", "ejemplo.com")),
            emptyList()
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun `app nativa sin asociacion no sugiere nada`() {
        val request = AutofillRequest(
            callerPackage = "com.banco.app",
            isKnownBrowser = false,
            webDomain = null
        )
        val result = AutofillMatcher.filter(
            request,
            listOf(candidate("a", "banco.com")),
            emptyList()
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun `app nativa con asociacion confirmada sugiere el elemento`() {
        val request = AutofillRequest(
            callerPackage = "com.banco.app",
            isKnownBrowser = false,
            webDomain = null
        )
        val result = AutofillMatcher.filter(
            request,
            listOf(candidate("a", "banco.com")),
            listOf(AutofillNativeAssociation("a", "com.banco.app"))
        )
        assertEquals(listOf("a"), result.map { it.itemId })
    }

    @Test
    fun `asociacion de otro paquete no aplica`() {
        val request = AutofillRequest(
            callerPackage = "com.otro.app",
            isKnownBrowser = false,
            webDomain = null
        )
        val result = AutofillMatcher.filter(
            request,
            listOf(candidate("a", "banco.com")),
            listOf(AutofillNativeAssociation("a", "com.banco.app"))
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun `navegador no reconocido nunca sugiere`() {
        // Un llamador desconocido con dominio web no obtiene credenciales.
        val request = AutofillRequest(
            callerPackage = "com.app.desconocida",
            isKnownBrowser = false,
            webDomain = "ejemplo.com"
        )
        val result = AutofillMatcher.filter(
            request,
            listOf(candidate("a", "ejemplo.com")),
            emptyList()
        )
        assertTrue(result.isEmpty())
    }
}
