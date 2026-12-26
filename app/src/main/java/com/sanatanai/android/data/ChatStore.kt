package com.sanatanai.android.data

/**
 * The on-device copy of chats and memories. The server stays the source of truth: the copy lets a
 * chat appear at once while it is being updated.
 *
 * Every entry belongs to a user id. Implementations never throw: a broken database only means
 * there is no copy, and the app carries on with the network.
 */
interface ChatStore {
    /** The chat list as the server last gave it: titles and times. Empty when it was never stored. */
    suspend fun chats(userId: String): List<ChatSummary>

    suspend fun saveChats(userId: String, chats: List<ChatSummary>)

    /** The stored messages of a chat, or null when this chat was never stored. */
    suspend fun messages(userId: String, chatId: String): List<StoredMessage>?

    suspend fun saveMessages(userId: String, chatId: String, messages: List<StoredMessage>)

    /** Adds to a stored chat. Does nothing when the chat was never stored, as that would leave a partial copy. */
    suspend fun appendMessages(userId: String, chatId: String, messages: List<StoredMessage>)

    suspend fun deleteChat(userId: String, chatId: String)

    /** Forgets every stored chat that is not in [chatIds], such as one deleted on another device. */
    suspend fun keepChats(userId: String, chatIds: Collection<String>)

    /** The stored memories, or null when they were never stored. */
    suspend fun memories(userId: String): List<String>?

    suspend fun saveMemories(userId: String, memories: List<String>)

    /** Removes everything. */
    suspend fun clear()
}
