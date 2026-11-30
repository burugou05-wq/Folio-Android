package io.github.burugou05.folio.data

import android.webkit.CookieManager
import io.github.burugou05.folio.model.FolioDateUtils
import io.github.burugou05.folio.model.PixivSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class PixivAuthService(
    private val storage: LibraryStorage,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    var session: PixivSession? = storage.loadPixivSession()
        private set

    val isSignedIn: Boolean
        get() = session?.phpSessionId?.trim()?.isNotEmpty() == true

    val cookieHeaderValue: String?
        get() {
            val current = session ?: return null
            val cleaned = stripEphemeralCloudflareCookies(current.cookieHeader)
            if (cleaned.isNotEmpty()) return cleaned
            val sid = current.phpSessionId.trim()
            return if (sid.isEmpty()) null else "PHPSESSID=$sid"
        }

    val displayAccountLabel: String
        get() {
            val current = session ?: return "未ログイン"
            val name = current.userName?.trim().orEmpty()
            if (name.isNotEmpty()) return name
            val uid = current.userId?.trim().orEmpty()
            if (uid.isNotEmpty()) return "ID: $uid"
            return "ログイン済み"
        }

    suspend fun saveManualSessionId(rawInput: String): Boolean = withContext(Dispatchers.IO) {
        val sid = normalizePhpSessionId(rawInput)
        if (sid.isEmpty()) return@withContext false
        val userId = extractUserId(sid)
        val header = "PHPSESSID=$sid"
        val userName = userId?.let { fetchUserName(it, header) }
        val newSession = PixivSession(
            phpSessionId = sid,
            cookieHeader = header,
            userId = userId,
            userName = userName,
            savedAt = FolioDateUtils.nowIso()
        )
        session = newSession
        storage.savePixivSession(newSession)
        true
    }

    suspend fun saveFromRawCookieHeader(rawCookieHeader: String?): Boolean = withContext(Dispatchers.IO) {
        val cleaned = stripEphemeralCloudflareCookies(rawCookieHeader.orEmpty())
        if (cleaned.isEmpty()) return@withContext false
        val phpSessionId = extractCookieValue(cleaned, "PHPSESSID") ?: return@withContext false
        if (!isAuthenticatedSessionId(phpSessionId)) return@withContext false

        val userId = extractUserId(phpSessionId)
        val userName = userId?.let { fetchUserName(it, cleaned) }
        val newSession = PixivSession(
            phpSessionId = phpSessionId,
            cookieHeader = cleaned,
            userId = userId,
            userName = userName,
            savedAt = FolioDateUtils.nowIso()
        )
        session = newSession
        storage.savePixivSession(newSession)
        true
    }

    fun signOut() {
        session = null
        storage.clearPixivSession()
        runCatching {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        }
    }

    private fun fetchUserName(userId: String, cookieHeader: String): String? {
        val req = Request.Builder()
            .url("https://www.pixiv.net/ajax/user/$userId")
            .header("User-Agent", PIXIV_USER_AGENT)
            .header("Accept", "application/json")
            .header("Referer", "https://www.pixiv.net/")
            .header("Cookie", cookieHeader)
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                val root = json.parseToJsonElement(body).jsonObject
                if (root["error"]?.jsonPrimitive?.booleanOrNull == true) return null
                root["body"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null }
            }
        }.getOrNull()
    }

    companion object {
        const val PIXIV_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val ignoredCookieNames = setOf("__cf_bm", "_cfuvid", "cf_clearance")

        fun stripEphemeralCloudflareCookies(cookieHeader: String): String {
            if (cookieHeader.isBlank()) return ""
            return cookieHeader
                .split(';')
                .map { it.trim() }
                .filter { pair ->
                    val eq = pair.indexOf('=')
                    if (eq <= 0) return@filter false
                    val name = pair.substring(0, eq).trim().lowercase()
                    name.isNotEmpty() && name !in ignoredCookieNames
                }
                .joinToString("; ")
        }

        fun extractCookieValue(cookieHeader: String, targetName: String): String? {
            for (pair in cookieHeader.split(';')) {
                val trimmed = pair.trim()
                val eq = trimmed.indexOf('=')
                if (eq <= 0) continue
                val name = trimmed.substring(0, eq).trim()
                if (name.equals(targetName, ignoreCase = true)) {
                    return trimmed.substring(eq + 1).trim()
                }
            }
            return null
        }

        fun normalizePhpSessionId(rawInput: String): String {
            var cleaned = rawInput.trim()
            val idx = cleaned.indexOf("PHPSESSID=", ignoreCase = true)
            if (idx >= 0) {
                cleaned = cleaned.substring(idx + "PHPSESSID=".length)
                val semi = cleaned.indexOf(';')
                if (semi >= 0) {
                    cleaned = cleaned.substring(0, semi)
                }
            }
            return cleaned.trim()
        }

        fun isAuthenticatedSessionId(rawValue: String): Boolean {
            val sid = normalizePhpSessionId(rawValue)
            val underscore = sid.indexOf('_')
            if (underscore <= 0 || underscore >= sid.length - 1) return false
            val prefix = sid.substring(0, underscore)
            val suffix = sid.substring(underscore + 1)
            return prefix.all { it.isDigit() } && suffix.isNotEmpty()
        }

        fun extractUserId(rawSessionId: String): String? {
            val sid = normalizePhpSessionId(rawSessionId)
            if (!isAuthenticatedSessionId(sid)) return null
            return sid.substringBefore('_')
        }
    }
}
