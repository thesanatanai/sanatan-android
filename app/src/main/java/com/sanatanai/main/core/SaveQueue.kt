package com.sanatanai.main.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * "Act first, save after": the caller changes the screen at once and then saves through here.
 *
 * Saves for one key run one at a time, in the order asked for. When none is left and the last one
 * failed, the screen goes back to what the server last accepted. A failure that a later save
 * replaced changes nothing, so an old answer never undoes a newer choice.
 *
 * Meant to be used from one thread (the main one).
 */
class SaveQueue<T> {
    private class Entry<T>(var saved: T) {
        var shown = saved
        var waiting = 0
        val turn = Mutex()
    }

    private val entries = HashMap<String, Entry<T>>()

    /** The value on screen that is still being saved, if any. */
    fun pending(key: String): T? = entries[key]?.shown

    /** Returns once the saves asked for so far have finished. */
    suspend fun await(key: String) {
        entries[key]?.turn?.withLock { }
    }

    /**
     * @param from The value before this change
     * @param revert Called with the last saved value when the screen has to go back to it
     * @throws Exception whatever [send] threw, after any revert
     */
    suspend fun save(key: String, from: T, to: T, revert: (T) -> Unit, send: suspend (T) -> Unit) {
        val entry = entries.getOrPut(key) { Entry(from) }
        entry.shown = to
        entry.waiting++
        try {
            entry.turn.withLock {
                send(to)
                entry.saved = to
            }
        } finally {
            if (--entry.waiting == 0) {
                entries.remove(key)
                if (entry.saved != entry.shown) revert(entry.saved)
            }
        }
    }
}
