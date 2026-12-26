package com.streamtube.app

import com.streamtube.app.data.update.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    private val sha = "a".repeat(64)
    private fun asset(name: String, repo: String = "me/tube", digest: String? = "sha256:$sha") =
        """{"name":"$name","size":10,"browser_download_url":"https://github.com/$repo/releases/download/v/$name","digest":${digest?.let { "\"$it\"" }}}"""
    private fun release(tag: String, vararg assets: String, extra: String = "") = """{"tag_name":"$tag","body":"## New\n- **Faster**"$extra,"assets":[${assets.joinToString(",")}]}"""
    private fun pick(vararg releases: String, current: String = "1.0.0") = AppUpdater.pick("[${releases.joinToString(",")}]", "me/tube", current, listOf("arm64-v8a", "armeabi-v7a"))

    @Test fun stableUpgradeTo211() {
        val phone = "BBM-Tube-2.0.11.apk"
        val tv = "BBM-Tube-Android-TV-2.0.11.apk"
        val both = release("v2.0.11", asset(phone), asset(tv))
        val previous = release("v2.0.7+208", asset("BBM-Tube-2.0.7.apk"))
        assertEquals(phone, pick(previous, both, current = "2.0.7")?.apkName)
        assertEquals(tv, AppUpdater.pick("[$previous,$both]", "me/tube", "2.0.7", listOf("arm64-v8a"), true)?.apkName)
        assertEquals(phone, pick(previous, both, current = "2.0.10")?.apkName)
        assertNull(pick(previous, both, current = "2.0.11"))
        assertEquals(0, AppUpdater.compareVersions("2.0.7+208", "2.0.7"))
        val broken = asset("BBM-Tube-2.0.11-arm64-v8a.apk", digest = null)
        assertEquals(phone, pick(release("v2.0.11", broken, asset(phone)))?.apkName)
    }

    @Test fun tenComesAfterNineAndUpdatesDoNotDowngrade() {
        val next = release("v2.10.0", asset("BBM-Tube-2.10.0.apk"))
        assertEquals("2.10.0", pick(next, current = "2.9.9")?.version)
        assertNull(pick(next, current = "2.10.0"))
        assertNull(pick(next, current = "2.11.0"))
    }

    @Test fun picksTheNewestReleaseForThisPhone() {
        val r = pick(
            release("v1.1.0", asset("BBM-Tube-1.1.0.apk")),
            release("v1.10.0", asset("BBM-Tube-1.10.0-x86_64.apk"), asset("BBM-Tube-1.10.0-arm64-v8a.apk"), asset("BBM-Tube-Setup-1.10.0.exe")),
            release("v1.9.0", asset("BBM-Tube-1.9.0.apk")),
        )!!
        assertEquals("1.10.0", r.version)
        assertEquals("BBM-Tube-1.10.0-arm64-v8a.apk", r.apkName)
        assertEquals(listOf("Faster"), AppUpdater.changes(r.notes).map { it.title })
    }

    @Test fun phonesAndTelevisionsEachGetTheirOwnFile() {
        val both = release("v2.0.0", asset("BBM-Tube-2.0.0.apk"), asset("BBM-Tube-Android-TV-2.0.0.apk"))
        val abis = listOf("arm64-v8a", "armeabi-v7a")
        assertEquals("BBM-Tube-2.0.0.apk", AppUpdater.pick("[$both]", "me/tube", "1.0.0", abis)!!.apkName)
        assertEquals("BBM-Tube-Android-TV-2.0.0.apk", AppUpdater.pick("[$both]", "me/tube", "1.0.0", abis, television = true)!!.apkName)
        assertNull("no TV file", AppUpdater.pick("[${release("v2.0.0", asset("BBM-Tube-2.0.0.apk"))}]", "me/tube", "1.0.0", abis, television = true))
    }

    @Test fun leavesOutWhatMustNotBeInstalled() {
        assertNull("the same version", pick(release("v1.0.0", asset("a-1.0.0.apk"))))
        assertNull("a draft", pick(release("v2.0.0", asset("a-2.0.0.apk"), extra = ",\"draft\":true")))
        assertNull("a test version", pick(release("v2.0.0", asset("a-2.0.0.apk"), extra = ",\"prerelease\":true")))
        assertNull("no checksum", pick(release("v2.0.0", asset("a-2.0.0.apk", digest = null))))
        assertNull("another repository's file", pick(release("v2.0.0", asset("a-2.0.0.apk", repo = "evil/tube"))))
        assertNull("a Windows-only release", pick(release("v2.0.0", asset("Setup-2.0.0.exe"))))
        assertNull("another processor", pick(release("v2.0.0", asset("a-2.0.0-x86_64.apk"))))
    }

    @Test fun onlyThisAppWithThisKeyAndNewerIsAccepted() {
        fun check(pkg: String?, code: Long, key: Set<String>) = AppUpdater.problemWith(pkg, code, key, "app.bbm.tube", 100, setOf("k1"))
        assertNull(check("app.bbm.tube", 101, setOf("k1")))
        assertNotNull(check("app.bbm.tube", 100, setOf("k1")))
        assertNotNull(check("app.bbm.tube", 101, setOf("k2")))
        assertNotNull(check("app.bbm.tube", 101, emptySet()))
        assertNotNull(check("other.app", 101, setOf("k1")))
        assertNotNull(check(null, 0, emptySet()))
    }

    @Test fun readsTheRepositoryHoweverItIsTyped() {
        for (t in listOf("me/tube", " https://github.com/me/tube ", "github.com/me/tube.git", "https://github.com/me/tube/releases")) assertEquals("me/tube", AppUpdater.cleanRepo(t))
        for (t in listOf("", "tube", "https://example.com/me/tube", "me/tu be")) assertNull(t, AppUpdater.cleanRepo(t))
        assertTrue(AppUpdater.compareVersions("v1.2", "1.1.9") > 0)
    }
}
