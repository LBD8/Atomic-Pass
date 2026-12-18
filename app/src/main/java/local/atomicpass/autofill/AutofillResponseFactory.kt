package local.atomicpass.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import local.atomicpass.R
import local.atomicpass.data.repository.AutofillAssociationRepository
import local.atomicpass.data.repository.VaultRepositoryImpl
import local.atomicpass.domain.autofill.AutofillCandidate
import local.atomicpass.domain.autofill.AutofillMatcher
import local.atomicpass.domain.autofill.AutofillNativeAssociation
import local.atomicpass.domain.autofill.AutofillRequest
import local.atomicpass.domain.model.AutofillItemMetadata
import local.atomicpass.security.VaultManager

/**
 * Construye respuestas de autocompletado a partir de una petición ya
 * extraída (fase 8). Lo usan el servicio y la actividad de autenticación,
 * para que ambas produzcan datasets idénticos.
 *
 * Reglas de seguridad:
 * - Si la bóveda está bloqueada, se devuelve un dataset de autenticación
 *   (no se revela ni el número de coincidencias).
 * - Los valores reales solo se construyen con la bóveda desbloqueada.
 * - Sin logs en todo el flujo.
 */
object AutofillResponseFactory {

    const val MAX_DATASETS = 5

    /** Extras estándar para las actividades del autofill. */
    const val EXTRA_CALLER_PACKAGE = "caller_package"
    const val EXTRA_WEB_DOMAIN = "web_domain"

    /**
     * AutofillIds del dataset (no son secretos: son tokens de sesión que el
     * framework necesita para rellenar). Se pasan parcelables porque la
     * actividad de autenticación debe reconstruir el dataset con los MISMOS
     * ids registrados en la sesión.
     */
    const val EXTRA_USERNAME_ID = "username_id"
    const val EXTRA_PASSWORD_IDS = "password_ids"

    /**
     * Respuesta completa según el estado de la bóveda.
     * Devuelve null si no hay nada que ofrecer (la ausencia no filtra
     * información sobre el contenido de la bóveda).
     */
    suspend fun build(
        context: Context,
        request: AutofillRequest,
        fields: AutofillFields
    ): FillResponse? {
        if (fields.passwordIds.isEmpty()) return null

        return if (VaultManager.isUnlocked()) {
            buildUnlockedResponse(context, request, fields)
        } else {
            buildAuthenticationResponse(context, request, fields)
        }
    }

    /**
     * Respuesta completa para una bóveda desbloqueada. Se usa en el servicio
     * (relleno directo) y como resultado de la actividad de autenticación.
     * Incluye [SaveInfo] para que el framework ofrezca GUARDAR/ACTUALIZAR;
     * la confirmación real la da el usuario en AutofillSaveActivity.
     */
    suspend fun buildUnlockedResponse(
        context: Context,
        request: AutofillRequest,
        fields: AutofillFields
    ): FillResponse? {
        if (fields.passwordIds.isEmpty()) return null
        val matches = findMatches(context, request) ?: return null
        if (matches.isEmpty()) return null

        val builder = FillResponse.Builder()
        var added = 0
        for (candidate in matches.take(MAX_DATASETS)) {
            val dataset = datasetFor(context, candidate, fields) ?: continue
            builder.addDataset(dataset)
            added++
        }
        if (added == 0) return null

        // Guardar: la contraseña siempre; el usuario es opcional si existe.
        val saveInfo = if (fields.usernameId != null) {
            SaveInfo.Builder(
                SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD,
                fields.passwordIds.toTypedArray()
            ).setOptionalIds(arrayOf(fields.usernameId)).build()
        } else {
            SaveInfo.Builder(
                SaveInfo.SAVE_DATA_TYPE_PASSWORD,
                fields.passwordIds.toTypedArray()
            ).build()
        }
        builder.setSaveInfo(saveInfo)

        return builder.build()
    }

    private suspend fun datasetFor(
        context: Context,
        candidate: AutofillCandidate,
        fields: AutofillFields
    ): Dataset? {
        val item = VaultRepositoryImpl.getInstance(context, VaultManager)
            .getItemById(candidate.itemId) ?: return null
        val password = item.payload.password
        if (password.isNullOrBlank()) return null

        val presentation = datasetViews(context, candidate.title, candidate.username)
        // SDK 37: la presentación del dataset va en el constructor y la de
        // cada campo en setValue; setPresentation(RemoteViews) ya no existe.
        val builder = Dataset.Builder(presentation)
        fields.usernameId?.let { id ->
            builder.setValue(id, AutofillValue.forText(item.username))
        }
        for (id in fields.passwordIds) {
            builder.setValue(id, AutofillValue.forText(password))
        }
        return builder.build()
    }

    // -------------------------------------------------------------------
    // Bóveda bloqueada: dataset que abre la actividad de autenticación
    // -------------------------------------------------------------------

    private fun buildAuthenticationResponse(
        context: Context,
        request: AutofillRequest,
        fields: AutofillFields
    ): FillResponse? {
        val intent = Intent(context, AutofillAuthActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(EXTRA_CALLER_PACKAGE, request.callerPackage)
            fields.webDomain?.let { putExtra(EXTRA_WEB_DOMAIN, it) }
            fields.usernameId?.let { putExtra(EXTRA_USERNAME_ID, it) }
            putParcelableArrayListExtra(
                EXTRA_PASSWORD_IDS,
                ArrayList(fields.passwordIds)
            )
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val allIds = buildList {
            fields.usernameId?.let { add(it) }
            addAll(fields.passwordIds)
        }

        val presentation = datasetViews(context, null, null)
        val builder = Dataset.Builder(presentation)
        for (id in allIds) {
            // Valor nulo + autenticación: el framework lanza la actividad;
            // su resultado rellena los campos.
            builder.setValue(id, null as AutofillValue?)
        }
        builder.setAuthentication(pendingIntent.intentSender)

        val dataset = try {
            builder.build()
        } catch (e: Exception) {
            null
        }

        return dataset?.let {
            try {
                FillResponse.Builder().addDataset(it).build()
            } catch (e: Exception) {
                null
            }
        }
    }

    // -------------------------------------------------------------------
    // Coincidencias
    // -------------------------------------------------------------------

    /**
     * Elementos que aplican a la petición con las reglas estrictas de
     * [AutofillMatcher]. Las asociaciones nativas se revalidan contra la
     * firma actual del paquete llamador.
     */
    private suspend fun findMatches(
        context: Context,
        request: AutofillRequest
    ): List<AutofillCandidate>? {
        return try {
            val metadata: List<AutofillItemMetadata> =
                VaultRepositoryImpl.getInstance(context, VaultManager)
                    .getItemMetadataForAutofill()

            val authorizedItemIds: Set<String> = if (request.isKnownBrowser) {
                emptySet()
            } else {
                val currentSignature = AutofillSignature.currentSignatureSha256(
                    context, request.callerPackage
                ) ?: return emptyList()
                AutofillAssociationRepository.getInstance(context, VaultManager)
                    .getForPackage(request.callerPackage)
                    .filter { (_, signature) -> signature == currentSignature }
                    .map { (itemId, _) -> itemId }
                    .toSet()
            }

            AutofillMatcher.filter(
                request,
                metadata.map {
                    AutofillCandidate(
                        itemId = it.itemId,
                        title = it.title,
                        username = it.username,
                        itemDomain = it.domain,
                        isSubdomainAllowed = it.allowSubdomains
                    )
                },
                authorizedItemIds.map { itemId ->
                    AutofillNativeAssociation(itemId, request.callerPackage)
                }
            )
        } catch (e: Exception) {
            // Bóveda bloqueada entre medias u otro fallo: no ofrecer nada.
            null
        }
    }

    // -------------------------------------------------------------------
    // Presentación
    // -------------------------------------------------------------------

    /**
     * Vista del dataset en el selector del sistema. Nunca incluye la
     * contraseña; solo título y usuario.
     */
    fun datasetViews(context: Context, title: String?, username: String?): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.autofill_dataset)
        val main = when {
            title != null && username != null -> "$title · $username"
            title != null -> title
            else -> context.getString(R.string.app_name)
        }
        views.setTextViewText(R.id.autofill_dataset_title, main)
        views.setTextViewText(
            R.id.autofill_dataset_subtitle,
            context.getString(R.string.autofill_dataset_subtitle)
        )
        return views
    }
}

/**
 * Intent de resultado de autenticación que el framework entrega al cliente
 * ([AutofillManager.EXTRA_AUTHENTICATION_RESULT]). El payload es un
 * [Dataset] o un [FillResponse].
 */
fun authenticationResultIntent(payload: android.os.Parcelable): Intent =
    Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, payload)
