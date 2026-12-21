package com.sonido.mobile.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.sonido.mobile.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.max

enum class UpdateStatus {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    NEEDS_INSTALL_PERMISSION,
    READY_TO_INSTALL,
    ERROR
}

data class ReleaseUpdateInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val checksumUrl: String?,
    val isPrerelease: Boolean
)

data class AppUpdateState(
    val status: UpdateStatus = UpdateStatus.IDLE,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val updateInfo: ReleaseUpdateInfo? = null,
    val downloadedFilePath: String? = null,
    val progress: Float = 0f,
    val bytesRead: Long = 0L,
    val totalBytes: Long = 0L,
    val message: String? = null,
    val showDialog: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val includePrereleases: Boolean = false,
    val lastCheckedMs: Long = 0L
)

class AppUpdateManager(context: Context) {

    companion object {
        private const val GITHUB_REPO = "v01dSync/Sonido-Mobile"
        private const val PREFS_NAME = "sonido_update_prefs"
        private const val KEY_AUTO_CHECK = "auto_check_updates"
        private const val KEY_INCLUDE_PRE = "include_prereleases"
        private const val KEY_SKIPPED_TAG = "skipped_release_tag"
        private const val KEY_LAST_CHECK_MS = "last_update_check_ms"
        private const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
        private const val MAX_REDIRECTS = 5
    }

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updatesDir = File(appContext.cacheDir, "updates")
    private var activeJob: Job? = null
    private var pendingInstallFile: File? = null

    private val _state = MutableStateFlow(
        AppUpdateState(
            autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true),
            includePrereleases = prefs.getBoolean(KEY_INCLUDE_PRE, false),
            lastCheckedMs = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    init {
        cleanupOldUpdates(keepFileName = null)
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _state.value = _state.value.copy(autoCheckEnabled = enabled)
    }

    fun setIncludePrereleases(include: Boolean) {
        prefs.edit().putBoolean(KEY_INCLUDE_PRE, include).apply()
        _state.value = _state.value.copy(includePrereleases = include)
    }

    fun dismissDialog() {
        _state.value = _state.value.copy(showDialog = false)
    }

    fun skipCurrentUpdate() {
        val tag = _state.value.updateInfo?.tagName ?: return
        prefs.edit().putString(KEY_SKIPPED_TAG, tag).apply()
        _state.value = _state.value.copy(
            status = UpdateStatus.IDLE,
            showDialog = false,
            message = "Skipped $tag (tap Check for Updates to view it anytime)"
        )
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        val info = _state.value.updateInfo
        _state.value = _state.value.copy(
            status = if (info != null) UpdateStatus.AVAILABLE else UpdateStatus.IDLE,
            progress = 0f,
            bytesRead = 0L,
            totalBytes = info?.apkSizeBytes ?: 0L,
            message = "Download cancelled",
            showDialog = false
        )
    }

    fun autoCheckIfDue() {
        val s = _state.value
        if (!s.autoCheckEnabled) return
        val now = System.currentTimeMillis()
        if (now - s.lastCheckedMs < AUTO_CHECK_INTERVAL_MS) return
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean) {
        if (_state.value.status == UpdateStatus.CHECKING ||
            _state.value.status == UpdateStatus.DOWNLOADING ||
            _state.value.status == UpdateStatus.VERIFYING
        ) {
            if (manual && _state.value.updateInfo != null) {
                _state.value = _state.value.copy(showDialog = true)
            }
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.value = _state.value.copy(
                status = UpdateStatus.CHECKING,
                message = "Checking GitHub Releases...",
                showDialog = false
            )
            runCatching {
                fetchLatestReleaseInfo(_state.value.includePrereleases)
            }.onSuccess { info ->
                val checkedMs = System.currentTimeMillis()
                prefs.edit().putLong(KEY_LAST_CHECK_MS, checkedMs).apply()

                if (info == null) {
                    _state.value = _state.value.copy(
                        status = UpdateStatus.UP_TO_DATE,
                        updateInfo = null,
                        lastCheckedMs = checkedMs,
                        message = if (manual) "No APK releases found yet." else null,
                        showDialog = false
                    )
                    return@onSuccess
                }

                val isNewer = compareSemVer(info.tagName, BuildConfig.VERSION_NAME) > 0
                val skipped = prefs.getString(KEY_SKIPPED_TAG, null)
                if (!isNewer) {
                    _state.value = _state.value.copy(
                        status = UpdateStatus.UP_TO_DATE,
                        updateInfo = info,
                        lastCheckedMs = checkedMs,
                        message = "You're up to date (v${BuildConfig.VERSION_NAME})",
                        showDialog = false
                    )
                } else if (!manual && skipped == info.tagName) {
                    _state.value = _state.value.copy(
                        status = UpdateStatus.IDLE,
                        updateInfo = info,
                        lastCheckedMs = checkedMs,
                        message = null,
                        showDialog = false
                    )
                } else {
                    _state.value = _state.value.copy(
                        status = UpdateStatus.AVAILABLE,
                        updateInfo = info,
                        lastCheckedMs = checkedMs,
                        message = "Update ${info.tagName} is available",
                        showDialog = true
                    )
                }
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    status = if (manual) UpdateStatus.ERROR else UpdateStatus.IDLE,
                    message = if (manual) (err.message ?: "Failed checking for updates") else null,
                    showDialog = false
                )
            }
        }
    }

    fun downloadAndInstall() {
        val info = _state.value.updateInfo ?: return
        if (_state.value.status == UpdateStatus.DOWNLOADING || _state.value.status == UpdateStatus.VERIFYING) {
            return
        }
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                if (!updatesDir.exists()) updatesDir.mkdirs()
                cleanupOldUpdates(keepFileName = info.apkName)
                val targetFile = File(updatesDir, info.apkName)
                val partFile = File(updatesDir, "${info.apkName}.part")
                if (partFile.exists()) partFile.delete()

                _state.value = _state.value.copy(
                    status = UpdateStatus.DOWNLOADING,
                    progress = 0f,
                    bytesRead = 0L,
                    totalBytes = info.apkSizeBytes,
                    message = "Downloading ${info.apkName}...",
                    showDialog = true
                )

                val conn = openFollowingRedirects(info.apkUrl, accept = "*/*")
                try {
                    val statusCode = conn.responseCode
                    if (statusCode !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP $statusCode)")
                    }
                    val total = conn.contentLengthLong.takeIf { it > 0L } ?: info.apkSizeBytes
                    var readTotal = 0L
                    var lastEmitMs = 0L
                    conn.inputStream.use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                                readTotal += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMs >= 100L || readTotal == total) {
                                    lastEmitMs = now
                                    val prog = if (total > 0L) (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                    _state.value = _state.value.copy(
                                        progress = prog,
                                        bytesRead = readTotal,
                                        totalBytes = total
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                if (info.checksumUrl != null) {
                    _state.value = _state.value.copy(
                        status = UpdateStatus.VERIFYING,
                        progress = 1f,
                        message = "Verifying SHA-256 checksum..."
                    )
                    val expected = fetchExpectedSha256(info.checksumUrl, info.apkName)
                    if (expected != null) {
                        val actual = computeSha256(partFile)
                        if (!actual.equals(expected, ignoreCase = true)) {
                            partFile.delete()
                            throw IllegalStateException("SHA-256 checksum mismatch. Download aborted.")
                        }
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                _state.value = _state.value.copy(
                    downloadedFilePath = targetFile.absolutePath,
                    progress = 1f
                )
                triggerInstallOrPermission(targetFile)
            } catch (_: CancellationException) {
                // Handled in cancelDownload()
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    status = UpdateStatus.ERROR,
                    message = e.message ?: "Update download failed",
                    showDialog = true
                )
            }
        }
    }

    fun installDownloadedApk() {
        val path = _state.value.downloadedFilePath ?: return
        val file = File(path)
        if (!file.isFile) {
            _state.value = _state.value.copy(
                status = UpdateStatus.AVAILABLE,
                downloadedFilePath = null,
                message = "Downloaded APK missing; please download again."
            )
            return
        }
        triggerInstallOrPermission(file)
    }

    fun onHostResume() {
        val pending = pendingInstallFile ?: return
        if (!pending.isFile) {
            pendingInstallFile = null
            return
        }
        if (appContext.packageManager.canRequestPackageInstalls()) {
            pendingInstallFile = null
            launchPackageInstaller(pending)
        }
    }

    fun openReleasePage() {
        val url = _state.value.updateInfo?.htmlUrl
            ?: "https://github.com/$GITHUB_REPO/releases"
        runCatching {
            appContext.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openUnknownAppsSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    private fun triggerInstallOrPermission(apkFile: File) {
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            pendingInstallFile = apkFile
            _state.value = _state.value.copy(
                status = UpdateStatus.NEEDS_INSTALL_PERMISSION,
                message = "Allow \"Install unknown apps\" for Sonido Mobile to install this update.",
                showDialog = true
            )
            openUnknownAppsSettings()
            return
        }
        pendingInstallFile = null
        launchPackageInstaller(apkFile)
    }

    private fun launchPackageInstaller(apkFile: File) {
        runCatching {
            val apkUri = FileProvider.getUriForFile(
                appContext,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(intent)
            _state.value = _state.value.copy(
                status = UpdateStatus.READY_TO_INSTALL,
                message = "Installer opened. Tap Install to finish updating.",
                showDialog = true
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(
                status = UpdateStatus.ERROR,
                message = "Could not open installer: ${err.message}",
                showDialog = true
            )
        }
    }

    private fun fetchLatestReleaseInfo(includePrereleases: Boolean): ReleaseUpdateInfo? {
        val apiUrl = if (includePrereleases) {
            "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=8"
        } else {
            "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        }
        val body = httpGetText(apiUrl, accept = "application/vnd.github+json")
        return if (includePrereleases) {
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                parseReleaseObject(obj)?.let { return it }
            }
            null
        } else {
            parseReleaseObject(JSONObject(body))
        }
    }

    private fun parseReleaseObject(obj: JSONObject): ReleaseUpdateInfo? {
        val tag = obj.optString("tag_name").trim()
        if (tag.isEmpty()) return null
        val assets = obj.optJSONArray("assets") ?: return null

        var releaseApk: JSONObject? = null
        var releaseDebugSignedApk: JSONObject? = null
        var debugApk: JSONObject? = null
        var fallbackApk: JSONObject? = null
        var checksumUrl: String? = null

        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            val dl = a.optString("browser_download_url")
            if (name.equals("SHA256SUMS.txt", ignoreCase = true) && dl.isNotEmpty()) {
                checksumUrl = dl
                continue
            }
            if (!name.endsWith(".apk", ignoreCase = true) || dl.isEmpty()) continue
            val lower = name.lowercase()
            when {
                lower.contains("universal-release-debugsigned") -> releaseDebugSignedApk = a
                lower.contains("universal-release") -> releaseApk = a
                lower.contains("universal-debug") -> debugApk = a
                fallbackApk == null -> fallbackApk = a
            }
        }

        val picked = if (BuildConfig.DEBUG) {
            debugApk ?: releaseDebugSignedApk ?: releaseApk ?: fallbackApk
        } else {
            releaseApk ?: releaseDebugSignedApk ?: fallbackApk ?: debugApk
        } ?: return null

        return ReleaseUpdateInfo(
            tagName = tag,
            title = obj.optString("name").ifBlank { "Sonido Mobile $tag" },
            releaseNotes = obj.optString("body").trim(),
            htmlUrl = obj.optString("html_url").ifBlank { "https://github.com/$GITHUB_REPO/releases/tag/$tag" },
            apkName = picked.optString("name"),
            apkUrl = picked.optString("browser_download_url"),
            apkSizeBytes = picked.optLong("size", 0L),
            checksumUrl = checksumUrl,
            isPrerelease = obj.optBoolean("prerelease", false)
        )
    }

    private fun fetchExpectedSha256(checksumUrl: String, assetName: String): String? {
        return runCatching {
            val text = httpGetText(checksumUrl, accept = "text/plain")
            text.lineSequence()
                .map { it.trim() }
                .firstOrNull { line -> line.endsWith(assetName) || line.endsWith("*$assetName") }
                ?.split(Regex("\\s+"))
                ?.firstOrNull()
                ?.takeIf { it.length == 64 }
        }.getOrNull()
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun httpGetText(url: String, accept: String): String {
        val conn = openFollowingRedirects(url, accept)
        try {
            val code = conn.responseCode
            if (code == 403) {
                throw IllegalStateException("GitHub API rate limit reached. Try again later.")
            }
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code while checking updates")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(initialUrl: String, accept: String): HttpURLConnection {
        var current = initialUrl
        repeat(MAX_REDIRECTS) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "Sonido-Mobile/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) {
                    throw IllegalStateException("Invalid redirect while contacting update server")
                }
                current = next
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many redirects while contacting update server")
    }

    private fun cleanupOldUpdates(keepFileName: String?) {
        runCatching {
            updatesDir.listFiles()?.forEach { file ->
                if (file.name != keepFileName && file.name != "${keepFileName}.part") {
                    file.delete()
                }
            }
        }
    }

    private fun compareSemVer(remoteRaw: String, localRaw: String): Int {
        fun parse(v: String): Pair<List<Int>, String> {
            val clean = v.trim().removePrefix("v").removePrefix("V")
            val parts = clean.split('-', limit = 2)
            val nums = parts[0].split('.').map { it.toIntOrNull() ?: 0 }
            val pre = parts.getOrNull(1)?.lowercase().orEmpty()
            return nums to pre
        }
        val (rNums, rPre) = parse(remoteRaw)
        val (lNums, lPre) = parse(localRaw)
        val maxLen = max(rNums.size, lNums.size)
        for (i in 0 until maxLen) {
            val rv = rNums.getOrElse(i) { 0 }
            val lv = lNums.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        // Stable release > pre-release with same numbers
        return when {
            rPre.isEmpty() && lPre.isNotEmpty() -> 1
            rPre.isNotEmpty() && lPre.isEmpty() -> -1
            else -> rPre.compareTo(lPre)
        }
    }
}
