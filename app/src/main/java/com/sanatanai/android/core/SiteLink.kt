package com.sanatanai.android.core

import java.net.URI
import java.net.URISyntaxException

private const val SITE_HOST = "sanatan.shivam.click"

/** `/app/{id}`. Ids are UUIDs; anything else that could change the meaning of an API path is refused. */
private val CHAT_PATH = Regex("/app/([A-Za-z0-9_-]{1,128})/?")

/**
 * The chat a site link names (`https://sanatan.shivam.click/app/{id}`), or null for any other address,
 * including the plain `/app`. Any app can send this one a link, so it is checked here too and not
 * left to the manifest's filter.
 */
fun chatIdFromLink(link: String?): String? {
    val uri = try {
        URI(link ?: return null)
    } catch (e: URISyntaxException) {
        return null
    }
    if (!"https".equals(uri.scheme, ignoreCase = true) || !SITE_HOST.equals(uri.host, ignoreCase = true)) return null
    return CHAT_PATH.matchEntire(uri.rawPath.orEmpty())?.groupValues?.get(1)
}
