package io.github.burugou05.folio.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.burugou05.folio.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AndroidReleaseInfo(
    val tagName: String,
    val version: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long?,
    val checksumsDownloadUrl: String?,
    val expectedSha256: String?,
    val releaseNotes: String
)

sealed interface ApkInstallLaunchResult {
    data object LaunchedInstaller : ApkInstallLaunchResult
    data object PermissionSettingsOpened : ApkInstallLaunchResult
}

class AppUpdater(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    private val latestReleaseApiUrl: String = DEFAULT_LATEST_RELEASE_API_URL,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    sealed interface CheckResult {
        data class UpdateAvailable(val release: AndroidReleaseInfo) : CheckResult
        data class UpToDate(val release: AndroidReleaseInfo?) : CheckResult
        data class Failed(val message: String) : CheckResult
    }

    suspend fun checkForUpdates(): CheckResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(latestReleaseApiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Folio-Android/$currentVersion")
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext CheckResult.UpToDate(null)
                }
                if (!resp.isSuccessful) {
                    return@withContext CheckResult.Failed(
                        "GitHub Releases から最新情報を取得できませんでした (HTTP ${resp.code})。"
                    )
                }

                val body = resp.body?.string().orEmpty()
                val release = parseLatestReleaseJson(body)
                    ?: return@withContext CheckResult.Failed("リリース情報の解析に失敗しました。")

                if (isVersionNewer(release.version, currentVersion)) {
                    CheckResult.UpdateAvailable(release)
                } else {
                    CheckResult.UpToDate(release)
                }
            }
        } catch (e: Exception) {
            CheckResult.Failed(e.message ?: "アップデートの確認中にエラーが発生しました。")
        }
    }

    suspend fun downloadAndVerifyApk(
        context: Context,
        release: AndroidReleaseInfo,
        onProgress: (Float) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl
            ?: error("Android 向けの APK パッケージが見つかりませんでした。")
        val rawName = release.apkFileName?.takeIf { it.isNotBlank() } ?: "Folio-v${release.version}-android.apk"
        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")

        var expectedHash = release.expectedSha256
        if (expectedHash.isNullOrBlank() && !release.checksumsDownloadUrl.isNullOrBlank()) {
            expectedHash = runCatching {
                val sumReq = Request.Builder()
                    .url(release.checksumsDownloadUrl)
                    .header("User-Agent", "Folio-Android/$currentVersion")
                    .build()
                client.newCall(sumReq).execute().use { sumResp ->
                    if (sumResp.isSuccessful) {
                        parseSha256ForFile(sumResp.body?.string().orEmpty(), rawName)
                    } else null
                }
            }.getOrNull()
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean stale APKs before downloading a new one
        updatesDir.listFiles()?.forEach { old -> if (old.name != safeName) old.delete() }

        val tempFile = File(updatesDir, "$safeName.part")
        val targetFile = File(updatesDir, safeName)
        if (tempFile.exists()) tempFile.delete()

        val req = Request.Builder()
            .url(downloadUrl)
            .header("User-Agent", "Folio-Android/$currentVersion")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("APK のダウンロードに失敗しました (HTTP ${resp.code})。")
            }
            val body = resp.body ?: error("空のレスポンスを受信しました。")
            val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes ?: -1L

            body.byteStream().use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var readTotal = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        readTotal += count
                        if (totalBytes > 0L) {
                            onProgress((readTotal.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }

        if (!expectedHash.isNullOrBlank()) {
            val actualHash = computeSha256Hex(tempFile)
            if (!actualHash.equals(expectedHash.trim(), ignoreCase = true)) {
                tempFile.delete()
                error("APK の SHA-256 検証に失敗しました（期待値: $expectedHash, 実測値: $actualHash）。")
            }
        }

        if (targetFile.exists()) targetFile.delete()
        check(tempFile.renameTo(targetFile)) { "ダウンロード済み APK の配置に失敗しました。" }
        targetFile
    }

    fun installApk(context: Context, apkFile: File): ApkInstallLaunchResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return ApkInstallLaunchResult.PermissionSettingsOpened
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        return ApkInstallLaunchResult.LaunchedInstaller
    }

    companion object {
        const val DEFAULT_LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/burugou05-wq/Folio-Android/releases/latest"

        private val parser = Json { ignoreUnknownKeys = true }

        fun parseLatestReleaseJson(jsonText: String): AndroidReleaseInfo? {
            return runCatching {
                val root = parser.parseToJsonElement(jsonText).jsonObject
                if (root["draft"]?.jsonPrimitive?.booleanOrNull == true) return null
                if (root["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null

                val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val releaseUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (tagName.isEmpty() || releaseUrl.isEmpty()) return null

                val cleanVersion = tagName.removePrefix("v").removePrefix("V")
                val body = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

                var apkUrl: String? = null
                var apkName: String? = null
                var apkSize: Long? = null
                var bestScore = Int.MIN_VALUE
                var checksumsUrl: String? = null

                val assets = root["assets"]?.jsonArray.orEmpty()
                for (el in assets) {
                    val asset = el.jsonObject
                    val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val lower = name.lowercase()
                    val dlUrl = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: continue

                    if (lower == "sha256sums.txt" || lower == "checksums.txt" || lower.endsWith(".sha256")) {
                        if (checksumsUrl == null) checksumsUrl = dlUrl
                        continue
                    }

                    if (!lower.endsWith(".apk")) continue

                    var score = 0
                    if (lower.contains("android")) score += 50
                    if (lower.contains("release")) score += 10
                    if (lower.contains("universal")) score += 5

                    if (score > bestScore) {
                        bestScore = score
                        apkUrl = dlUrl
                        apkName = name
                        apkSize = asset["size"]?.jsonPrimitive?.longOrNull
                    }
                }

                AndroidReleaseInfo(
                    tagName = tagName,
                    version = cleanVersion,
                    releaseUrl = releaseUrl,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    apkSizeBytes = apkSize,
                    checksumsDownloadUrl = checksumsUrl,
                    expectedSha256 = apkName?.let { parseSha256ForFile(body, it) },
                    releaseNotes = body
                )
            }.getOrNull()
        }

        fun parseSha256ForFile(text: String, fileName: String): String? {
            if (text.isBlank() || fileName.isBlank()) return null
            for (rawLine in text.lineSequence()) {
                val line = rawLine.trim()
                if (!line.contains(fileName, ignoreCase = true)) continue
                val parts = line.split(Regex("[\\s*]+")).filter { it.isNotEmpty() }
                for (part in parts) {
                    if (part.length == 64 && part.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                        return part.lowercase()
                    }
                }
            }
            return null
        }

        fun computeSha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        fun isVersionNewer(candidate: String, current: String): Boolean {
            val a = parseComponents(candidate)
            val b = parseComponents(current)
            val count = maxOf(a.size, b.size)
            for (i in 0 until count) {
                val av = a.getOrElse(i) { 0 }
                val bv = b.getOrElse(i) { 0 }
                if (av != bv) return av > bv
            }
            return false
        }

        private fun parseComponents(version: String): List<Int> {
            val cleaned = version.trim().removePrefix("v").removePrefix("V")
            return cleaned.split('.').filter { it.isNotEmpty() }.map { part ->
                part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
        }
    }
}
