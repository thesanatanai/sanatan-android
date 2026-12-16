package com.sanatanai.android.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Missing and JSON `null` both read as an empty string (`optString` would give "null"). */
internal fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")

internal fun JSONArray.strings(): List<String> = List(length()) { if (isNull(it)) "" else optString(it, "") }

/** Parses [text] as an object, turning malformed answers into an [ApiException]. */
internal fun parseObject(text: String?): JSONObject = try {
    JSONObject(text ?: throw ApiException(502, "bad_response", "The server sent an empty answer"))
} catch (e: JSONException) {
    throw ApiException(502, "bad_response", "The server sent an unreadable answer")
}

internal fun parseArray(text: String?): JSONArray = try {
    JSONArray(text ?: throw ApiException(502, "bad_response", "The server sent an empty answer"))
} catch (e: JSONException) {
    throw ApiException(502, "bad_response", "The server sent an unreadable answer")
}

internal fun JSONObject.toUser(): User = User(
    id = str("id"),
    name = str("name"),
    email = str("email"),
    picture = str("picture"),
    locale = if (str("preferredLocale") == "hi") "hi" else "en",
    memories = optJSONArray("memories")?.strings() ?: emptyList(),
)

internal fun JSONObject.toTokens(): AuthTokens = AuthTokens(
    accessToken = str("accessToken"),
    expiresInSeconds = optLong("expiresIn", 900),
    refreshToken = str("refreshToken"),
    user = optJSONObject("user")?.toUser() ?: throw ApiException(502, "bad_response", "The server sent an unreadable answer"),
)

internal fun JSONObject.toChatDetail(): ChatDetail {
    val raw = optJSONArray("messages") ?: JSONArray()
    val messages = ArrayList<StoredMessage>()
    for (i in 0 until raw.length()) {
        val message = raw.optJSONObject(i) ?: continue
        val parts = message.optJSONArray("parts") ?: continue
        val text = StringBuilder()
        val types = ArrayList<String>()
        for (j in 0 until parts.length()) {
            val part = parts.optJSONObject(j) ?: continue
            if (!part.isNull("text")) text.append(part.optString("text"))
            part.optJSONObject("inlineData")?.let { types += it.str("mimeType") }
        }
        if (text.isNotEmpty() || types.isNotEmpty()) {
            messages += StoredMessage(message.str("role"), text.toString(), types)
        }
    }
    return ChatDetail(str("id"), str("title"), optLong("timestamp"), messages)
}
