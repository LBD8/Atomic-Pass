package local.atomicpass.autofill

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillContext
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import kotlinx.coroutines.runBlocking
import local.atomicpass.domain.autofill.AutofillPackagePolicy
import local.atomicpass.domain.autofill.AutofillRequest

/**
 * Servicio de autocompletado de Atomic Pass (fase 8).
 *
 * Reglas de seguridad:
 * - Coincidencia estricta: dominio web exacto en navegadores aprobados y
 *   asociaciones confirmadas por el usuario (con firma revalidada) para
 *   apps nativas. Ver [local.atomicpass.domain.autofill.AutofillMatcher].
 * - Si la bóveda está bloqueada, solo se ofrece un dataset de
   * autenticación; nunca valores.
 * - Guardar exige confirmación explícita del usuario en una actividad
 *   dedicada: nunca se guarda silenciosamente.
 * - No se registra nada en logs: la estructura puede contener secretos.
 */
class AtomicAutofillService : AutofillService() {

    override fun onFillRequest(
        fillRequest: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onSuccess(null)
            return
        }

        val structure = fillRequest.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val callerPackage = structure.activityComponent?.packageName
        if (callerPackage.isNullOrBlank()) {
            callback.onSuccess(null)
            return
        }

        val fields = AutofillStructureParser.extractFields(structure)
        if (fields.passwordIds.isEmpty()) {
            // Sin campo de contraseña no hay nada que autocompletar.
            callback.onSuccess(null)
            return
        }

        val request = AutofillRequest(
            callerPackage = callerPackage,
            isKnownBrowser = AutofillPackagePolicy.isKnownBrowser(callerPackage),
            webDomain = fields.webDomain
        )

        val response: FillResponse? = runBlocking {
            try {
                AutofillResponseFactory.build(applicationContext, request, fields)
            } catch (e: Exception) {
                null
            }
        }

        callback.onSuccess(response)
    }

    override fun onSaveRequest(saveRequest: SaveRequest, callback: SaveCallback) {
        val structure = saveRequest.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess()
            return
        }

        val callerPackage = structure.activityComponent?.packageName
        val saveData = AutofillStructureParser.extractSaveData(structure)

        if (callerPackage.isNullOrBlank() || saveData.password.isNullOrBlank()) {
            // Sin contraseña escrita no hay nada que guardar.
            callback.onSuccess()
            return
        }

        // El secreto NO viaja por el Intent: se deposita en memoria de
        // proceso y la actividad de confirmación lo consume con timeout.
        AutofillPendingSave.offer(saveData)

        val intent = android.content.Intent(this, AutofillSaveActivity::class.java).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AutofillResponseFactory.EXTRA_CALLER_PACKAGE, callerPackage)
            saveData.webDomain?.let {
                putExtra(AutofillResponseFactory.EXTRA_WEB_DOMAIN, it)
            }
        }
        try {
            startActivity(intent)
            callback.onSuccess()
        } catch (e: Exception) {
            AutofillPendingSave.clear()
            callback.onFailure(getString(local.atomicpass.R.string.autofill_save_error))
        }
    }
}

/**
 * Depósito temporal en memoria (misma resolución de proceso que la app)
 * para pasar los datos capturados del servicio a la actividad de
 * confirmación sin serializarlos en un Intent.
 *
 * El secreto se borra al consumir o al vencer el timeout, y queda anulado
 * también si la actividad muere sin consumirlo (timeout del objeto).
 */
object AutofillPendingSave {

    private const val TIMEOUT_MS = 60_000L

    @Volatile
    private var data: AutofillSaveData? = null

    @Volatile
    private var offeredAt: Long = 0

    @Synchronized
    fun offer(value: AutofillSaveData) {
        clear()
        data = value
        offeredAt = System.currentTimeMillis()
    }

    /** Consume el pendiente si sigue vigente; en cualquier caso lo borra. */
    @Synchronized
    fun consume(): AutofillSaveData? {
        val current = data
        clear()
        if (current == null) return null
        val expired = System.currentTimeMillis() - offeredAt > TIMEOUT_MS
        return if (expired) null else current
    }

    @Synchronized
    fun clear() {
        data = null
        offeredAt = 0
    }
}

/** Contexto de relleno de utilidad para extraer la última estructura. */
internal fun lastStructure(contexts: List<FillContext>): AssistStructure? =
    contexts.lastOrNull()?.structure
