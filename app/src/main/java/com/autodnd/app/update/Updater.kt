package com.autodnd.app.update

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * THE ONLY network code in this app.
 *
 * Checks GitHub Releases for newer versions — and nothing else, ever.
 * No analytics, no ads, no crash reporting, no telemetry.
 *
 * The repository is NOT hardcoded: the user types their own
 * "owner/repo" in Preferences, it is stored on-device only, and when the
 * field is empty (default) / update checks are disabled, this code path
 * never runs and the app makes zero network calls.
 */
object Updater {

    data class ReleaseInfo(val tag: String, val name: String, val pageUrl: String)

    sealed interface CheckResult {
        data class Found(val release: ReleaseInfo) : CheckResult
        data class Failed(val message: String) : CheckResult
    }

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
     * One GET to the GitHub Releases API for the latest release.
     * Blocking I/O — call from a background dispatcher only.
     */
    fun checkLatest(repo: String): CheckResult {
        val normalized = normalizeRepo(repo)
            ?: return CheckResult.Failed("Enter your GitHub repo like: your-username/your-repo")
        val conn = (URL("https://api.github.com/repos/$normalized/releases/latest")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AutoDND")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                return CheckResult.Failed("GitHub returned HTTP $code (no release yet, or wrong repo name?)")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").ifBlank { "?" }
            val name = json.optString("name").ifBlank { tag }
            val pageUrl = json.optString("html_url").ifBlank { releasesPageUrl(normalized) }
            CheckResult.Found(ReleaseInfo(tag, name, pageUrl))
        } catch (e: Exception) {
            CheckResult.Failed("Could not reach GitHub: ${e.message ?: "network error"}")
        } finally {
            conn.disconnect()
        }
    }
}
