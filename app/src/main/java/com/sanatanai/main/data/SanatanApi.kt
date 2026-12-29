package com.sanatanai.main.data

import com.sanatanai.main.core.SseParser
import com.sanatanai.main.core.StreamEvent
import com.sanatanai.main.core.decodeStreamEvent
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * The signed-in half of the API: profile, chats and the AI endpoints.
 *
 * Every call carries the access token. A `401` renews the session once and repeats the call once,
 * exactly as the web app does.
 */
class SanatanApi(private val http: ApiHttp, private val session: SessionManager) {

    private suspend fun <T> authorized(block: suspend (token: String) -> T): T {
        val token = session.accessToken()
        return try {
            block(token)
        } catch (e: ApiException) {
            if (e.status != 401) throw e
            block(session.accessTokenAfterUnauthorized(token))
        }
    }

    private suspend fun send(
        method: String,
        vararg segments: String,
        body: JSONObject? = null,
    ): String? = authorized { token ->
        val builder = http.request(http.url(*segments), token = token)
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> if (body == null) builder.delete() else builder.json("DELETE", body)
            else -> builder.json(method, body)
        }
        http.body(builder.build())
    }

    // --- profile ---------------------------------------------------------------------------

    suspend fun me(): User = parseObject(send("GET", "v1", "me")).toUser()

    suspend fun updateMe(name: String? = null, locale: String? = null): User {
        val body = JSONObject()
        if (name != null) body.put("name", name)
        if (locale != null) body.put("preferredLocale", locale)
        return parseObject(send("PATCH", "v1", "me", body = body)).toUser()
    }

    /** Emails the account a code that works only for [action]. */
    suspend fun requestConfirmCode(action: ConfirmAction) {
        send("POST", "v1", "auth", "confirm", "code", body = JSONObject().put("action", action.wire))
    }

    /** A one-time value for the Google sign-in that confirms [action]. */
    suspend fun confirmNonce(action: ConfirmAction): String =
        parseObject(send("POST", "v1", "auth", "confirm", "google", body = JSONObject().put("action", action.wire))).str("nonce")

    /** Removes the account and everything saved with it. [proof] shows it is really the person. */
    suspend fun deleteAccount(proof: Proof) {
        send("DELETE", "v1", "me", body = proof.toJson())
    }

    suspend fun memories(): List<String> = parseArray(send("GET", "v1", "me", "memories")).strings()

    suspend fun deleteMemory(memory: String) {
        send("DELETE", "v1", "me", "memories", body = JSONObject().put("memory", memory))
    }

    // --- chats -----------------------------------------------------------------------------

    suspend fun chats(): List<ChatSummary> {
        val body = send("GET", "v1", "chats")
        return withContext(Dispatchers.Default) {
            val array = parseArray(body)
            (0 until array.length()).mapNotNull { array.optJSONObject(it) }.map {
                ChatSummary(it.str("id"), it.str("title"), it.optLong("timestamp"))
            }
        }
    }

    /** Starts a chat (the server reuses an empty one if it exists) and returns its id. */
    suspend fun createChat(): String = parseObject(send("POST", "v1", "chats")).str("id")

    suspend fun chat(id: String): ChatDetail {
        val body = send("GET", "v1", "chats", id)
        return withContext(Dispatchers.Default) { parseObject(body).toChatDetail() }
    }

    suspend fun renameChat(id: String, title: String) {
        send("PATCH", "v1", "chats", id, body = JSONObject().put("title", title))
    }

    suspend fun deleteChat(id: String) {
        send("DELETE", "v1", "chats", id)
    }

    /** The chat as a `.sanatan` file (zipped JSON), ready to be saved. */
    suspend fun exportChat(id: String): ByteArray = authorized { token ->
        http.bytes(http.request(http.url("v1", "chats", id, "export"), token = token).get().build())
    }

    /** Makes a new chat from a chat file and returns its id. The server checks what is in it. */
    suspend fun importChat(file: ByteArray): String = authorized { token ->
        val request = http.request(http.url("v1", "chats", "import"), token = token).chatFile(file).build()
        parseObject(http.body(request)).str("id")
    }

    // --- AI --------------------------------------------------------------------------------

    suspend fun titleFor(chatId: String, firstMessage: String): String =
        parseObject(send("POST", "v1", "chats", chatId, "title", body = JSONObject().put("message", firstMessage))).str("title")

    suspend fun enhance(message: String): String =
        parseObject(send("POST", "v1", "enhance", body = JSONObject().put("message", message))).str("message")

    /**
     * Sends a message and streams the reply. The flow ends after [StreamEvent.Done] or
     * [StreamEvent.Error]; a dropped connection throws [NetworkException]. Cancelling the
     * collector closes the connection, and the server saves what had been written so far.
     */
    fun streamReply(chatId: String, message: OutgoingMessage, thinking: Thinking): Flow<StreamEvent> = flow {
        var token = session.accessToken()
        try {
            emitAll(open(chatId, message, thinking, token))
        } catch (e: ApiException) {
            if (e.status != 401) throw e
            token = session.accessTokenAfterUnauthorized(token)
            emitAll(open(chatId, message, thinking, token))
        }
    }.flowOn(Dispatchers.IO) // building the request encodes any attachments, which is too slow for the main thread

    private fun open(chatId: String, message: OutgoingMessage, thinking: Thinking, token: String): Flow<StreamEvent> =
        callbackFlow {
            val parts = JSONArray()
            if (message.text.isNotBlank()) parts.put(JSONObject().put("text", message.text))
            message.attachments.forEach {
                parts.put(JSONObject().put("inlineData", JSONObject().put("data", it.base64).put("mimeType", it.mimeType)))
            }
            val body = JSONObject().put("message", JSONObject().put("parts", parts)).put("thinking", thinking.wire)

            val request: Request = http.request(http.url("v1", "chats", chatId, "messages"), token = token)
                .header("Accept", "text/event-stream")
                .json("POST", body)
                .build()
            val call: Call = http.client.newCall(request)

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    close(NetworkException(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { readEvents(it) }
                }

                private fun readEvents(response: Response) {
                    try {
                        if (!response.isSuccessful) {
                            close(apiError(response.code, response.body?.string().orEmpty()))
                            return
                        }
                        val source = response.body?.source()
                        if (source == null) {
                            close(NetworkException(IOException("Empty response")))
                            return
                        }
                        val parser = SseParser()
                        var finished = false
                        while (!finished && !source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            val event = parser.feed(line)?.let(::decodeStreamEvent) ?: continue
                            trySend(event)
                            finished = event is StreamEvent.Done || event is StreamEvent.Error
                        }
                        if (!finished) parser.finish()?.let(::decodeStreamEvent)?.let { finished = true; trySend(it) }
                        if (finished) close() else close(NetworkException(IOException("The reply stopped early")))
                    } catch (e: IOException) {
                        close(NetworkException(e))
                    }
                }
            })

            awaitClose { call.cancel() }
        }.buffer(Channel.UNLIMITED)
}
