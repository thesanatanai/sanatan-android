package com.sanatanai.android.ui.signin

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.common.Logo
import com.sanatanai.android.ui.common.SacredButton
import com.sanatanai.android.ui.common.Wordmark
import com.sanatanai.android.ui.common.dawnGlow
import com.sanatanai.android.ui.common.entrance
import com.sanatanai.android.ui.common.sanatanFieldColors
import com.sanatanai.android.ui.text

@Composable
fun SignInScreen(
    vm: SignInViewModel,
    language: String,
    onLanguage: (String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val context = LocalContext.current
    val fieldShape = MaterialTheme.shapes.small

    Column(
        Modifier
            .fillMaxSize()
            .dawnGlow()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 16.dp)
            .animateContentSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            LanguageOption("English", selected = language == "en") { onLanguage("en") }
            LanguageOption("हिन्दी", selected = language == "hi") { onLanguage("hi") }
        }
        Spacer(Modifier.height(32.dp))
        Column(Modifier.entrance(0), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(size = 56.dp)
            Spacer(Modifier.height(20.dp))
            Wordmark(strings.welcomeTitle, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                strings.welcomeSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(32.dp))

        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vm.googleEnabled && state.step == SignInStep.Email) {
                OutlinedButton(
                    onClick = { vm.signInWithGoogle(context) },
                    enabled = !state.loading,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(strings.googleLogin, style = MaterialTheme.typography.labelLarge) }
                Row(
                    Modifier.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    Text(strings.orWithEmail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            when (state.step) {
                SignInStep.Email -> {
                    OutlinedTextField(
                        value = state.email,
                        onValueChange = vm::onEmail,
                        label = { Text(strings.emailLabel) },
                        singleLine = true,
                        shape = fieldShape,
                        colors = sanatanFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.requestOtp() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ErrorText(state)
                    SacredButton(onClick = vm::requestOtp, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                        ButtonLabel(state.loading, strings.sendOtp)
                    }
                }
                SignInStep.Otp -> {
                    Text(
                        strings.otpSentTo.format(state.email),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.otp,
                        onValueChange = vm::onOtp,
                        label = { Text(strings.otpLabel) },
                        singleLine = true,
                        shape = fieldShape,
                        colors = sanatanFieldColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.verify() }),
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontSize = 22.sp, lineHeight = 28.sp, textAlign = TextAlign.Center, letterSpacing = 8.sp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ErrorText(state)
                    SacredButton(onClick = vm::verify, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                        ButtonLabel(state.loading, strings.verify)
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton(onClick = vm::requestOtp, enabled = state.cooldown == 0 && !state.loading) {
                            Text(if (state.cooldown > 0) strings.requestOtpIn + clock(state.cooldown) else strings.resendOtp)
                        }
                        TextButton(onClick = vm::useAnotherEmail) { Text(strings.useAnotherEmail) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = !selected) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorText(state: SignInUiState) {
    val error = state.error ?: return
    Text(
        error.text(LocalStrings.current),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ButtonLabel(loading: Boolean, label: String) {
    if (loading) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
    } else {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)
