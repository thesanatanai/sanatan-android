package com.sanatanai.android.core

private val UNSAFE = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]+")
private val SPACES = Regex("\\s+")
private const val MAX_NAME = 60

/** The name suggested for an exported chat: its title, without the characters file systems refuse. */
fun chatFileName(title: String): String {
    val clean = title.replace(UNSAFE, " ").replace(SPACES, " ").trimStart('.', ' ')
    // Cut by code points, so an emoji is never halved.
    val end = if (clean.codePointCount(0, clean.length) > MAX_NAME) clean.offsetByCodePoints(0, MAX_NAME) else clean.length
    val name = clean.substring(0, end).trimEnd('.', ' ')
    return "${name.ifEmpty { "chat" }}.sanatan.json"
}
