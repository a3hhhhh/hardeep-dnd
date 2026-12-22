package com.autodnd.app.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * THE ONLY network code in this app.
 *
 * Two operations, both to GitHub only, both only when the user taps a button:
 *  - [checkLatest]: latest release of the user's configured repo.
 *  - [ping]: connectivity test against api.github.com (HTTP code + latency).
 *
 * No analytics, no ads, no crash reporting, no telemetry — ever.
 * The repository is NOT hardcoded: the user types their own "owner/repo"
 * in Preferences; it is stored on-device only, and when the field is empty
 * (default) / update checks are disabled, this code path never runs and
 * the app makes zero network calls.
 *
 * The HTTP fetch is injected ([Fetcher]) so all of the above decision logic
 * is unit-testable on the JVM without touching the real network.
 */
object Updater {

    /** Performs one GET and returns (HTTP status, body). Throws on IO failure. */
    fun interface Fetcher {
        @Throws(IOException::class)
        fun fetch(url: String): Pair<Int, String>
    }

    private val httpFetcher = Fetcher { url ->
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AutoDND")
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            code to body
        } finally {
            conn.disconnect()
        }
    }

    data class ReleaseInfo(val tag: String, val name: String, val pageUrl: String)

    sealed interface CheckResult {
        data class Found(val release: ReleaseInfo) : CheckResult
        data class Failed(val message: String) : CheckResult
    }

    data class PingResult(
        val ok: Boolean,
        val httpCode: Int?,
        val elapsedMs: Long,
        val message: String
    )

    /** e.g. "octocat/auto-dnd" — leading/trailing spaces and ".git" tolerated. */
    fun normalizeRepo(input: String): String? {
        val cleaned = input.trim()
            .removePrefix("https://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = cleaned.split("/")
        if (parts.size != 2) return null
        val (owner, repo) = parts
        val valid = Regex("[A-Za-z0-9_.-]+")
        return if (valid.matches(owner) && valid.matches(repo)) "$owner/$repo" else null
    }

    fun releasesPageUrl(repo: String): String = "https://github.com/$repo/releases"

    /**
     * Connectivity test: one GET to https://api.github.com/ .
     * Blocking I/O — call from a background dispatcher only.
     */
    fun ping(fetcher: Fetcher = httpFetcher): PingResult {
        val startNs = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - startNs) / 1_000_000
        return try {
            val (code, _) = fetcher.fetch("https://api.github.com/")
            val ms = elapsedMs()
            if (code in 200..299) {
                PingResult(true, code, ms, "Connected to api.github.com — HTTP $code in $ms ms")
            } else {
                PingResult(false, code, ms, "api.github.com returned HTTP $code in $ms ms")
            }
        } catch (e: UnknownHostException) {
            PingResult(false, null, elapsedMs(), "No internet / DNS failed (${e.message ?: "unknown host"})")
        } catch (e: SocketTimeoutException) {
            PingResult(false, null, elapsedMs(), "Timed out reaching api.github.com (${e.message ?: "timeout"})")
        } catch (e: Exception) {
            PingResult(false, null, elapsedMs(), "Connection failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * Latest release of [repo] from the GitHub Releases API.
     * Blocking I/O — call from a background dispatcher only.
     */
    fun checkLatest(repo: String, fetcher: Fetcher = httpFetcher): CheckResult {
        val normalized = normalizeRepo(repo)
            ?: return CheckResult.Failed("Enter your GitHub repo like: your-username/your-repo")
        return try {
            val (code, body) = fetcher.fetch("https://api.github.com/repos/$normalized/releases/latest")
            if (code !in 200..299) {
                return CheckResult.Failed("GitHub returned HTTP $code (no release yet, or wrong repo name?)")
            }
            val tag = extractJsonString(body, "tag_name").ifBlank { "?" }
            val name = extractJsonString(body, "name").ifBlank { tag }
            val pageUrl = extractJsonString(body, "html_url").ifBlank { releasesPageUrl(normalized) }
            CheckResult.Found(ReleaseInfo(tag, name, pageUrl))
        } catch (e: Exception) {
            CheckResult.Failed("Could not reach GitHub: ${e.message ?: "network error"}")
        }
    }

    /** Minimal extractor for one flat string field of a JSON object (no JSON lib needed). */
    internal fun extractJsonString(body: String, field: String): String {
        val match = Regex("\"${Regex.escape(field)}\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            .find(body) ?: return ""
        return match.groupValues[1]
            .replace("\\/", "/")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }
}
