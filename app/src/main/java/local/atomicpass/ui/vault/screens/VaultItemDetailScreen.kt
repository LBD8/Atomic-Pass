package local.atomicpass.ui.vault.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import local.atomicpass.R
import local.atomicpass.crypto.OtpAlgorithm
import local.atomicpass.crypto.Totp
import local.atomicpass.domain.model.VaultItem

@Composable
fun VaultItemDetailScreen(
    item: VaultItem,
    onEdit: () -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onMoveToTrash: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showPassword by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp)
    ) {
        TopAppBar(
            title = { Text(text = item.title) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back)
                    )
                }
            },
            actions = {
                IconButton(onClick = { onToggleFavorite(!item.isFavorite) }) {
                    Icon(
                        imageVector = if (item.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = stringResource(
                            if (item.isFavorite) R.string.action_unfavorite
                            else R.string.action_favorite
                        )
                    )
                }
            }
        )

        // Código TOTP: visible (es efímero, no secreto); la semilla nunca.
        item.payload.totp?.let { totp ->
            val invalidSeedText = stringResource(R.string.error_invalid_seed)
            var code by remember(totp) { mutableStateOf("······") }
            var progress by remember(totp) {
                mutableFloatStateOf(1f)
            }

            LaunchedEffect(totp) {
                val secret = runCatching { Totp.validateSecret(totp.secretBase32) }
                    .getOrNull()
                val algorithm = runCatching {
                    OtpAlgorithm.fromName(totp.algorithm)
                }.getOrDefault(OtpAlgorithm.SHA1)

                while (true) {
                    if (secret != null) {
                        val now = System.currentTimeMillis()
                        code = Totp.totp(
                            secret = secret,
                            timeMillis = now,
                            periodSeconds = totp.periodSeconds,
                            algorithm = algorithm,
                            digits = totp.digits
                        )
                        progress = Totp.remainingSeconds(now, totp.periodSeconds)
                            .toFloat() / totp.periodSeconds
                    } else {
                        code = invalidSeedText
                        progress = 0f
                    }
                    delay(500)
                }
            }

            // Fase 9: sin animación si el sistema pide reducir animaciones.
            val animatorScale = local.atomicpass.ui.theme.rememberAnimatorScale()
            val animatedProgress by animateFloatAsState(
                targetValue = progress,
                animationSpec = tween(
                    local.atomicpass.ui.theme.MotionPreferences.durationMs(
                        300, animatorScale
                    )
                ),
                label = "totpProgress"
            )

            // Accesibilidad: pre-calculamos las descripciones para usarlas en semantics (no composable).
            val totpLabel = stringResource(
                R.string.totp_accessibility_label,
                code,
                stringResource(
                    R.string.totp_expires_in,
                    (animatedProgress * totp.periodSeconds).toInt()
                )
            )
            val progressLabel = stringResource(R.string.totp_progress_accessibility)

            Card(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                    .semantics { contentDescription = totpLabel }
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .semantics { contentDescription = progressLabel }
                    )
                    Text(
                        text = stringResource(
                            R.string.totp_expires_in,
                            (animatedProgress * totp.periodSeconds).toInt()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.domain ?: stringResource(R.string.empty_domain),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = item.username ?: stringResource(R.string.empty_username),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                // Accesibilidad: pre-calculamos la descripción para semantics (no composable).
                val toggleLabel = if (showPassword) {
                    stringResource(R.string.action_hide_password)
                } else {
                    stringResource(R.string.action_show_password)
                }
                Button(
                    onClick = { showPassword = !showPassword },
                    modifier = Modifier.semantics { contentDescription = toggleLabel }
                ) {
                    Text(text = toggleLabel)
                }
            }
            // Revelación controlada: oculta por defecto.
            Text(
                text = if (showPassword) {
                    item.payload.password
                } else {
                    stringResource(R.string.password_mask)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        // Notas (fase 7): se muestran solo si el elemento las tiene.
        if (item.payload.notes.isNotBlank()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.detail_notes_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SelectionContainer {
                        Text(
                            text = item.payload.notes,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        Button(
            onClick = onEdit,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(text = stringResource(R.string.action_edit))
        }

        Button(
            onClick = onMoveToTrash,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(text = stringResource(R.string.action_move_to_trash))
        }
    }
}
