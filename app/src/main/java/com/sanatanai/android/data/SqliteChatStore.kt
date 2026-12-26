package com.sanatanai.android.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * [ChatStore] in the app's private SQLite database, which is left out of backups.
 *
 * [activeUser] is who is signed in right now. Writes for anyone else are dropped, so work that
 * finishes after a sign-out cannot put data back.
 */
class SqliteChatStore(context: Context, private val activeUser: () -> String?) : ChatStore {
    private val helper = Helper(context.applicationContext)

    // One thing at a time, in the order asked for.
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    override suspend fun chats(userId: String): List<ChatSummary> = read {
        query(
            "chat_list",
            arrayOf("id", "title", "time"),
            "owner = ?",
            arrayOf(userId),
            null,
            null,
            "position",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(ChatSummary(cursor.getString(0), cursor.getString(1), cursor.getLong(2)))
                }
            }
        }
    }.orEmpty()

    override suspend fun saveChats(userId: String, chats: List<ChatSummary>) = write(userId) {
        delete("chat_list", "owner = ?", arrayOf(userId))
        chats.forEachIndexed { index, chat ->
            insertOrThrow(
                "chat_list",
                null,
                ContentValues().apply {
                    put("owner", userId)
                    put("id", chat.id)
                    put("title", chat.title)
                    put("time", chat.timestamp)
                    put("position", index)
                },
            )
        }
    }

    override suspend fun messages(userId: String, chatId: String): List<StoredMessage>? = read {
        if (!isStored(userId, chatId)) return@read null
        query(
            "messages",
            arrayOf("role", "text", "attachments"),
            "owner = ? AND chat_id = ?",
            arrayOf(userId, chatId),
            null,
            null,
            "position",
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(StoredMessage(cursor.getString(0), cursor.getString(1), JSONArray(cursor.getString(2)).strings()))
                }
            }
        }
    }

    override suspend fun saveMessages(userId: String, chatId: String, messages: List<StoredMessage>) = write(userId) {
        replaceOrThrow("chats", null, chatRow(userId, chatId))
        delete("messages", "owner = ? AND chat_id = ?", arrayOf(userId, chatId))
        insertMessages(userId, chatId, messages, from = 0)
    }

    override suspend fun appendMessages(userId: String, chatId: String, messages: List<StoredMessage>) = write(userId) {
        if (!isStored(userId, chatId)) return@write
        val next = rawQuery(
            "SELECT COALESCE(MAX(position) + 1, 0) FROM messages WHERE owner = ? AND chat_id = ?",
            arrayOf(userId, chatId),
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        insertMessages(userId, chatId, messages, from = next)
    }

    override suspend fun deleteChat(userId: String, chatId: String) = write(userId) { remove(userId, chatId) }

    override suspend fun keepChats(userId: String, chatIds: Collection<String>) = write(userId) {
        val keep = chatIds.toHashSet()
        val stale = query("chats", arrayOf("id"), "owner = ?", arrayOf(userId), null, null, null).use { cursor ->
            buildList { while (cursor.moveToNext()) cursor.getString(0).let { if (it !in keep) add(it) } }
        }
        stale.forEach { remove(userId, it) }
    }

    override suspend fun memories(userId: String): List<String>? = read {
        query("memories", arrayOf("items"), "owner = ?", arrayOf(userId), null, null, null).use { cursor ->
            if (cursor.moveToFirst()) JSONArray(cursor.getString(0)).strings() else null
        }
    }

    override suspend fun saveMemories(userId: String, memories: List<String>) = write(userId) {
        replaceOrThrow(
            "memories",
            null,
            ContentValues().apply {
                put("owner", userId)
                put("items", JSONArray(memories).toString())
            },
        )
    }

    override suspend fun clear() {
        withContext(dispatcher) {
            guard<Unit> {
                helper.writableDatabase.transaction {
                    delete("messages", null, null)
                    delete("chats", null, null)
                    delete("memories", null, null)
                    delete("chat_list", null, null)
                }
            }
        }
    }

    private suspend fun <T> read(block: SQLiteDatabase.() -> T?): T? =
        withContext(dispatcher) { guard { helper.readableDatabase.block() } }

    private suspend fun write(userId: String, block: SQLiteDatabase.() -> Unit) {
        withContext(dispatcher) {
            guard<Unit> {
                if (activeUser() == userId) helper.writableDatabase.transaction(block)
            }
        }
    }

    private fun <T> guard(block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        Log.w("SqliteChatStore", "The local copy could not be used", e)
        null
    }

    private inline fun SQLiteDatabase.transaction(block: SQLiteDatabase.() -> Unit) {
        beginTransaction()
        try {
            block()
            setTransactionSuccessful()
        } finally {
            endTransaction()
        }
    }

    private fun SQLiteDatabase.isStored(userId: String, chatId: String): Boolean =
        query("chats", arrayOf("id"), "owner = ? AND id = ?", arrayOf(userId, chatId), null, null, null)
            .use { it.moveToFirst() }

    private fun SQLiteDatabase.remove(userId: String, chatId: String) {
        delete("messages", "owner = ? AND chat_id = ?", arrayOf(userId, chatId))
        delete("chats", "owner = ? AND id = ?", arrayOf(userId, chatId))
    }

    private fun SQLiteDatabase.insertMessages(userId: String, chatId: String, messages: List<StoredMessage>, from: Int) {
        messages.forEachIndexed { index, message ->
            insertOrThrow(
                "messages",
                null,
                ContentValues().apply {
                    put("owner", userId)
                    put("chat_id", chatId)
                    put("position", from + index)
                    put("role", message.role)
                    put("text", message.text)
                    put("attachments", JSONArray(message.attachmentTypes).toString())
                },
            )
        }
    }

    private fun chatRow(userId: String, chatId: String) = ContentValues().apply {
        put("owner", userId)
        put("id", chatId)
    }

    private class Helper(context: Context) : SQLiteOpenHelper(context, "chats.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE chats (owner TEXT NOT NULL, id TEXT NOT NULL, PRIMARY KEY (owner, id))")
            db.execSQL(
                "CREATE TABLE messages (owner TEXT NOT NULL, chat_id TEXT NOT NULL, position INTEGER NOT NULL, " +
                    "role TEXT NOT NULL, text TEXT NOT NULL, attachments TEXT NOT NULL, " +
                    "PRIMARY KEY (owner, chat_id, position))",
            )
            db.execSQL("CREATE TABLE memories (owner TEXT PRIMARY KEY NOT NULL, items TEXT NOT NULL)")
            db.execSQL(
                "CREATE TABLE chat_list (owner TEXT NOT NULL, id TEXT NOT NULL, title TEXT NOT NULL, " +
                    "time INTEGER NOT NULL, position INTEGER NOT NULL, PRIMARY KEY (owner, id))",
            )
        }

        // Everything here can be fetched again, so a new schema simply starts over.
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS messages")
            db.execSQL("DROP TABLE IF EXISTS chats")
            db.execSQL("DROP TABLE IF EXISTS memories")
            db.execSQL("DROP TABLE IF EXISTS chat_list")
            onCreate(db)
        }
    }
}
