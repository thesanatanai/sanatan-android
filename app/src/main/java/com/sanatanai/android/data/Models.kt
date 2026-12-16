package com.sanatanai.android.data

/** The signed-in person, as `GET /v1/me` describes them. */
data class User(
    val id: String,
    val name: String,
    val email: String,
    val picture: String,
    /** "en" or "hi". */
    val locale: String,
    val memories: List<String>,
)

/** What a sign-in or a refresh gives back when the app asks for bearer tokens. */
data class AuthTokens(
    val accessToken: String,
    val expiresInSeconds: Long,
    val refreshToken: String,
    val user: User,
)

data class ChatSummary(val id: String, val title: String, val timestamp: Long)

/** A saved message. Attachments keep only their type; the bytes stay on the server. */
data class StoredMessage(val role: String, val text: String, val attachmentTypes: List<String>)

data class ChatDetail(val id: String, val title: String, val timestamp: Long, val messages: List<StoredMessage>)

/** A file the person picked, already base64 encoded for the API. */
class Attachment(val name: String, val mimeType: String, val base64: String)

class OutgoingMessage(val text: String, val attachments: List<Attachment>)

enum class Thinking(val wire: String) { Medium("medium"), High("high") }

/** The API answered with an error status. [message] is safe to show. */
class ApiException(val status: Int, val code: String?, override val message: String) : Exception(message)

/** The request never got an answer: offline, timeout, dropped connection. */
class NetworkException(cause: Throwable? = null) : Exception("Network error", cause)

/** The refresh token was refused for good, so the person has to sign in again. */
class SessionExpiredException : Exception("Session expired")
