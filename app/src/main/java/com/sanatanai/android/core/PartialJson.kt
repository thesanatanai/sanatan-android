package com.sanatanai.android.core

/** A parsed JSON value. Kept free of Android classes so it can be unit tested on the JVM. */
sealed interface Json {
    data class Obj(val fields: Map<String, Json>) : Json
    data class Arr(val items: List<Json>) : Json
    data class Str(val value: String) : Json
    data class Num(val value: Double) : Json
    data class Bool(val value: Boolean) : Json
    data object Null : Json
}

fun Json.Obj.string(key: String): String? = (fields[key] as? Json.Str)?.value
fun Json.Obj.number(key: String): Double? = (fields[key] as? Json.Num)?.value

/**
 * Parses JSON that may be cut off part-way, for example while the model is still typing it.
 * Everything that has arrived is returned: an unfinished string keeps the characters typed so
 * far, while a dangling key or value is dropped. Complete, valid JSON parses normally.
 * Returns null when nothing readable has arrived yet.
 */
fun parsePartialJson(src: String): Json? = PartialJsonReader(src).readValue()

private class PartialJsonReader(private val src: String) {
    private var i = 0

    private fun skipSpace() {
        while (i < src.length && src[i].isWhitespace()) i++
    }

    private fun isHex(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

    /** Always returns what has been read so far, even if the closing quote has not arrived. */
    private fun readString(): String {
        i++ // opening quote
        val out = StringBuilder()
        while (i < src.length) {
            val c = src[i++]
            if (c == '"') return out.toString()
            if (c != '\\') {
                out.append(c)
                continue
            }
            if (i >= src.length) return out.toString() // dangling backslash
            val next = src[i++]
            if (next != 'u') {
                out.append(
                    when (next) {
                        'n' -> '\n'
                        't' -> '\t'
                        'r' -> '\r'
                        'b' -> '\b'
                        'f' -> '\u000C'
                        else -> next
                    },
                )
                continue
            }
            val end = i + 4
            if (end <= src.length && (i until end).all { isHex(src[it]) }) {
                out.append(src.substring(i, end).toInt(16).toChar())
                i = end
            } else if (end > src.length) {
                i = src.length // \uXXXX is still arriving
                return out.toString()
            } else {
                out.append('u')
            }
        }
        return out.toString()
    }

    private fun readLiteral(): Json? {
        when {
            src.startsWith("true", i) -> { i += 4; return Json.Bool(true) }
            src.startsWith("false", i) -> { i += 5; return Json.Bool(false) }
            src.startsWith("null", i) -> { i += 4; return Json.Null }
        }
        var j = i
        if (j < src.length && src[j] == '-') j++
        val digitsStart = j
        while (j < src.length && src[j] in '0'..'9') j++
        if (j == digitsStart) {
            i++ // unrecognised or still-arriving character, skip it
            return null
        }
        if (j < src.length && src[j] == '.') {
            var k = j + 1
            while (k < src.length && src[k] in '0'..'9') k++
            if (k > j + 1) j = k
        }
        if (j < src.length && (src[j] == 'e' || src[j] == 'E')) {
            var k = j + 1
            if (k < src.length && (src[k] == '+' || src[k] == '-')) k++
            val expStart = k
            while (k < src.length && src[k] in '0'..'9') k++
            if (k > expStart) j = k
        }
        val value = src.substring(i, j).toDoubleOrNull()
        i = j
        return value?.let { Json.Num(it) }
    }

    private fun readObject(): Json {
        i++ // {
        val fields = LinkedHashMap<String, Json>()
        while (i < src.length) {
            skipSpace()
            if (i >= src.length) break
            val c = src[i]
            if (c == '}') { i++; break }
            if (c != '"') { i++; continue } // "," or a stray character
            val key = readString()
            skipSpace()
            if (i >= src.length || src[i] != ':') break // key is still arriving
            i++
            readValue()?.let { fields[key] = it }
        }
        return Json.Obj(fields)
    }

    private fun readArray(): Json {
        i++ // [
        val items = ArrayList<Json>()
        while (i < src.length) {
            skipSpace()
            if (i >= src.length) break
            val c = src[i]
            if (c == ']') { i++; break }
            if (c == ',') { i++; continue }
            readValue()?.let { items += it }
        }
        return Json.Arr(items)
    }

    fun readValue(): Json? {
        skipSpace()
        if (i >= src.length) return null
        return when (src[i]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> Json.Str(readString())
            else -> readLiteral()
        }
    }
}
