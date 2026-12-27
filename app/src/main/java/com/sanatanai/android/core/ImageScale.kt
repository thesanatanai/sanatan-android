package com.sanatanai.android.core

import kotlin.math.max
import kotlin.math.roundToInt

/** The size an image gets so its long side is at most [limit]. Smaller images keep theirs. */
fun fitWithin(width: Int, height: Int, limit: Int): Pair<Int, Int> {
    val long = max(width, height)
    if (long <= limit) return width to height
    val scale = limit.toDouble() / long
    return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
}
