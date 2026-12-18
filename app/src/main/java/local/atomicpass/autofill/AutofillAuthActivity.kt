package local.atomicpass.autofill

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.view.autofill.AutofillId
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import local.atomicpass.R
import local.atomicpass.domain.autofill.AutofillPackagePolicy
import local.atomicpass.domain.autofill.AutofillRequest
import local.atomicpass.security.VaultManager
import local.atomicpass.ui.theme.AtomicPassTheme
import kotlinx.coroutines.runBlocking

/**
 * Actividad de autenticación del dataset bloqueado (fase 8).
 *
 * El framework la lanza cuando el usuario elige el dataset «Desbloquear».
 * Una vez desbloqueada la bóveda, reconstruye el dataset con los mismos
 * [AutofillId] de la sesión (viajan parcelables en el Intent, no son
 * secretos) y lo devuelve en [android.view.autofill.AutofillManager]
 * `.EXTRA_AUTHENTICATION_RESULT`. Si el usuario cancela, RESULT_CANCELED y
 * nada se rellena.
 *
 * No registra nada en logs.
 */
class AutofillAuthActivity : FragmentActivity() {

    private var handled = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        val callerPackage = intent.getStringExtra(AutofillResponseFactory.EXTRA_CALLER_PACKAGE)
        val webDomain = intent.getStringExtra(AutofillResponseFactory.EXTRA_WEB_DOMAIN)
        // minSdk 34: siempre existe la variante tipada de getParcelable*.
        val usernameId: AutofillId? = intent.getParcelableExtra(
            AutofillResponseFactory.EXTRA_USERNAME_ID, AutofillId::class.java
        )
        val passwordIds: List<AutofillId> = intent.getParcelableArrayListExtra(
            AutofillResponseFactory.EXTRA_PASSWORD_IDS, AutofillId::class.java
        ).orEmpty()

        if (callerPackage.isNullOrBlank() || passwordIds.isEmpty()) {
            finishCanceled()
            return
        }

        val request = AutofillRequest(
            callerPackage = callerPackage,
            isKnownBrowser = AutofillPackagePolicy.isKnownBrowser(callerPackage),
            webDomain = webDomain
        )
        val fields = AutofillFields(
            usernameId = usernameId,
            passwordIds = passwordIds,
            webDomain = webDomain
        )

        if (VaultManager.isUnlocked()) {
            deliverResult(request, fields)
            return
        }

        setContent {
            AtomicPassTheme {
                if (!handled.value) {
                    AutofillUnlockPanel(
                        title = getString(R.string.autofill_unlock_title),
                        onUnlocked = { deliverResult(request, fields) },
                        onDismiss = { finishCanceled() }
                    )
                }
            }
        }
    }

    private fun deliverResult(request: AutofillRequest, fields: AutofillFields) {
        val result = runBlocking {
            try {
                AutofillResponseFactory.buildUnlockedResponse(
                    applicationContext, request, fields
                )
            } catch (e: Exception) {
                null
            }
        }

        if (result == null) {
            finishCanceled()
            return
        }

        setResult(Activity.RESULT_OK, authenticationResultIntent(result))
        handled.value = true
        finish()
    }

    private fun finishCanceled() {
        setResult(Activity.RESULT_CANCELED, Intent())
        handled.value = true
        finish()
    }
}
