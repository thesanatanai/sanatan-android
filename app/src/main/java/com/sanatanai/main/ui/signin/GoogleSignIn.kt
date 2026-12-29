package com.sanatanai.main.ui.signin

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Shows the Google account picker and returns a Google ID token for the API to verify.
 *
 * [webClientId] is the same *web* OAuth client ID the API checks the token against (its
 * `GOOGLE_CLIENT_ID`). [context] must be an Activity so the picker can be shown.
 * [nonce] is put into the token, so that the API can tell it was made for one particular request.
 *
 * Throws `GetCredentialCancellationException` if the person closes the picker and
 * `GetCredentialException` for other failures.
 */
suspend fun requestGoogleIdToken(context: Context, webClientId: String, nonce: String? = null): String {
    val option = GetSignInWithGoogleOption.Builder(webClientId)
        .apply { if (nonce != null) setNonce(nonce) }
        .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential = CredentialManager.create(context).getCredential(context, request).credential
    if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }
    throw IllegalStateException("Unexpected credential type")
}
