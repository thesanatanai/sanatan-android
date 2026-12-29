package com.sanatanai.main.data

import org.json.JSONObject

/** [AuthApi] over HTTP. Every call asks for bearer tokens, so nothing is ever stored as a cookie. */
class RemoteAuthApi(private val http: ApiHttp) : AuthApi {

    private fun post(vararg segments: String, body: JSONObject, token: String? = null) =
        http.request(http.url(*segments), token = token, bearerMode = true).json("POST", body).build()

    override suspend fun requestOtp(email: String): Int {
        val text = http.body(post("v1", "auth", "otp", "request", body = JSONObject().put("email", email)))
        return runCatching { JSONObject(text.orEmpty()).optInt("newIn", DEFAULT_RESEND_SECONDS) }
            .getOrDefault(DEFAULT_RESEND_SECONDS)
    }

    override suspend fun verifyOtp(email: String, otp: String, locale: String): AuthTokens =
        parseObject(
            http.body(
                post("v1", "auth", "otp", "verify", body = JSONObject().put("email", email).put("otp", otp).put("locale", locale)),
            ),
        ).toTokens()

    override suspend fun signInWithGoogle(idToken: String, locale: String): AuthTokens =
        parseObject(
            http.body(post("v1", "auth", "google", body = JSONObject().put("credential", idToken).put("locale", locale))),
        ).toTokens()

    override suspend fun refresh(refreshToken: String): AuthTokens =
        parseObject(
            http.body(post("v1", "auth", "refresh", body = JSONObject().put("refreshToken", refreshToken))),
        ).toTokens()

    override suspend fun logout(refreshToken: String) {
        http.body(post("v1", "auth", "logout", body = JSONObject().put("refreshToken", refreshToken)))
    }

    override suspend fun logoutAll(accessToken: String, proof: Proof) {
        http.body(post("v1", "auth", "logout-all", body = proof.toJson(), token = accessToken))
    }

    private companion object {
        const val DEFAULT_RESEND_SECONDS = 120
    }
}

/** The body of a request that needs proof: `{ "otp" }` or `{ "credential" }`, never both. */
internal fun Proof.toJson(): JSONObject = when (this) {
    is Proof.Code -> JSONObject().put("otp", otp)
    is Proof.Google -> JSONObject().put("credential", idToken)
}
