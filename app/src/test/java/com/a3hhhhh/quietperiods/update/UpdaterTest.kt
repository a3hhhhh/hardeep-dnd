package com.a3hhhhh.quietperiods.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Tests for the app's only network code, using a fake [Updater.Fetcher]
 * so no test ever touches the real internet.
 */
class UpdaterTest {

    @Test
    fun `normalizeRepo accepts owner-slash-repo and rejects junk`() {
        assertEquals("octocat/auto-dnd", Updater.normalizeRepo("octocat/auto-dnd"))
        assertEquals("octocat/auto-dnd", Updater.normalizeRepo(" https://github.com/octocat/auto-dnd.git "))
        assertEquals(null, Updater.normalizeRepo(""))
        assertEquals(null, Updater.normalizeRepo("just-a-repo"))
        assertEquals(null, Updater.normalizeRepo("a/b/c"))
        assertEquals(null, Updater.normalizeRepo("bad owner/repo!"))
    }

    @Test
    fun `checkForUpdate with invalid repo never touches the network`() {
        var called = false
        val result = Updater.checkForUpdate("not a repo") { called = true; 200 to "{}" }
        assertFalse(called)
        assertTrue(result is Updater.UpdateCheck.Failed)
    }

    @Test
    fun `checkForUpdate parses the JSON manifest`() {
        val manifest = """{"versionName":"2.4.0","versionCode":5,"apkUrl":"https://example.com/a.apk","notes":"Bug fixes","pageUrl":"https://example.com/rel"}"""
        val result = Updater.checkForUpdate("o/r") { url ->
            if (url.contains("latest.json")) 200 to manifest else 404 to ""
        }
        assertTrue(result is Updater.UpdateCheck.Found)
        val info = (result as Updater.UpdateCheck.Found).info
        assertEquals("2.4.0", info.versionName)
        assertEquals(5, info.versionCode)
        assertEquals("https://example.com/a.apk", info.downloadUrl)
        assertEquals("Bug fixes", info.notes)
    }

    @Test
    fun `checkForUpdate falls back to releases API without manifest`() {
        val api = """{"tag_name":"v2.4.0","name":"Release 2.4","html_url":"https://github.com/o/r/releases/tag/v2.4.0","browser_download_url":"https://example.com/a.apk"}"""
        val result = Updater.checkForUpdate("o/r") { url ->
            if (url.contains("latest.json")) 404 to "" else 200 to api
        }
        assertTrue(result is Updater.UpdateCheck.Found)
        val info = (result as Updater.UpdateCheck.Found).info
        assertEquals("2.4.0", info.versionName)
        assertEquals("https://example.com/a.apk", info.downloadUrl)
    }

    @Test
    fun `checkForUpdate reports http errors when both sources fail`() {
        val result = Updater.checkForUpdate("o/r") { 404 to "{}" }
        assertTrue(result is Updater.UpdateCheck.Failed)
        assertTrue((result as Updater.UpdateCheck.Failed).message.contains("404"))
    }

    @Test
    fun `isNewerTag compares ignoring the v prefix`() {
        assertTrue(Updater.isNewerTag("v2.4.0", "2.3.0"))
        assertFalse(Updater.isNewerTag("v2.3.0", "2.3.0"))
        assertFalse(Updater.isNewerTag("2.3.0", "2.3.0"))
        assertFalse(Updater.isNewerTag("v2.4.0", ""))
    }

    @Test
    fun `manifest url is derived from the user repo, never hardcoded`() {
        assertEquals(
            "https://raw.githubusercontent.com/someone/somerepo/HEAD/latest.json",
            Updater.manifestUrl("someone/somerepo")
        )
    }

    @Test
    fun `ping succeeds on http 200 and reports latency`() {
        val result = Updater.ping { 200 to "{}" }
        assertTrue(result.ok)
        assertEquals(200, result.httpCode)
        assertTrue(result.elapsedMs >= 0)
    }

    @Test
    fun `ping reports non-200 http codes`() {
        val result = Updater.ping { 503 to "" }
        assertFalse(result.ok)
        assertEquals(503, result.httpCode)
    }

    @Test
    fun `ping distinguishes dns failure and timeout`() {
        val dns = Updater.ping { throw UnknownHostException("api.github.com") }
        assertFalse(dns.ok)
        assertTrue(dns.message.contains("DNS"))

        val timeout = Updater.ping { throw SocketTimeoutException("timed out") }
        assertFalse(timeout.ok)
        assertTrue(timeout.message.contains("Timed out"))
    }
}
