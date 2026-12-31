package com.sanatanai.main.core

/** Where [query] starts in [text], ignoring case. Matches do not overlap. */
fun matchStarts(text: String, query: String): List<Int> {
    if (query.isBlank()) return emptyList()
    return generateSequence(text.indexOf(query, ignoreCase = true).takeIf { it >= 0 }) { at ->
        text.indexOf(query, at + query.length, ignoreCase = true).takeIf { it >= 0 }
    }.toList()
}

/** The searchable pieces of a reply. It leaves out what the chat page does not search, so both count alike. */
fun searchSegments(markdown: String): List<String> = plainLines(markdown, code = true)
