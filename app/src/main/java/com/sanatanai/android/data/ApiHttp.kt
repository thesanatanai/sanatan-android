package com.sanatanai.android.data

import com.sanatanai.android.core.Json
import com.sanatanai.android.core.parsePartialJson
import com.sanatanai.android.core.string
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
private val ZIP_TYPE = "application/zip".toMediaType()

/** A thin layer over OkHttp: builds requests for the Sanatan AI API and turns failures into typed errors. */
class ApiHttp(baseUrl: String, val client: OkHttpClient) {
    // A bad address must not crash the app at launch; requests to it simply fail as network errors.
    private val base: HttpUrl = baseUrl.trim().toHttpUrlOrNull() ?: "https://invalid.invalid/".toHttpUrl()

    /** `url("v1", "chats", id)` is `<api>/v1/chats/<id>`, with every segment encoded. */
    fun url(vararg segments: String): HttpUrl =
        base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()

    /**
     * A request builder with the headers every call needs. [bearerMode] asks the API to return
     * tokens in the body instead of cookies, which is what an app wants.
     */
    fun request(url: HttpUrl, token: String? = null, bearerMode: Boolean = false): Request.Builder =
        Request.Builder().url(url).header("Accept", "application/json").apply {
            if (token != null) header("Authorization", "Bearer $token")
            if (bearerMode) header("X-Auth-Mode", "bearer")
        }

    /** Sends [request] and returns the response body, or null when it is empty (such as `204`). */
    suspend fun body(request: Request): String? = bytes(request).decodeToString().ifBlank { null }

    /** Like [body], for an answer that is a file rather than text. */
    suspend fun bytes(request: Request): ByteArray = client.newCall(request).await().use { response ->
        withContext(Dispatchers.IO) {
            val bytes = try {
                response.body?.bytes() ?: ByteArray(0)
            } catch (e: IOException) {
                throw NetworkException(e)
            }
            if (!response.isSuccessful) throw apiError(response.code, bytes.decodeToString())
            bytes
        }
    }
}

fun Request.Builder.json(method: String, body: JSONObject? = null): Request.Builder =
    method(method, (body ?: JSONObject()).toString().toRequestBody(JSON_TYPE))

/** Posts the bytes of a `.sanatan` chat file, which is a ZIP archive. */
fun Request.Builder.chatFile(file: ByteArray): Request.Builder = post(file.toRequestBody(ZIP_TYPE))

/** Reads the API's `{ "error": "...", "code": "..." }` answer. */
internal fun apiError(status: Int, body: String): ApiException {
    val obj = parsePartialJson(body) as? Json.Obj
    val message = obj?.string("error")?.takeIf { it.isNotBlank() } ?: "Something went wrong (HTTP $status)"
    return ApiException(status, obj?.string("code"), message)
}

/** Suspends until the response headers arrive. Cancelling the coroutine cancels the call. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(NetworkException(e))
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}
