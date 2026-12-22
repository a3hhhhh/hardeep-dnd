package com.a3hhhhh.quietperiods.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * THE ONLY network code in this app. No analytics, no ads, no crash
 * reporting, no telemetry — ever.
 *
 * Update flow (pull, not push — GitHub cannot initiate connections to a
 * phone; see docs/UPDATE_MANIFEST.md):
 *  1. The app fetches ONE small JSON manifest (`latest.json` on the user's
 *     repo default branch) describing the newest release. That JSON is the
 *     only payload fetched automatically.
 *  2. The APK file itself is never auto-downloaded; on user tap it opens
 *     in the browser from the manifest's `apkUrl`.
 *  3. If no manifest exists, falls back to the GitHub Releases API.
 *  4. [ping] is a manual diagnostics button (api.github.com reachability).
 *
 * The repository is NOT hardcoded: the user types their own "owner/repo"
 * in Preferences; stored on-device only. Empty repo / disabled checks =
 * this code never runs and the app makes zero network calls.
 *
 * The HTTP fetch is injected ([Fetcher]) so all decision logic is
 * unit-testable on the JVM without touching the real network.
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
            setRequestProperty("User-Agent", "QuietPeriods")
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

    /** Everything the UI needs to say "update available" without more requests. */
    data class UpdateInfo(
        val versionName: String,
        val versionCode: Int,
        val downloadUrl: String,
        val pageUrl: String,
        val notes: String
    )

    sealed interface UpdateCheck {
        data class Found(val info: UpdateInfo) : UpdateCheck
        data class Failed(val message: String) : UpdateCheck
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

    fun releasesPageUrl(normalizedRepo: String): String = "https://github.com/$normalizedRepo/releases"

    /** Where the tiny JSON manifest lives for a given user repo. */
    fun manifestUrl(normalizedRepo: String): String =
        "https://raw.githubusercontent.com/$normalizedRepo/HEAD/latest.json"

    /** True when [latestTag] (v-prefixed or not) differs from the running version. */
    fun isNewerTag(latestTag: String, currentVersion: String): Boolean =
        currentVersion.isNotBlank() && latestTag.removePrefix("v") != currentVersion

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
     * Latest update info for [repo]: JSON manifest first (one small GET),
     * GitHub Releases API as fallback. Blocking I/O — background only.
     */
    fun checkForUpdate(repo: String, fetcher: Fetcher = httpFetcher): UpdateCheck {
        val normalized = normalizeRepo(repo)
            ?: return UpdateCheck.Failed("Enter your GitHub repo like: your-username/your-repo")

        parseManifest(repo = normalized, fetcher = fetcher)?.let { return UpdateCheck.Found(it) }

        return try {
            val (code, body) = fetcher.fetch("https://api.github.com/repos/$normalized/releases/latest")
            if (code !in 200..299) {
                return UpdateCheck.Failed("GitHub returned HTTP $code (no release yet, or wrong repo name?)")
            }
            val tag = extractJsonString(body, "tag_name").ifBlank { "?" }
            val pageUrl = extractJsonString(body, "html_url").ifBlank { releasesPageUrl(normalized) }
            val assetUrl = extractJsonString(body, "browser_download_url")
            UpdateCheck.Found(
                UpdateInfo(
                    versionName = tag.removePrefix("v"),
                    versionCode = 0,
                    downloadUrl = if (assetUrl.endsWith(".apk")) assetUrl else pageUrl,
                    pageUrl = pageUrl,
                    notes = extractJsonString(body, "name").ifBlank { tag }
                )
            )
        } catch (e: Exception) {
            UpdateCheck.Failed("Could not reach GitHub: ${e.message ?: "network error"}")
        }
    }

    /** Fetch + parse latest.json. Returns null on any miss (caller falls back). */
    private fun parseManifest(repo: String, fetcher: Fetcher): UpdateInfo? {
        val (code, body) = runCatching { fetcher.fetch(manifestUrl(repo)) }.getOrNull() ?: return null
        if (code !in 200..299) return null
        val versionName = extractJsonString(body, "versionName")
        if (versionName.isBlank()) return null
        val pageUrl = extractJsonString(body, "pageUrl").ifBlank { releasesPageUrl(repo) }
        return UpdateInfo(
            versionName = versionName,
            versionCode = extractJsonInt(body, "versionCode"),
            downloadUrl = extractJsonString(body, "apkUrl").ifBlank { pageUrl },
            pageUrl = pageUrl,
            notes = extractJsonString(body, "notes")
        )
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

    internal fun extractJsonInt(body: String, field: String): Int =
        Regex("\"${Regex.escape(field)}\"\\s*:\\s*(-?\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
}
