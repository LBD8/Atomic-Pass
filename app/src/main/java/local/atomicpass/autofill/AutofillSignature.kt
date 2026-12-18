package local.atomicpass.autofill

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import java.security.MessageDigest

/**
 * Huellas de firma de paquetes para el autocompletado (fase 8).
 *
 * Al confirmar una asociación con una app nativa se guarda el SHA-256 del
 * certificado de firma; en cada uso posterior se revalida. Si el paquete se
 * reinstala con otra firma (app suplantada), la asociación deja de aplicar.
 */
object AutofillSignature {

    /** Primera firma del paquete, en SHA-256 hexadecimal minúsculas. */
    fun currentSignatureSha256(context: Context, packageName: String): String? {
        return try {
            val info = context.packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
            firstSignatureSha256(info.signingInfo)
        } catch (e: Exception) {
            null
        }
    }

    fun firstSignatureSha256(signingInfo: SigningInfo?): String? {
        val signatures = signingInfo?.apkContentsSigners ?: return null
        if (signatures.isEmpty()) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(signatures[0].toByteArray())
            digest.joinToString("") { String.format("%02x", it) }
        } catch (e: Exception) {
            null
        }
    }
}
