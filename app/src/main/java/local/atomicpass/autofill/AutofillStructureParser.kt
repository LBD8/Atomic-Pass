package local.atomicpass.autofill

import android.app.assist.AssistStructure
import android.os.Build
import android.view.View
import android.view.autofill.AutofillId
import androidx.annotation.RequiresApi

/**
 * Campos detectados en una estructura de autocompletado (fase 8).
 */
data class AutofillFields(
    /** Campo de usuario (hint username/email o correo detectado). */
    val usernameId: AutofillId?,
    /** Campos de contraseña encontrados. */
    val passwordIds: List<AutofillId>,
    /** Host web detectado (solo navegadores). */
    val webDomain: String?
)

/** Valor de texto guardado al pedir datos para GUARDAR (fase 8). */
data class AutofillSaveData(
    val username: String?,
    val password: String?,
    val webDomain: String?
)

/**
 * Parser de [AssistStructure] del framework de autocompletado.
 *
 * Estrategia conservadora:
 * - Solo nodos editables y visibles.
 * - Contraseña: hint AUTOFILL_HINT_PASSWORD o htmlInfo input type=password.
 * - Usuario: hint AUTOFILL_HINT_USERNAME, hints de correo, o inputType de
 *   correo electrónico.
 * - [webDomain] se toma del primer nodo que lo declare (el frame principal).
 *
 * No registra nada en logs: la estructura puede contener secretos.
 */
@RequiresApi(Build.VERSION_CODES.O)
object AutofillStructureParser {

    fun extractFields(structure: AssistStructure): AutofillFields {
        var webDomain: String? = null
        var usernameId: AutofillId? = null
        var emailId: AutofillId? = null
        val passwordIds = mutableListOf<AutofillId>()

        forEachNode(structure) { node ->
            if (webDomain == null) webDomain = node.webDomain

            val id = node.autofillId ?: return@forEachNode
            if (!node.visibility.isOneOf(View.VISIBLE) || !node.isEnabled) {
                return@forEachNode
            }

            val hints = node.autofillHints?.toList() ?: emptyList()
            val htmlType = htmlInputType(node)

            when {
                View.AUTOFILL_HINT_PASSWORD in hints ||
                    htmlType == "password" -> passwordIds.add(id)

                View.AUTOFILL_HINT_USERNAME in hints -> usernameId = id

                View.AUTOFILL_HINT_EMAIL_ADDRESS in hints -> emailId = id

                (node.autofillType == View.AUTOFILL_TYPE_TEXT) &&
                    isEmailInput(node.inputType) &&
                    usernameId == null &&
                    emailId == null -> emailId = id
            }
        }

        return AutofillFields(
            usernameId = usernameId ?: emailId,
            passwordIds = passwordIds,
            webDomain = webDomain
        )
    }

    /**
     * Extrae usuario y contraseña escritos para la petición de GUARDAR.
     * Solo texto introducido por el usuario ([AutofillValue.isText]).
     */
    fun extractSaveData(structure: AssistStructure): AutofillSaveData {
        var webDomain: String? = null
        var username: String? = null
        var password: String? = null

        forEachNode(structure) { node ->
            if (webDomain == null) webDomain = node.webDomain

            val value = node.autofillValue ?: return@forEachNode
            if (!value.isText) return@forEachNode
            val text = value.textValue?.toString()?.takeIf { it.isNotBlank() }
                ?: return@forEachNode

            val hints = node.autofillHints?.toList() ?: emptyList()
            val htmlType = htmlInputType(node)

            when {
                View.AUTOFILL_HINT_PASSWORD in hints || htmlType == "password" ->
                    if (password == null) password = text

                View.AUTOFILL_HINT_USERNAME in hints ||
                    View.AUTOFILL_HINT_EMAIL_ADDRESS in hints ||
                    isEmailInput(node.inputType) ->
                    if (username == null) username = text
            }
        }

        return AutofillSaveData(
            username = username,
            password = password,
            webDomain = webDomain
        )
    }

    // -------------------------------------------------------------------

    private fun forEachNode(
        structure: AssistStructure,
        block: (AssistStructure.ViewNode) -> Unit
    ) {
        for (window in 0 until structure.windowNodeCount) {
            traverse(structure.getWindowNodeAt(window).rootViewNode, block)
        }
    }

    private fun traverse(
        node: AssistStructure.ViewNode?,
        block: (AssistStructure.ViewNode) -> Unit
    ) {
        if (node == null) return
        block(node)
        for (child in 0 until node.childCount) {
            traverse(node.getChildAt(child), block)
        }
    }

    /** `input type="password"` en campos web (htmlInfo), si está disponible. */
    private fun htmlInputType(node: AssistStructure.ViewNode): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val htmlInfo = node.htmlInfo ?: return null
        if (!htmlInfo.tag.equals("input", ignoreCase = true)) return null
        return htmlInfo.attributes?.firstOrNull {
            it.first.equals("type", ignoreCase = true)
        }?.second
    }

    private fun isEmailInput(inputType: Int): Boolean {
        val cls = inputType and android.text.InputType.TYPE_MASK_CLASS
        val variation = inputType and android.text.InputType.TYPE_MASK_VARIATION
        return cls == android.text.InputType.TYPE_CLASS_TEXT &&
            variation == android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
    }

    private fun Int.isOneOf(vararg values: Int): Boolean = this in values
}
