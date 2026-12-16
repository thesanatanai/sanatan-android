package com.sanatanai.android.core

import kotlin.math.abs

/** `<gita>[heading][shloka][meaning]</gita>` */
data class Gita(val heading: String, val shloka: String, val meaning: String)

/** One entry of a `<timeline>` block. */
data class TimelineItem(val time: String?, val heading: String?, val text: String?)

/** A `<meter>` as the model writes it. Defaults follow the HTML meter element. */
data class MeterSpec(
    val value: Double,
    val min: Double = 0.0,
    val max: Double = 1.0,
    val low: Double? = null,
    val high: Double? = null,
    val optimum: Double? = null,
)

enum class MeterLevel { Good, Warning, Bad }

private val NEWLINE_ESCAPE = Regex("""\\+n""")

/** The model writes a line break inside a shloka as a literal backslash-n. */
internal fun unescapeNewlines(text: String): String = text.replace(NEWLINE_ESCAPE, "\n").trim()

/**
 * Reads up to three `[...]` groups. The last group may still be unterminated while the reply
 * is streaming, so what has arrived is shown instead of an error.
 */
fun parseGita(raw: String): Gita? {
    val groups = ArrayList<String>(3)
    var i = 0
    while (groups.size < 3) {
        while (i < raw.length && raw[i].isWhitespace()) i++
        if (i >= raw.length || raw[i] != '[') break
        val end = raw.indexOf(']', i + 1)
        if (end < 0) {
            groups += raw.substring(i + 1)
            break
        }
        groups += raw.substring(i + 1, end)
        i = end + 1
    }
    if (groups.isEmpty()) return null
    val heading = unescapeNewlines(groups[0])
    val shloka = unescapeNewlines(groups.getOrElse(1) { "" })
    val meaning = unescapeNewlines(groups.getOrElse(2) { "" })
    if (heading.isBlank() && shloka.isBlank()) return null
    return Gita(heading, shloka, meaning)
}

/**
 * Reads the JSON array inside `<timeline>`. Partial JSON is accepted so the timeline grows
 * block by block while it streams. Returns null when the content is not a JSON array.
 */
fun parseTimeline(raw: String): List<TimelineItem>? {
    val start = raw.indexOf('[')
    if (start < 0) return null
    val array = parsePartialJson(raw.substring(start)) as? Json.Arr ?: return null
    return array.items
        .filterIsInstance<Json.Obj>()
        .sortedBy { it.number("index") ?: Double.POSITIVE_INFINITY } // still-typing blocks go last
        .map { TimelineItem(it.text("time"), it.text("heading"), it.text("text")) }
}

private fun Json.Obj.text(key: String): String? = when (val v = fields[key]) {
    is Json.Str -> v.value
    is Json.Num -> if (v.value % 1.0 == 0.0) v.value.toLong().toString() else v.value.toString()
    else -> null
}?.takeIf { it.isNotBlank() }

private val ATTRIBUTE = Regex("""([A-Za-z][\w-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>/]+))""")

/** Reads `name="value"` pairs out of the inside of a tag. Names are lower-cased. */
internal fun parseAttributes(tagBody: String): Map<String, String> =
    ATTRIBUTE.findAll(tagBody).associate { m ->
        val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value.orEmpty()
        m.groupValues[1].lowercase() to value
    }

internal fun meterFrom(attributes: Map<String, String>): MeterSpec {
    fun num(key: String) = attributes[key]?.trim()?.toDoubleOrNull()
    val min = num("min") ?: 0.0
    val max = num("max") ?: 1.0
    return MeterSpec(
        value = num("value") ?: min,
        min = min,
        max = if (max > min) max else min + 1.0,
        low = num("low"),
        high = num("high"),
        optimum = num("optimum"),
    )
}

/** How full the gauge is, between 0 and 1. */
fun MeterSpec.fraction(): Float = (((value - min) / (max - min)).coerceIn(0.0, 1.0)).toFloat()

/** The HTML meter rule: compare the zone the value is in with the zone the optimum is in. */
fun MeterSpec.level(): MeterLevel {
    val lowEdge = (low ?: min).coerceIn(min, max)
    val highEdge = (high ?: max).coerceIn(lowEdge, max)
    val best = (optimum ?: ((min + max) / 2)).coerceIn(min, max)
    fun zone(v: Double) = if (v < lowEdge) 0 else if (v > highEdge) 2 else 1
    return when (abs(zone(value) - zone(best))) {
        0 -> MeterLevel.Good
        1 -> MeterLevel.Warning
        else -> MeterLevel.Bad
    }
}
