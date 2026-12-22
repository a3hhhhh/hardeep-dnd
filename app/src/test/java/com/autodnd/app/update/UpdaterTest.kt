package com.autodnd.app.update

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
    fun `checkLatest with invalid repo never touches the network`() {
        var called = false
        val result = Updater.checkLatest("not a repo") { called = true; 200 to "{}" }
        assertFalse(called)
        assertTrue(result is Updater.CheckResult.Failed)
    }

    @Test
    fun `checkLatest parses latest release fields`() {
        val body = """{"tag_name":"v2.2.0","name":"Release 2.2","html_url":"https://github.com/o/r/releases/tag/v2.2.0"}"""
        val result = Updater.checkLatest("o/r") { 200 to body }
        assertTrue(result is Updater.CheckResult.Found)
        val found = (result as Updater.CheckResult.Found).release
        assertEquals("v2.2.0", found.tag)
        assertEquals("Release 2.2", found.name)
        assertEquals("https://github.com/o/r/releases/tag/v2.2.0", found.pageUrl)
    }

    @Test
    fun `checkLatest reports http errors`() {
        val result = Updater.checkLatest("o/r") { 404 to "{}" }
        assertTrue(result is Updater.CheckResult.Failed)
        assertTrue((result as Updater.CheckResult.Failed).message.contains("404"))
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
