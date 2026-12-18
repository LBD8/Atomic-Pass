package local.atomicpass.domain.autofill

/**
 * Coincidencia de dominios para el autocompletado (fase 8).
 *
 * Reglas aprobadas (decisión fija del proyecto):
 * - Coincidencia por DOMINIO EXACTO por defecto.
 * - Los subdominios solo coinciden si el usuario los autorizó para esa
 *   entrada ([isSubdomainAllowed]).
 *
 * Es Kotlin puro para poder probarlo en la JVM sin Android.
 */
object AutofillDomainMatcher {

    /**
     * Normaliza un host o URL a un host comparable:
     * - minúsculas, sin espacios;
     * - sin esquema ni ruta si se pegó una URL completa;
     * - sin puerto;
     * - sin el prefijo `www.` (equivalencia común, documentada).
     *
     * Devuelve null si el texto no deja un host reconocible.
     */
    fun normalizeHost(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var host = raw.trim().lowercase()

        // Si pegaron una URL, extraer el host.
        val schemeEnd = host.indexOf("://")
        if (schemeEnd >= 0) host = host.substring(schemeEnd + 3)

        // Quitar ruta, consulta y fragmento.
        val pathStart = host.indexOfFirst { it == '/' || it == '?' || it == '#' }
        if (pathStart >= 0) host = host.substring(0, pathStart)

        // Quitar credenciales embebidas (usuario@host).
        val at = host.lastIndexOf('@')
        if (at >= 0) host = host.substring(at + 1)

        // Quitar puerto.
        val colon = host.lastIndexOf(':')
        if (colon >= 0 && host.indexOf(':') == colon) {
            val port = host.substring(colon + 1)
            if (port.all { it.isDigit() }) host = host.substring(0, colon)
        }

        // `www.` es equivalente al dominio base (decisión documentada).
        if (host.startsWith("www.") && host.length > 4) {
            host = host.substring(4)
        }

        return host.ifBlank { null }
    }

    /**
     * Verdadero si [host] es subdominio de [parent] (no del propio [parent]).
     */
    fun isSubdomainOf(host: String, parent: String): Boolean {
        if (host.isBlank() || parent.isBlank()) return false
        if (host == parent) return false
        return host.endsWith(".$parent")
    }

    /**
     * Decide si un elemento con dominio [itemDomain] puede autocompletarse
     * para el host web [webHost].
     *
     * - Coincidencia exacta tras normalizar (incluye `www.`): SÍ.
     * - Subdominio del dominio del elemento: SOLO si [isSubdomainAllowed].
     * - Cualquier otra cosa (dominio parecido, TLD distinto, evil.com):
     *   NO. Es la defensa frente al phishing.
     */
    fun matchesDomain(
        itemDomain: String?,
        webHost: String?,
        isSubdomainAllowed: Boolean = false
    ): Boolean {
        val item = normalizeHost(itemDomain) ?: return false
        val web = normalizeHost(webHost) ?: return false
        if (item == web) return true
        return isSubdomainAllowed && isSubdomainOf(web, item)
    }
}
