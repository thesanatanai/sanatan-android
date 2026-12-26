package com.sanatanai.android.ui

import com.sanatanai.android.ui.common.SacredButton
import com.sanatanai.android.ui.common.ThinkingDots
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sanatanai.android.AppContainer
import com.sanatanai.android.data.SessionState
import com.sanatanai.android.data.User
import com.sanatanai.android.ui.chat.ChatScreen
import com.sanatanai.android.ui.chat.ChatViewModel
import com.sanatanai.android.ui.common.Logo
import com.sanatanai.android.ui.settings.SettingsScreen
import com.sanatanai.android.ui.settings.SettingsViewModel
import com.sanatanai.android.ui.signin.SignInScreen
import com.sanatanai.android.ui.signin.SignInViewModel
import com.sanatanai.android.ui.theme.SanatanTheme
import com.sanatanai.android.ui.update.UpdatePrompt
import com.sanatanai.android.ui.welcome.WelcomeScreen

/** Picks the screen that matches where the person is: loading, welcome, sign-in or the app itself. */
@Composable
fun SanatanRoot(container: AppContainer) {
    val prefs = container.prefs
    val language by prefs.language.collectAsStateWithLifecycle()
    val theme by prefs.theme.collectAsStateWithLifecycle()
    val termsAgreed by prefs.termsAgreed.collectAsStateWithLifecycle()
    val session by container.session.state.collectAsStateWithLifecycle()

    SanatanTheme(theme, language) {
        CompositionLocalProvider(LocalStrings provides stringsFor(language)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                AnimatedContent(
                    targetState = session,
                    contentKey = { it::class },
                    transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(200)) },
                    label = "session",
                ) { current -> when (current) {
                    SessionState.Loading -> LoadingScreen()
                    SessionState.Unavailable -> UnavailableScreen(onRetry = container::retryRestore)
                    SessionState.SignedOut -> if (!termsAgreed) {
                        TrackScreen("welcome")
                        WelcomeScreen(
                            language = language,
                            onLanguage = prefs::setLanguage,
                            onAgree = { prefs.setTermsAgreed(true) },
                        )
                    } else {
                        val signIn: SignInViewModel = viewModel(
                            factory = viewModelFactory { initializer { SignInViewModel(container.session, prefs) } },
                        )
                        TrackScreen("sign_in")
                        SignInScreen(signIn, language = language, onLanguage = prefs::setLanguage)
                    }
                    is SessionState.SignedIn -> SignedInHost(container, current.user, language)
                } }
                UpdatePrompt(container.updater)
            }
        }
    }
}

@Composable
private fun SignedInHost(container: AppContainer, user: User, language: String) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val chat: ChatViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    container.api,
                    container.session,
                    container.prefs,
                    container.attachments,
                    container.store,
                    container.chatFiles,
                    container.connectivity.online,
                )
            }
        },
    )
    BackHandler(enabled = showSettings) { showSettings = false }

    val linkedChat by container.linkedChat.collectAsStateWithLifecycle()
    LaunchedEffect(linkedChat) {
        val id = linkedChat ?: return@LaunchedEffect
        showSettings = false
        chat.openLinkedChat(id)
        container.linkedChat.compareAndSet(id, null)
    }

    if (showSettings) {
        val settings: SettingsViewModel = viewModel(
            factory = viewModelFactory {
                initializer {
                    SettingsViewModel(container.api, container.session, container.prefs, container.store)
                }
            },
        )
        TrackScreen("settings")
        SettingsScreen(settings, container.prefs, container.updater, user, onBack = { showSettings = false })
    } else {
        TrackScreen("chat")
        ChatScreen(chat, user, language, onOpenSettings = { showSettings = true })
    }
}

@Composable
private fun LoadingScreen() {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo(size = 72.dp)
        Spacer(Modifier.height(24.dp))
        ThinkingDots()
    }
}

@Composable
private fun UnavailableScreen(onRetry: () -> Unit) {
    val strings = LocalStrings.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo(size = 72.dp)
        Spacer(Modifier.height(24.dp))
        Text(strings.unavailableTitle, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(strings.unavailableBody, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        SacredButton(onClick = onRetry) { Text(strings.retry, style = MaterialTheme.typography.labelLarge) }
    }
}
