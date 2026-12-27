package app.congressnavi.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    @Test
    fun parseRelease_completeManifest_hasEveryField() {
        assertEquals(
            Release(6, "0.0.6", 34, apkBytes.size.toLong(), sha256(apkBytes), "Faster"),
            parseRelease(manifest()),
        )
    }

    @Test
    fun parseRelease_notesMissing_isStillARelease() {
        assertEquals("Faster", parseRelease(manifest(notes = "\" Faster \""))?.notes)
        assertEquals("", parseRelease(manifest().replace("\"notes\"", "\"other\""))?.notes)
    }

    @Test
    fun parseRelease_endlessNotes_areCut() {
        val notes = parseRelease(manifest(notes = "\"${"a".repeat(50_000)}\""))?.notes

        assertEquals(2_000, notes?.length)
    }

    @Test
    fun parseRelease_nothingSensible_isNull() {
        listOf(
            "",
            "<html>Please log in</html>",
            "[]",
            "{}",
            manifest(versionCode = "0"),
            manifest(versionCode = "99999999999"),
            manifest(minSdk = "0"),
            manifest(size = "0"),
            manifest(size = "-1"),
            manifest(size = "9999999999"),
            manifest(sha256 = "abc"),
            manifest(sha256 = sha256(apkBytes).uppercase()),
        ).forEach { assertNull(it, parseRelease(it)) }
    }

    @Test
    fun parseRelease_versionNameUnfitForAnAddress_isNull() {
        listOf("", "6", "0.0.6/../../../other/repo", "0.0.6 ", "0.0.6?a", "0.0.6-beta", "..", "%2e%2e").forEach {
            assertNull(it, parseRelease(manifest(versionName = it)))
        }
    }

    @Test
    fun isUpdateFor_onlyNewerVersionsThatRunHere() {
        val release = release(versionCode = "6", minSdk = "34")

        assertTrue(release.isUpdateFor(installedVersionCode = 5, sdk = 34))
        assertFalse("same version", release.isUpdateFor(installedVersionCode = 6, sdk = 34))
        assertFalse("downgrade", release.isUpdateFor(installedVersionCode = 7, sdk = 34))
        assertFalse("device too old", release.isUpdateFor(installedVersionCode = 5, sdk = 33))
    }
}
