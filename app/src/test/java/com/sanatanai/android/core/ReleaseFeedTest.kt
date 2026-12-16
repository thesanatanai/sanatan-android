package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseFeedTest {
    private val repo = "thesanatanai/sanatan-android"
    private val hashA = "a".repeat(64)
    private val hashB = "b".repeat(64)

    private fun asset(name: String, hash: String? = null, host: String = "https://github.com/$repo/releases/download/t") =
        """{"name":"$name","size":4381779,"browser_download_url":"$host/$name"${if (hash != null) ""","digest":"sha256:$hash"""" else ""}}"""

    private fun release(
        tag: String,
        assets: List<String>,
        draft: Boolean = false,
        prerelease: Boolean = false,
    ) = """{"tag_name":"$tag","html_url":"https://github.com/$repo/releases/tag/$tag","draft":$draft,"prerelease":$prerelease,"assets":[${assets.joinToString(",")}]}"""

    private fun feed(vararg releases: String) = "[${releases.joinToString(",")}]"

    @Test
    fun readsAStableReleaseWithItsApkAndChecksums() {
        val body = feed(
            release("android-apk-v1.0.2", listOf(asset("sanatan-ai-1.0.2.apk", hashA), asset("SHA256SUMS.txt", hashB))),
        )
        val releases = parseReleases(body, repo)

        assertEquals(1, releases.size)
        val r = releases.single()
        assertEquals("1.0.2", r.version)
        assertEquals("android-apk-v1.0.2", r.tag)
        assertEquals("sanatan-ai-1.0.2.apk", r.apk.name)
        assertEquals(hashA, r.apk.sha256)
        assertEquals(4381779L, r.apk.size)
        assertEquals("SHA256SUMS.txt", r.checksums?.name)
        assertTrue(r.pageUrl.endsWith("/releases/tag/android-apk-v1.0.2"))
    }

    @Test
    fun skipsDraftsAndPreReleases() {
        val apk = listOf(asset("a.apk", hashA))
        val body = feed(
            release("android-apk-v1.0.5", apk, prerelease = true),
            release("android-apk-v1.0.4", apk, draft = true),
            release("android-apk-v1.0.3", apk),
        )
        assertEquals(listOf("1.0.3"), parseReleases(body, repo).map { it.version })
    }

    @Test
    fun skipsReleasesWithoutAVersionTagOrWithoutAnApk() {
        val body = feed(
            release("nightly", listOf(asset("a.apk", hashA))),
            release("android-apk-v1.0.9", listOf(asset("SHA256SUMS.txt", hashB))),
            release("android-apk-v1.0.1", listOf(asset("a.apk", hashA))),
        )
        assertEquals(listOf("1.0.1"), parseReleases(body, repo).map { it.version })
    }

    @Test
    fun refusesDownloadsFromAnywhereButThisRepository() {
        val elsewhere = asset("a.apk", hashA, host = "https://evil.example/thesanatanai/sanatan-android/releases/download/t")
        val otherRepo = asset("a.apk", hashA, host = "https://github.com/someone/else/releases/download/t")
        val http = asset("a.apk", hashA, host = "http://github.com/$repo/releases/download/t")
        for (bad in listOf(elsewhere, otherRepo, http)) {
            assertTrue(parseReleases(feed(release("android-apk-v1.0.2", listOf(bad))), repo).isEmpty())
        }
    }

    @Test
    fun ordersNewestVersionFirstAndPicksOnlyHigherOnes() {
        val apk = listOf(asset("a.apk", hashA))
        val body = feed(
            release("android-apk-v1.0.9", apk),
            release("android-apk-v1.0.57", apk),
            release("android-apk-v1.0.10", apk),
        )
        val releases = parseReleases(body, repo)
        assertEquals(listOf("1.0.57", "1.0.10", "1.0.9"), releases.map { it.version })

        assertEquals("1.0.57", newestUpdate(releases, "1.0.10")?.version)
        assertNull(newestUpdate(releases, "1.0.57"))
        assertNull(newestUpdate(releases, "2.0.0"))
    }

    @Test
    fun anUnexpectedAnswerYieldsNoReleases() {
        assertTrue(parseReleases("""{"message":"API rate limit exceeded"}""", repo).isEmpty())
        assertTrue(parseReleases("not json", repo).isEmpty())
        assertTrue(parseReleases("[]", repo).isEmpty())
    }

    @Test
    fun readsOnlyRealSha256Digests() {
        assertEquals(hashA, sha256FromDigest("sha256:$hashA"))
        assertEquals(hashA, sha256FromDigest("sha256:${hashA.uppercase()}"))
        assertNull(sha256FromDigest("sha1:$hashA"))
        assertNull(sha256FromDigest("sha256:abc"))
        assertNull(sha256FromDigest(hashA))
    }

    @Test
    fun findsTheRightLineInASumsFile() {
        val sums = "$hashA  sanatan-ai-1.0.2.apk\n$hashB *other.apk\n"
        assertEquals(hashA, checksumFor(sums, "sanatan-ai-1.0.2.apk"))
        assertEquals(hashB, checksumFor(sums, "other.apk"))
        assertNull(checksumFor(sums, "missing.apk"))
        assertNull(checksumFor("zz  sanatan-ai-1.0.2.apk", "sanatan-ai-1.0.2.apk"))
    }
}
