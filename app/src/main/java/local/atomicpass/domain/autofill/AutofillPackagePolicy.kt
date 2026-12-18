package local.atomicpass.domain.autofill

/**
 * Política de paquetes para el autocompletado (fase 8).
 *
 * Navegadores aprobados: el autocompletado web SOLO se ofrece si el
 * llamador es uno de estos paquetes. La identidad del paquete la resuelve
 * el sistema desde el UID llamador (no es falsificable: un impostor no
 * puede declarar el UID de Chrome). Esto sustituye a hardcodear
 * certificados de navegadores, que rotan con las actualizaciones de
 * Play y dejarían el autocompletado roto sin ganancia real de seguridad.
 */
object AutofillPackagePolicy {

    val KNOWN_BROWSERS: Set<String> = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.sec.android.app.sbrowser",
        "org.mozilla.firefox",
        "org.mozilla.fenix",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.opera.browser",
        "com.vivaldi.browser",
        "com.duckduckgo.mobile.android"
    )

    fun isKnownBrowser(packageName: String?): Boolean =
        packageName != null && packageName in KNOWN_BROWSERS
}
