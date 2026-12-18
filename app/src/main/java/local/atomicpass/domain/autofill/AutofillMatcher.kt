package local.atomicpass.domain.autofill

/**
 * Datos ya extraídos de una petición de autocompletado (fase 8).
 *
 * El servicio Android extrae esto de la [android.app.assist.AssistStructure];
 * esta clase es pura para poder razonar y probar la lógica sin Android.
 */
data class AutofillRequest(
    /** Paquete real del llamador (resuelto por el sistema, no falsificable). */
    val callerPackage: String,
    /** Verdadero si el llamador es un navegador de la lista aprobada. */
    val isKnownBrowser: Boolean,
    /** Host web del campo (solo navegadores). Null si no se detectó. */
    val webDomain: String?
)

/**
 * Candidato a autocompletar, con solo los metadatos que el autocompletado
 * necesita (sin secretos: la contraseña se entrega solo al rellenar).
 */
data class AutofillCandidate(
    val itemId: String,
    val title: String,
    val username: String?,
    val itemDomain: String?,
    /** El usuario autorizó subdominios para esta entrada. */
    val isSubdomainAllowed: Boolean = false
)

/**
 * Asociación confirmada por el usuario para una app nativa.
 * La firma ya fue verificada por el servicio antes de llegar aquí.
 */
data class AutofillNativeAssociation(
    val itemId: String,
    val packageName: String
)

/**
 * Lógica de coincidencia estricta del autocompletado (fase 8).
 *
 * Reglas:
 * - Navegador aprobado con dominio web: solo elementos cuyo dominio
 *   coincida exactamente (subdominios solo si el usuario lo autorizó).
 * - Navegador aprobado sin dominio web detectado: no sugerir nada.
 * - App nativa: solo elementos con asociación confirmada para ese paquete
 *   (la huella de firma la valida el servicio antes de llamar aquí).
 * - Navegador no reconocido: nunca se sugiere nada.
 */
object AutofillMatcher {

    fun filter(
        request: AutofillRequest,
        candidates: List<AutofillCandidate>,
        nativeAssociations: List<AutofillNativeAssociation>
    ): List<AutofillCandidate> {
        if (request.isKnownBrowser) {
            val web = AutofillDomainMatcher.normalizeHost(request.webDomain)
                ?: return emptyList()
            return candidates.filter { candidate ->
                AutofillDomainMatcher.matchesDomain(
                    itemDomain = candidate.itemDomain,
                    webHost = web,
                    isSubdomainAllowed = candidate.isSubdomainAllowed
                )
            }
        }

        // App nativa: solo asociaciones confirmadas por el usuario.
        val authorizedItemIds = nativeAssociations
            .filter { it.packageName == request.callerPackage }
            .map { it.itemId }
            .toSet()
        return candidates.filter { it.itemId in authorizedItemIds }
    }
}
