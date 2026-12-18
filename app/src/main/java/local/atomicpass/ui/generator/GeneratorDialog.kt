package local.atomicpass.ui.generator

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import local.atomicpass.R
import local.atomicpass.crypto.PasswordGenerator
import local.atomicpass.crypto.PasswordOptions
import local.atomicpass.crypto.PassphraseOptions
import local.atomicpass.crypto.Strength
import local.atomicpass.crypto.StrengthEstimator
import local.atomicpass.crypto.Wordlist

@Composable
fun GeneratorDialog(
    onCopy: (String) -> Unit,
    onFill: (String) -> Unit,
    onDismiss: () -> Unit,
    initialMode: GeneratorMode = GeneratorMode.PASSWORD
) {
    var mode by remember { mutableStateOf(initialMode) }
    var passwordOptions by remember {
        mutableStateOf(PasswordOptions())
    }
    var passphraseOptions by remember {
        mutableStateOf(PassphraseOptions())
    }
    var generatedPassword by remember { mutableStateOf("") }
    var generatedPassphrase by remember { mutableStateOf("") }
    var strength by remember { mutableStateOf(Strength.REASONABLE) }

    // Fase 9: respuesta háptica discreta al generar y al entregar.
    val haptics = LocalHapticFeedback.current

    val wordlist = Wordlist.effLarge()

    fun regenerate() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (mode == GeneratorMode.PASSWORD) {
            val gen = PasswordGenerator()
            val newPass = gen.generatePassword(passwordOptions)
            generatedPassword = newPass
            val bits = StrengthEstimator.passwordBits(passwordOptions)
            strength = StrengthEstimator.strengthOf(bits)
        } else {
            val gen = PasswordGenerator()
            val newPhrase = gen.generatePassphrase(passphraseOptions, wordlist)
            generatedPassphrase = newPhrase
            val bits = StrengthEstimator.passphraseBits(
                passphraseOptions.wordCount,
                wordlist.size,
                passphraseOptions.appendNumber
            )
            strength = StrengthEstimator.strengthOf(bits)
        }
    }

    // Generar al cambiar opciones o modo
    val effectiveOptions = if (mode == GeneratorMode.PASSWORD) {
        passwordOptions
    } else {
        passphraseOptions
    }

    androidx.compose.runtime.LaunchedEffect(effectiveOptions, mode) {
        regenerate()
    }

    val entropyBits = if (mode == GeneratorMode.PASSWORD) {
        StrengthEstimator.passwordBits(passwordOptions)
    } else {
        StrengthEstimator.passphraseBits(
            passphraseOptions.wordCount,
            wordlist.size,
            passphraseOptions.appendNumber
        )
    }

    val strengthLabel = when (strength) {
        Strength.VERY_WEAK -> stringResource(R.string.generator_strength_very_weak)
        Strength.WEAK -> stringResource(R.string.generator_strength_weak)
        Strength.REASONABLE -> stringResource(R.string.generator_strength_reasonable)
        Strength.STRONG -> stringResource(R.string.generator_strength_strong)
        Strength.EXCELLENT -> stringResource(R.string.generator_strength_excellent)
    }

    val strengthColor = when (strength) {
        Strength.VERY_WEAK -> Color(0xFFCF6679)
        Strength.WEAK -> Color(0xFFF9AE58)
        Strength.REASONABLE -> Color(0xFF89B4FA)
        Strength.STRONG -> Color(0xFFA6E3A1)
        Strength.EXCELLENT -> Color(0xFFA6E3A1)
    }

    val currentValue = if (mode == GeneratorMode.PASSWORD) generatedPassword else generatedPassphrase

    AlertDialog(
        onDismissRequest = onDismiss,

        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = stringResource(R.string.generator_title))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.material3.TextButton(
                        onClick = { mode = GeneratorMode.PASSWORD },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(8.dp),
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            containerColor = if (mode == GeneratorMode.PASSWORD) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        )
                    ) {
                        Text(stringResource(R.string.generator_password_tab))
                    }
                    androidx.compose.material3.TextButton(
                        onClick = { mode = GeneratorMode.PASSPHRASE },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(8.dp),
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            containerColor = if (mode == GeneratorMode.PASSPHRASE) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        )
                    ) {
                        Text(stringResource(R.string.generator_passphrase_tab))
                    }
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                // Indicador de fortaleza
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = strengthLabel,
                            color = strengthColor,
                            fontSize = 14.sp
                        )
                        Text(
                            text = stringResource(R.string.generator_entropy_bits, entropyBits),
                            color = strengthColor,
                            fontSize = 12.sp
                        )
                    }
                    LinearProgressIndicator(
                        progress = kotlin.math.min(entropyBits / 128.0, 1.0).toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                        color = strengthColor,
                        trackColor = strengthColor.copy(alpha = 0.2f)
                    )
                }

                if (mode == GeneratorMode.PASSWORD) {
                    PasswordOptionsPanel(
                        options = passwordOptions,
                        onChange = { passwordOptions = it },
                        onRegenerate = { regenerate() }
                    )
                } else {
                    PassphraseOptionsPanel(
                        options = passphraseOptions,
                        onChange = { passphraseOptions = it },
                        onRegenerate = { regenerate() }
                    )
                }

                // Resultado generado
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = if (currentValue.isEmpty()) {
                                stringResource(R.string.generator_regenerated_toast)
                            } else {
                                currentValue
                            },
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCopy(currentValue)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = stringResource(R.string.generator_action_copy)
                    )
                    Text(stringResource(R.string.generator_action_copy))
                }
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onFill(currentValue)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.generator_action_fill))
                }
            }
        },
        dismissButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = { onDismiss() }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_cancel)
                    )
                }
            }
        }
    )
}

@Composable
private fun PasswordOptionsPanel(
    options: PasswordOptions,
    onChange: (PasswordOptions) -> Unit,
    onRegenerate: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Longitud
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.generator_length, options.length))
                Text("8–64", style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
            }
            Slider(
                value = options.length.toFloat(),
                onValueChange = { v ->
                    onChange(options.copy(length = v.toInt()))
                },
                valueRange = PasswordGenerator.MIN_LENGTH.toFloat()..PasswordGenerator.MAX_LENGTH.toFloat(),
                steps = (PasswordGenerator.MAX_LENGTH - PasswordGenerator.MIN_LENGTH)
            )
        }

        // Checkboxes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = options.lowercase,
                    onCheckedChange = { onChange(options.copy(lowercase = it)) },
                    interactionSource = null
                )
                Text(stringResource(R.string.generator_lowercase))
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = options.uppercase,
                    onCheckedChange = { onChange(options.copy(uppercase = it)) },
                    interactionSource = null
                )
                Text(stringResource(R.string.generator_uppercase))
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = options.digits,
                    onCheckedChange = { onChange(options.copy(digits = it)) },
                    interactionSource = null
                )
                Text(stringResource(R.string.generator_digits))
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = options.symbols,
                    onCheckedChange = { onChange(options.copy(symbols = it)) },
                    interactionSource = null
                )
                Text(stringResource(R.string.generator_symbols))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Switch(
                checked = options.avoidAmbiguous,
                onCheckedChange = { onChange(options.copy(avoidAmbiguous = it)) },
                interactionSource = null
            )
            Text(stringResource(R.string.generator_avoid_ambiguous))
        }

        // Botón regenerar
        androidx.compose.material3.OutlinedButton(
            onClick = onRegenerate,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.generator_action_regenerate)
            )
            Text(stringResource(R.string.generator_action_regenerate))
        }
    }
}

@Composable
private fun PassphraseOptionsPanel(
    options: PassphraseOptions,
    onChange: (PassphraseOptions) -> Unit,
    onRegenerate: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Número de palabras
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(stringResource(R.string.generator_word_count, options.wordCount))
                Text("3–10", style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
            }
            Slider(
                value = options.wordCount.toFloat(),
                onValueChange = { v ->
                    onChange(options.copy(wordCount = v.toInt()))
                },
                valueRange = PasswordGenerator.MIN_WORDS.toFloat()..PasswordGenerator.MAX_WORDS.toFloat(),
                steps = (PasswordGenerator.MAX_WORDS - PasswordGenerator.MIN_WORDS)
            )
        }

        // Separador
        OutlinedTextField(
            value = options.separator,
            onValueChange = { onChange(options.copy(separator = it)) },
            label = { Text(stringResource(R.string.generator_separator)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = options.capitalizeWords,
                    onCheckedChange = { onChange(options.copy(capitalizeWords = it)) },
                    interactionSource = null
                )
                Text(stringResource(R.string.generator_capitalize))
            }
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(
                    checked = options.appendNumber,
                    onCheckedChange = { onChange(options.copy(appendNumber = it)) },
                    interactionSource = null
                )
                Text(stringResource(R.string.generator_append_number))
            }
        }

        // Botón regenerar
        androidx.compose.material3.OutlinedButton(
            onClick = onRegenerate,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.generator_action_regenerate)
            )
            Text(stringResource(R.string.generator_action_regenerate))
        }
    }
}

enum class GeneratorMode {
    PASSWORD,
    PASSPHRASE
}
