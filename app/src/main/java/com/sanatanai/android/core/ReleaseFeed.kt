package com.sanatanai.android.core

/** One downloadable file attached to a GitHub release. [sha256] is the lowercase hex digest GitHub reports, when it does. */
data class ReleaseAsset(val name: String, val url: String, val size: Long, val sha256: String?)

/** A stable release of the app that has an APK attached. [version] is normalised, for example `1.0.57`. */
data class AppRelease(
    val tag: String,
    val version: String,
    val pageUrl: String,
    val apk: ReleaseAsset,
    val checksums: ReleaseAsset?,
)

private val SHA256 = Regex("^[0-9a-f]{64}$")
private const val CHECKSUMS_FILE = "SHA256SUMS.txt"

/**
 * Reads the answer of GitHub's `GET /repos/{owner}/{repo}/releases` and returns the releases the app may
 * install, newest version first.
 *
 * Drafts and pre-releases are skipped, so only what GitHub shows as a stable release counts. A release is
 * also skipped when its tag is not a version, when it has no `.apk`, or when the APK's download address is
 * not an `https://github.com/<repo>/releases/download/…` link of this very repository. That last rule is
 * what keeps a tampered or mistaken release from pointing the app at some other server.
 */
fun parseReleases(body: String, repo: String): List<AppRelease> {
    val list = (parsePartialJson(body) as? Json.Arr)?.items.orEmpty()
    val downloadPrefix = "https://github.com/$repo/releases/download/"
    return list.mapNotNull { item ->
        val release = item as? Json.Obj ?: return@mapNotNull null
        if (release.bool("draft") || release.bool("prerelease")) return@mapNotNull null

        val tag = release.string("tag_name") ?: return@mapNotNull null
        val version = ReleaseVersion.normalize(tag) ?: return@mapNotNull null

        val assets = (release.fields["assets"] as? Json.Arr)?.items.orEmpty().mapNotNull { asset ->
            val obj = asset as? Json.Obj ?: return@mapNotNull null
            val name = obj.string("name") ?: return@mapNotNull null
            val url = obj.string("browser_download_url") ?: return@mapNotNull null
            if (!url.startsWith(downloadPrefix)) return@mapNotNull null
            ReleaseAsset(
                name = name,
                url = url,
                size = obj.number("size")?.toLong() ?: 0L,
                sha256 = obj.string("digest")?.let(::sha256FromDigest),
            )
        }
        val apk = assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: return@mapNotNull null

        AppRelease(
            tag = tag,
            version = version,
            pageUrl = release.string("html_url").orEmpty(),
            apk = apk,
            checksums = assets.firstOrNull { it.name == CHECKSUMS_FILE },
        )
    }.sortedWith { a, b -> ReleaseVersion.compare(ReleaseVersion.parse(b.version)!!, ReleaseVersion.parse(a.version)!!) }
}

/** The newest release that is higher than [currentVersion], or null when the app is up to date. */
fun newestUpdate(releases: List<AppRelease>, currentVersion: String): AppRelease? =
    releases.firstOrNull { ReleaseVersion.isNewer(it.version, currentVersion) }

/** `"sha256:ab12…"` as lowercase hex, or null when it is not a SHA-256 digest. */
internal fun sha256FromDigest(digest: String): String? =
    digest.removePrefix("sha256:").lowercase().takeIf { digest.startsWith("sha256:") && SHA256.matches(it) }

/**
 * Finds [fileName] in the text of a `SHA256SUMS.txt` file, whose lines look like
 * `<64 hex digits>  <file name>` (a `*` before the name marks binary mode). Returns lowercase hex.
 */
fun checksumFor(sums: String, fileName: String): String? =
    sums.lineSequence().firstNotNullOfOrNull { line ->
        val parts = line.trim().split(Regex("\\s+"), limit = 2)
        if (parts.size != 2) return@firstNotNullOfOrNull null
        val hash = parts[0].lowercase()
        if (parts[1].removePrefix("*") == fileName && SHA256.matches(hash)) hash else null
    }

private fun Json.Obj.bool(key: String): Boolean = (fields[key] as? Json.Bool)?.value ?: false
