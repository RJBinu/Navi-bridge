package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkName: String?,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val currentVersion: String, val latestVersion: String) : UpdateUiState
    data class Available(val release: GitHubReleaseInfo) : UpdateUiState
    data class Downloading(
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState {
        val progress: Float?
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }
    data class Downloaded(val release: GitHubReleaseInfo, val apkFile: File) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

enum class InstallLaunchResult {
    LAUNCHED,
    PERMISSION_REQUIRED,
    FAILED
}

/**
 * Checks GitHub Releases for newer signed NavBridge APK builds, streams the APK into
 * app-private cache storage (zero broad storage permissions), and hands it to the
 * Android package installer via [FileProvider].
 */
object AppUpdater {

    private const val CONNECT_TIMEOUT_MS = 12_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val UPDATES_SUBDIR = "updates"
    private const val UPDATE_APK_FILENAME = "navbridge-update.apk"
    private const val MAX_REDIRECTS = 5

    private val REPO_SLUG_REGEX = Regex("""^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$""")

    /**
     * Normalizes either `owner/repo` or a full `https://github.com/owner/repo(.git)` URL
     * into a validated `owner/repo` slug, or returns null if invalid.
     */
    fun normalizeRepo(rawInput: String): String? {
        var cleaned = rawInput.trim()
        if (cleaned.isEmpty()) return null
        cleaned = cleaned
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix("/")
            .removeSuffix(".git")
        val segments = cleaned.split('/').filter { it.isNotBlank() }
        if (segments.size < 2) return null
        val slug = "${segments[0]}/${segments[1]}"
        return if (REPO_SLUG_REGEX.matches(slug)) slug else null
    }

    /**
     * Compares two version strings (ignoring leading `v`/`V` prefixes).
     * Returns > 0 if [latest] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(latest: String, current: String): Int {
        val latestParts = extractNumericSegments(latest)
        val currentParts = extractNumericSegments(current)
        if (latestParts.isEmpty() && currentParts.isEmpty()) {
            return latest.trim().compareTo(current.trim(), ignoreCase = true)
        }
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l != c) return l.compareTo(c)
        }
        return 0
    }

    private fun extractNumericSegments(version: String): List<Int> {
        val stripped = version.trim().removePrefix("v").removePrefix("V")
        return stripped
            .split('.', '-', '_', ' ')
            .takeWhile { part -> part.isNotEmpty() && part.all { it.isDigit() } }
            .mapNotNull { it.toIntOrNull() }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%d KB", (bytes / 1024L).coerceAtLeast(1L))
    }

    suspend fun checkLatestRelease(
        rawRepo: String = BridgeConfig.DEFAULT_UPDATE_REPO,
        currentVersion: String
    ): UpdateUiState = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepo(rawRepo)
            ?: return@withContext UpdateUiState.Error("Enter a valid GitHub repo (e.g. owner/navbridge)")

        val latestRes = fetchGitHubGet(
            url = "https://api.github.com/repos/$repoSlug/releases/latest",
            currentVersion = currentVersion
        )

        val release: GitHubReleaseInfo = when {
            latestRes.code in 200..299 -> {
                runCatching { parseReleaseJson(latestRes.body) }
                    .getOrElse { return@withContext UpdateUiState.Error("Invalid release response from GitHub") }
            }
            latestRes.code == HttpURLConnection.HTTP_FORBIDDEN -> {
                return@withContext UpdateUiState.Error("GitHub rate limit reached or repository is private")
            }
            latestRes.code == HttpURLConnection.HTTP_NOT_FOUND -> {
                // /releases/latest returns 404 both for private repos AND when only pre-releases/drafts exist.
                val listRes = fetchGitHubGet(
                    url = "https://api.github.com/repos/$repoSlug/releases?per_page=10",
                    currentVersion = currentVersion
                )
                when {
                    listRes.code in 200..299 -> {
                        val parsed = runCatching { parseLatestFromReleasesArray(listRes.body) }.getOrNull()
                        parsed ?: return@withContext UpdateUiState.Error(
                            "No published releases yet in $repoSlug. Run the Build APK workflow first."
                        )
                    }
                    listRes.code == HttpURLConnection.HTTP_FORBIDDEN -> {
                        return@withContext UpdateUiState.Error("GitHub rate limit reached or repository is private")
                    }
                    listRes.code == HttpURLConnection.HTTP_NOT_FOUND -> {
                        return@withContext UpdateUiState.Error(
                            "Cannot access $repoSlug. Make sure the GitHub repository is Public (private repos block in-app update checks)."
                        )
                    }
                    listRes.errorMessage != null -> {
                        return@withContext UpdateUiState.Error(listRes.errorMessage)
                    }
                    else -> {
                        return@withContext UpdateUiState.Error("GitHub returned HTTP ${listRes.code}")
                    }
                }
            }
            latestRes.errorMessage != null -> {
                return@withContext UpdateUiState.Error(latestRes.errorMessage)
            }
            else -> {
                return@withContext UpdateUiState.Error("GitHub returned HTTP ${latestRes.code}")
            }
        }

        if (compareVersions(release.versionName, currentVersion) > 0) {
            UpdateUiState.Available(release)
        } else {
            UpdateUiState.UpToDate(currentVersion = currentVersion, latestVersion = release.versionName)
        }
    }

    private data class HttpFetchResult(
        val code: Int,
        val body: String = "",
        val errorMessage: String? = null
    )

    private fun fetchGitHubGet(url: String, currentVersion: String): HttpFetchResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "NavBridge-Android/$currentVersion")
            }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                ""
            }
            HttpFetchResult(code = code, body = body)
        } catch (e: Exception) {
            HttpFetchResult(
                code = -1,
                errorMessage = e.message?.takeIf { it.isNotBlank() } ?: "Could not reach GitHub"
            )
        } finally {
            conn?.disconnect()
        }
    }

    fun parseLatestFromReleasesArray(rawJson: String): GitHubReleaseInfo? {
        val array = JSONArray(rawJson)
        val candidates = mutableListOf<GitHubReleaseInfo>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            candidates += parseReleaseJson(obj.toString())
        }
        if (candidates.isEmpty()) return null
        // Prefer releases that include a downloadable APK, then pick the highest semantic version.
        return candidates
            .sortedWith(
                compareByDescending<GitHubReleaseInfo> { it.apkDownloadUrl != null }
                    .thenComparator { a, b -> compareVersions(b.versionName, a.versionName) }
            )
            .firstOrNull()
    }

    fun parseReleaseJson(rawJson: String): GitHubReleaseInfo {
        val obj = JSONObject(rawJson)
        val tagName = obj.optString("tag_name").trim()
        val versionName = tagName.removePrefix("v").removePrefix("V").ifBlank {
            obj.optString("name").trim().removePrefix("v").removePrefix("V")
        }
        val notes = obj.optString("body").trim()
        val htmlUrl = obj.optString("html_url").trim()

        var apkName: String? = null
        var apkUrl: String? = null
        var apkSize = 0L

        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkName = name
                    apkUrl = asset.optString("browser_download_url").trim().takeIf { it.startsWith("https://") }
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }

        return GitHubReleaseInfo(
            tagName = tagName.ifBlank { versionName },
            versionName = versionName,
            releaseNotes = notes,
            htmlUrl = htmlUrl,
            apkName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize
        )
    }

    suspend fun downloadApk(
        context: Context,
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        val initialUrl = release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("Release has no downloadable APK"))
        if (!initialUrl.startsWith("https://")) {
            return@withContext Result.failure(IllegalStateException("Insecure download URL blocked"))
        }

        val updatesDir = File(context.cacheDir, UPDATES_SUBDIR).apply {
            if (!exists()) mkdirs()
        }
        val tempFile = File(updatesDir, "$UPDATE_APK_FILENAME.part")
        val targetFile = File(updatesDir, UPDATE_APK_FILENAME)
        if (tempFile.exists()) tempFile.delete()
        if (targetFile.exists()) targetFile.delete()

        var conn: HttpURLConnection? = null
        try {
            conn = openFollowingHttpsRedirects(initialUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Download failed (HTTP $code)"))
            }

            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloaded = 0L
            val buffer = ByteArray(16 * 1024)
            var lastReportMs = 0L

            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        if (isCancelled()) {
                            tempFile.delete()
                            return@withContext Result.failure(IllegalStateException("Download cancelled"))
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastReportMs >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastReportMs = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L) {
                tempFile.delete()
                return@withContext Result.failure(IllegalStateException("Downloaded APK is empty"))
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            Result.success(targetFile)
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun openFollowingHttpsRedirects(startUrl: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "NavBridge-Android")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 || code == 308
            ) {
                val location = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (!location.startsWith("https://")) {
                    throw IllegalStateException("Blocked non-HTTPS redirect")
                }
                currentUrl = location
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while downloading APK")
    }

    fun launchInstaller(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
            return InstallLaunchResult.PERMISSION_REQUIRED
        }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        }.getOrElse { InstallLaunchResult.FAILED }
    }
}
