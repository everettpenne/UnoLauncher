package com.jake.duolauncher

import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    @Test fun versionNamesOrderNumericallyThenBySuffix() {
        assertTrue(compareVersionNames("0.16.10-uno01", "0.16.9-uno01") > 0)
        assertTrue(compareVersionNames("0.16.9-uno01", "0.16.9-uno01") == 0)
        assertTrue(compareVersionNames("0.16.9", "0.16.9-uno01") < 0)
        assertTrue(compareVersionNames("1.0.0", "0.16.9-uno01") > 0)
        assertTrue(compareVersionNames("0.17.0", "0.16.9-uno01") > 0)
        assertTrue(compareVersionNames("0.9.10", "0.9.9") > 0)
        assertTrue(compareVersionNames("garbage", "0.16.9-uno01") < 0)
    }

    @Test fun releasesJsonParsesApkAndChecksumUrls() {
        val json = """
            [
              {
                "tag_name": "v0.16.10-uno01",
                "name": "Uno Launcher 0.16.10-uno01",
                "published_at": "2026-10-20T01:02:03Z",
                "assets": [
                  {"name": "SHA256SUMS.txt", "browser_download_url": "https://example.com/sums"},
                  {"name": "UnoLauncher-0.16.10-uno01-release.apk", "browser_download_url": "https://example.com/apk"},
                  {"name": "UnoLauncher-0.16.10-uno01-source.tar.gz", "browser_download_url": "https://example.com/src"}
                ]
              },
              {
                "tag_name": "v0.16.9-uno01",
                "name": "Uno Launcher 0.16.9-uno01",
                "published_at": "2026-10-06T01:02:03Z",
                "assets": [{"name": "UnoLauncher-0.16.9-uno01-release.apk", "browser_download_url": "https://example.com/apk9"}]
              }
            ]
        """.trimIndent()
        val releases = parseReleases(json)
        assertEquals(2, releases.size)
        val newest = releases[0]
        assertEquals("0.16.10-uno01", newest.tag)
        assertEquals("https://example.com/apk", newest.apkUrl)
        assertEquals("https://example.com/sums", newest.sumsUrl)
        assertEquals("2026-10-20", newest.publishedAt)
        assertEquals("0.16.9-uno01", releases[1].tag)
        assertNull(releases[1].sumsUrl)
    }

    @Test fun checksumLinesResolveByApkName() {
        val sums = """
            662f5587d881b55445773ae74199b440a03b1019d908c05b8dd74faee68165be  UnoLauncher-0.16.1-uno01-release.apk
            c3cdbfda835e8a679ebf06b291d038b70c09a792318e800cdfe2a11752de56e2  UnoLauncher-0.16.1-uno01-source.tar.gz
        """.trimIndent()
        assertEquals("662f5587d881b55445773ae74199b440a03b1019d908c05b8dd74faee68165be",
            expectedShaFor(sums, "UnoLauncher-0.16.1-uno01-release.apk"))
        assertEquals("c3cdbfda835e8a679ebf06b291d038b70c09a792318e800cdfe2a11752de56e2",
            expectedShaFor(sums, "UnoLauncher-0.16.1-uno01-source.tar.gz"))
        assertNull(expectedShaFor(sums, "UnoLauncher-0.16.2-uno01-release.apk"))
    }

    private val labCert = com.jake.duolauncher.search.LabTrust.CERT_SHA256
    private val lab = UpdateTarget.LAB

    @Test fun unoLabsDownloadFitsItsOwnLimitAndNotTheLaunchers() {
        val labApk = 218_086_537L // Uno Lab 0.4.0
        assertTrue(labApk > UpdateTarget.SELF.maxApkBytes)
        assertTrue(labApk < lab.maxApkBytes)
    }

    @Test fun twoAppsNeverShareADownloadedFileOrSettings() {
        assertEquals("0.165.0-uno01.apk", UpdateTarget.SELF.fileName("0.165.0-uno01"))
        assertEquals("lab-0.4.1.apk", lab.fileName("0.4.1"))
        assertNotEquals(UpdateTarget.SELF.fileName("0.4.1"), lab.fileName("0.4.1"))
        assertNotEquals(UpdateTarget.SELF.prefs, lab.prefs)
        assertNotEquals(UpdateTarget.SELF.releasesUrl, lab.releasesUrl)
        assertEquals("com.everettpenne.unolab", lab.packageName)
    }

    @Test fun aLabUpdateMustBeLabSignedWithLabsOwnKey() {
        val pkg = "com.everettpenne.unolab"
        assertNull(UpdateRules.refusal(pkg, pkg, setOf(labCert), setOf(labCert), lab.trusted))
        // Another app's APK published as the release.
        assertNotNull(UpdateRules.refusal(pkg, "com.jake.duolauncher", setOf(labCert), setOf(labCert), lab.trusted))
        assertNotNull(UpdateRules.refusal(pkg, null, setOf(labCert), setOf(labCert), lab.trusted))
        // Signed with a different key from the installed copy.
        assertNotNull(UpdateRules.refusal(pkg, pkg, setOf(labCert), setOf("ab".repeat(32)), lab.trusted))
        // The installed copy and the download agree, but neither is Lab's pinned key (a look-alike already on the phone).
        assertNotNull(UpdateRules.refusal(pkg, pkg, setOf("ab".repeat(32)), setOf("ab".repeat(32)), lab.trusted))
        // An extra signer, or nothing installed to compare with.
        assertNotNull(UpdateRules.refusal(pkg, pkg, setOf(labCert), setOf(labCert, "ab".repeat(32)), lab.trusted))
        assertNotNull(UpdateRules.refusal(pkg, pkg, emptySet(), setOf(labCert), lab.trusted))
    }

    @Test fun theLaunchersOwnUpdateStillNeedsTheSameKeyAndPackage() {
        val pkg = "com.jake.duolauncher"
        assertNull(UpdateRules.refusal(pkg, pkg, setOf("cd".repeat(32)), setOf("cd".repeat(32)), UpdateTarget.SELF.trusted))
        assertNotNull(UpdateRules.refusal(pkg, pkg, setOf("cd".repeat(32)), setOf("ef".repeat(32)), UpdateTarget.SELF.trusted))
        assertNotNull(UpdateRules.refusal(pkg, "com.everettpenne.unolab", setOf("cd".repeat(32)), setOf("cd".repeat(32)), UpdateTarget.SELF.trusted))
    }

    @Test fun onlyANewerReleaseIsOffered() {
        fun release(tag: String) = UnoRelease(tag, "Uno Lab $tag", "2026-12-14", "https://example.com/UnoLab-$tag.apk", "https://example.com/sums")
        assertEquals("0.4.1", UpdateRules.newer(listOf(release("0.4.1"), release("0.4.0")), "0.4.0")?.tag)
        assertNull(UpdateRules.newer(listOf(release("0.4.0"), release("0.3.10")), "0.4.0"))
        assertNull(UpdateRules.newer(listOf(release("0.4.0")), "0.4.1"))
        assertNull(UpdateRules.newer(emptyList(), "0.4.0"))
        // Not installed: nothing to update.
        assertNull(UpdateRules.newer(listOf(release("0.4.1")), ""))
        assertTrue(compareVersionNames("0.4.0", "0.3.10") > 0)
    }

    @Test fun aDownloadThatIsNowInstalledIsNoLongerKept() {
        assertEquals("0.4.1", UpdateRules.spentTag("lab-0.4.1.apk", "lab-", "0.4.1"))
        assertEquals("0.4.0", UpdateRules.spentTag("lab-0.4.0.apk", "lab-", "0.4.1"))
        // Still waiting to be installed.
        assertNull(UpdateRules.spentTag("lab-0.4.1.apk", "lab-", "0.4.0"))
        // The launcher's own downloads, another file, and no installed copy to compare with.
        assertNull(UpdateRules.spentTag("0.165.0-uno01.apk", "lab-", "0.4.1"))
        assertNull(UpdateRules.spentTag("0.165.0-uno01.apk", "", "0.165.0-uno01"))
        assertNull(UpdateRules.spentTag("lab-0.4.1.txt", "lab-", "0.4.1"))
        assertNull(UpdateRules.spentTag("lab-0.4.1.apk", "lab-", ""))
    }
}
