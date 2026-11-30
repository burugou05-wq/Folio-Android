package io.github.burugou05.folio.data

import android.content.Context
import io.github.burugou05.folio.model.ArtworkMediaKind
import io.github.burugou05.folio.model.SourceLink
import io.github.burugou05.folio.model.WorkKind
import io.github.burugou05.folio.model.newFolioUuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

sealed interface XLinkKind {
    data class Post(val screenName: String?, val statusId: String, val canonicalUrl: String) : XLinkKind
    data class DirectMedia(val url: String) : XLinkKind
    data class PixivArtwork(val illustId: String, val canonicalUrl: String) : XLinkKind
    data class PixivDirectMedia(val url: String) : XLinkKind
}

data class XDownloadResult(
    val imageFiles: List<File>,
    val suggestedTitle: String,
    val suggestedArtist: String,
    val suggestedWorkKind: WorkKind? = null,
    val suggestedMediaKind: ArtworkMediaKind? = null,
    val suggestedTags: List<String> = emptyList(),
    val sourceLink: SourceLink?,
    val note: String,
    val stagingDir: File
)

sealed class WebMediaDownloadException(
    message: String,
    val offersPixivLogin: Boolean = false
) : IllegalStateException(message) {
    class PixivLoginRequired : WebMediaDownloadException(
        "年齢制限（R-18等）またはログインが必要な pixiv 作品のため、未ログイン状態では画像を取得できません。「pixiv にログイン」してからお試しください。",
        offersPixivLogin = true
    )

    class PixivRestrictedAccountSettings : WebMediaDownloadException(
        "この pixiv 作品は現在のアカウント設定（R-18 表示設定が OFF 等）または非公開・削除済みのため取得できません。",
        offersPixivLogin = false
    )

    class PixivFetchFailed(detail: String, offersRelogin: Boolean = false) : WebMediaDownloadException(
        "pixiv 作品を取得できませんでした（$detail）。",
        offersPixivLogin = offersRelogin
    )
}

class XMediaDownloader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val urlRegex = Regex("https?://[^\\s,<>\"'\\]\\)]+", RegexOption.IGNORE_CASE)
        private val supportedPostHosts = setOf(
            "x.com", "twitter.com", "mobile.twitter.com", "mobile.x.com",
            "fxtwitter.com", "vxtwitter.com", "fixupx.com", "fixvx.com"
        )

        fun extractUrls(text: String): List<String> {
            val matches = urlRegex.findAll(text).map { it.value.trimEnd('.', ',', ')', ']') }.toList()
            if (matches.isNotEmpty()) return matches
            return text.split(Regex("[\\s,]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { if (it.contains("://")) it else "https://$it" }
        }

        fun classify(rawUrl: String): XLinkKind? {
            val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return null
            val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
            val path = uri.path.orEmpty()

            if (host == "pbs.twimg.com" || host.endsWith(".twimg.com")) {
                return if (path.contains("/media/") || path.contains("/ext_tw_video_thumb/")) {
                    XLinkKind.DirectMedia(rawUrl)
                } else null
            }

            if (host == "i.pximg.net" || host.endsWith(".pximg.net")) {
                return XLinkKind.PixivDirectMedia(rawUrl)
            }

            if (host == "pixiv.net" || host == "touch.pixiv.net") {
                val segments = path.split('/').filter { it.isNotEmpty() }
                val artworksIdx = segments.indexOf("artworks")
                if (artworksIdx >= 0 && artworksIdx + 1 < segments.size) {
                    val illustId = segments[artworksIdx + 1].takeWhile { it.isDigit() }
                    if (illustId.isNotEmpty()) {
                        return XLinkKind.PixivArtwork(
                            illustId = illustId,
                            canonicalUrl = "https://www.pixiv.net/artworks/$illustId"
                        )
                    }
                }
                if (segments.firstOrNull() == "i" && segments.size >= 2) {
                    val illustId = segments[1].takeWhile { it.isDigit() }
                    if (illustId.isNotEmpty()) {
                        return XLinkKind.PixivArtwork(
                            illustId = illustId,
                            canonicalUrl = "https://www.pixiv.net/artworks/$illustId"
                        )
                    }
                }
                if (path.contains("member_illust.php")) {
                    val illustId = uri.rawQuery.orEmpty()
                        .split('&')
                        .firstOrNull { it.startsWith("illust_id=") }
                        ?.substringAfter("illust_id=")
                        ?.takeWhile { it.isDigit() }
                        .orEmpty()
                    if (illustId.isNotEmpty()) {
                        return XLinkKind.PixivArtwork(
                            illustId = illustId,
                            canonicalUrl = "https://www.pixiv.net/artworks/$illustId"
                        )
                    }
                }
                return null
            }

            if (host !in supportedPostHosts) return null
            val segments = path.split('/').filter { it.isNotEmpty() }
            val statusIdx = segments.indexOf("status")
            if (statusIdx < 0 || statusIdx + 1 >= segments.size) return null

            val statusId = segments[statusIdx + 1].takeWhile { it.isDigit() }
            if (statusId.isEmpty()) return null

            val screenName = if (statusIdx >= 1 && segments[statusIdx - 1] != "web" && segments[statusIdx - 1] != "i") {
                segments[statusIdx - 1]
            } else null
            val canonicalUser = screenName ?: "i"
            return XLinkKind.Post(
                screenName = screenName,
                statusId = statusId,
                canonicalUrl = "https://x.com/$canonicalUser/status/$statusId"
            )
        }

        fun containsXUrl(text: String): Boolean = extractUrls(text).any { classify(it) != null }

        fun preferredOriginalMediaCandidates(rawUrl: String): List<String> {
            val cleaned = rawUrl.replace(Regex(":[a-zA-Z]+(?=\\?|$)"), "")
            val base = cleaned.substringBefore('?')
            val query = cleaned.substringAfter('?', "")
            val params = query.split('&')
                .filter { it.isNotEmpty() && !it.startsWith("name=") }

            fun withName(name: String): String {
                val all = params + "name=$name"
                return "$base?${all.joinToString("&")}"
            }

            val result = mutableListOf(withName("orig"), withName("large"))
            if (rawUrl !in result) result += rawUrl
            return result.distinct()
        }

        fun cleanTitle(text: String): String {
            val stripped = text
                .replace(Regex("https?://t\\.co/\\S+"), "")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .trim()
            return if (stripped.length > 80) stripped.take(80) + "…" else stripped
        }

        fun stripHtmlTags(html: String): String {
            if (html.isEmpty()) return ""
            return html
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&#39;", "'")
                .trim()
        }

        fun parsePixivIllustJson(
            bodyText: String,
            illustId: String,
            canonicalUrl: String
        ): ResolvedPixivIllust? {
            val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrNull() ?: return null
            if (root["error"]?.jsonPrimitive?.booleanOrNull == true) return null
            val body = root["body"]?.jsonObject ?: return null

            val illustType = body["illustType"]?.jsonPrimitive?.intOrNull ?: 0
            val rawTitle = body["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val userName = body["userName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val rawDescription = body["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val pageCount = body["pageCount"]?.jsonPrimitive?.intOrNull ?: 1

            val candidateUrls = mutableListOf<String>()
            val urlsObj = body["urls"]?.jsonObject
            urlsObj?.get("original")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                candidateUrls += it
            }
            urlsObj?.get("regular")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it !in candidateUrls }?.let {
                candidateUrls += it
            }

            val isRestricted = candidateUrls.isEmpty()

            val rawTags = body["tags"]?.jsonObject?.get("tags")?.jsonArray
                ?.mapNotNull { it.jsonObject["tag"]?.jsonPrimitive?.contentOrNull?.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            val isOriginal = rawTags.any { it == "オリジナル" || it.equals("original", ignoreCase = true) }
            val isManga = illustType == 1 ||
                pageCount > 1 ||
                rawTags.any { it == "漫画" || it == "マンガ" || it.equals("manga", ignoreCase = true) }

            val filteredTags = rawTags.filter { tag ->
                val lower = tag.lowercase()
                tag != "オリジナル" &&
                    tag !in ArtworkMediaKind.reservedTagNames &&
                    lower != "original" &&
                    lower != "r-18" &&
                    lower != "r-18g"
            }

            return ResolvedPixivIllust(
                pageUrlCandidates = if (candidateUrls.isEmpty()) emptyList() else listOf(candidateUrls),
                artist = userName,
                suggestedTitle = rawTitle.ifEmpty { "pixiv_$illustId" },
                suggestedWorkKind = if (isOriginal) WorkKind.ORIGINAL else null,
                suggestedMediaKind = if (isManga) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION,
                suggestedTags = filteredTags.take(8),
                canonicalUrl = canonicalUrl,
                note = stripHtmlTags(rawDescription),
                pageCount = pageCount,
                isRestricted = isRestricted
            )
        }

        fun parsePixivPagesJson(bodyText: String): List<List<String>> {
            val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrNull() ?: return emptyList()
            if (root["error"]?.jsonPrimitive?.booleanOrNull == true) return emptyList()
            val pages = root["body"]?.jsonArray ?: return emptyList()

            val result = mutableListOf<List<String>>()
            for (el in pages) {
                val urlsObj = el.jsonObject["urls"]?.jsonObject ?: continue
                val candidates = mutableListOf<String>()
                urlsObj["original"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { candidates += it }
                urlsObj["regular"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it !in candidates }?.let {
                    candidates += it
                }
                if (candidates.isNotEmpty()) result += candidates
            }
            return result
        }

        fun extractPixivErrorMessage(bodyText: String): String? {
            val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrNull() ?: return null
            if (root["error"]?.jsonPrimitive?.booleanOrNull != true) return null
            val msg = root["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            return msg.ifEmpty { "非公開・削除済み、またはアクセス制限されています" }
        }
    }

    data class ResolvedPixivIllust(
        val pageUrlCandidates: List<List<String>>,
        val artist: String,
        val suggestedTitle: String,
        val suggestedWorkKind: WorkKind?,
        val suggestedMediaKind: ArtworkMediaKind,
        val suggestedTags: List<String>,
        val canonicalUrl: String,
        val note: String,
        val pageCount: Int,
        val isRestricted: Boolean
    )

    suspend fun download(
        context: Context,
        input: String,
        pixivCookieHeader: String? = null
    ): XDownloadResult = withContext(Dispatchers.IO) {
        val urls = extractUrls(input)
        if (urls.isEmpty()) throw IllegalArgumentException("X または pixiv の投稿 URL・画像 URL を入力してください。")

        val classified = urls.mapNotNull { url -> classify(url)?.let { url to it } }
        if (classified.isEmpty()) {
            throw IllegalArgumentException("対応していない URL です。x.com / twitter.com / pixiv.net の作品リンク、または pbs.twimg.com / i.pximg.net の画像リンクを入力してください。")
        }

        val stagingDir = File(context.cacheDir, "XDownloads/${newFolioUuid()}").apply { mkdirs() }

        try {
            // 1. Pixiv artwork page URL
            val pixivArtwork = classified.mapNotNull { it.second as? XLinkKind.PixivArtwork }.firstOrNull()
            if (pixivArtwork != null) {
                val pixivData = fetchPixivArtwork(
                    illustId = pixivArtwork.illustId,
                    canonicalUrl = pixivArtwork.canonicalUrl,
                    cookieHeader = pixivCookieHeader
                )
                if (pixivData.pageUrlCandidates.isEmpty()) {
                    throw IllegalStateException("この作品にはダウンロードできる画像が含まれていませんでした。")
                }
                val files = downloadCandidateLists(
                    candidateLists = pixivData.pageUrlCandidates,
                    stagingDir = stagingDir,
                    filePrefix = "pixiv_${pixivArtwork.illustId}",
                    referer = "https://www.pixiv.net/",
                    cookieHeader = pixivCookieHeader
                )
                if (files.isEmpty()) {
                    throw IllegalStateException("画像のダウンロードに失敗しました。")
                }
                return@withContext XDownloadResult(
                    imageFiles = files,
                    suggestedTitle = pixivData.suggestedTitle,
                    suggestedArtist = pixivData.artist,
                    suggestedWorkKind = pixivData.suggestedWorkKind,
                    suggestedMediaKind = pixivData.suggestedMediaKind,
                    suggestedTags = pixivData.suggestedTags,
                    sourceLink = SourceLink(urlString = pixivData.canonicalUrl, label = "pixiv"),
                    note = pixivData.note,
                    stagingDir = stagingDir
                )
            }

            // 2. X post URL
            val postKind = classified.mapNotNull { it.second as? XLinkKind.Post }.firstOrNull()
            if (postKind != null) {
                val metadata = fetchPostMetadata(postKind)
                if (metadata.mediaUrls.isEmpty()) {
                    throw IllegalStateException("この投稿にはダウンロードできる画像が含まれていませんでした。")
                }
                val files = downloadMediaList(metadata.mediaUrls, stagingDir)
                if (files.isEmpty()) {
                    throw IllegalStateException("画像のダウンロードに失敗しました。")
                }
                return@withContext XDownloadResult(
                    imageFiles = files,
                    suggestedTitle = metadata.suggestedTitle,
                    suggestedArtist = metadata.artist,
                    suggestedMediaKind = if (files.size > 1) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION,
                    sourceLink = SourceLink(urlString = metadata.canonicalUrl, label = "X"),
                    note = metadata.note,
                    stagingDir = stagingDir
                )
            }

            // 3. Direct i.pximg.net image links
            val pixivDirectUrls = classified.mapNotNull { (it.second as? XLinkKind.PixivDirectMedia)?.url }
            if (pixivDirectUrls.isNotEmpty()) {
                val files = downloadCandidateLists(
                    candidateLists = pixivDirectUrls.map { listOf(it) },
                    stagingDir = stagingDir,
                    filePrefix = "pixiv_image",
                    referer = "https://www.pixiv.net/",
                    cookieHeader = pixivCookieHeader
                )
                if (files.isEmpty()) {
                    throw IllegalStateException("画像のダウンロードに失敗しました。")
                }
                return@withContext XDownloadResult(
                    imageFiles = files,
                    suggestedTitle = "",
                    suggestedArtist = "",
                    suggestedMediaKind = if (files.size > 1) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION,
                    sourceLink = SourceLink(urlString = pixivDirectUrls.first(), label = "pixiv"),
                    note = "",
                    stagingDir = stagingDir
                )
            }

            // 4. Direct pbs.twimg.com media links
            val directUrls = classified.mapNotNull { (it.second as? XLinkKind.DirectMedia)?.url }
            val files = downloadMediaList(directUrls, stagingDir)
            if (files.isEmpty()) {
                throw IllegalStateException("画像のダウンロードに失敗しました。")
            }
            return@withContext XDownloadResult(
                imageFiles = files,
                suggestedTitle = "",
                suggestedArtist = "",
                suggestedMediaKind = if (files.size > 1) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION,
                sourceLink = SourceLink(urlString = directUrls.first(), label = "X"),
                note = "",
                stagingDir = stagingDir
            )
        } catch (t: Throwable) {
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            throw t
        }
    }

    private fun fetchPixivArtwork(
        illustId: String,
        canonicalUrl: String,
        cookieHeader: String?
    ): ResolvedPixivIllust {
        val (statusCode, body) = fetchPixivString(
            url = "https://www.pixiv.net/ajax/illust/$illustId",
            referer = "https://www.pixiv.net/",
            cookieHeader = cookieHeader
        )

        extractPixivErrorMessage(body)?.let { errMsg ->
            if (statusCode == 401 || statusCode == 403) {
                throw WebMediaDownloadException.PixivFetchFailed(
                    "HTTP $statusCode: $errMsg — 再ログインをお試しください",
                    offersRelogin = true
                )
            }
            throw WebMediaDownloadException.PixivFetchFailed(errMsg)
        }

        if (statusCode !in 200..299) {
            when (statusCode) {
                401, 403 -> throw WebMediaDownloadException.PixivFetchFailed(
                    "HTTP $statusCode アクセス拒否 — pixiv を一度ログアウトして再ログインをお試しください",
                    offersRelogin = true
                )
                404 -> throw WebMediaDownloadException.PixivFetchFailed("作品が見つかりませんでした (404)")
                else -> throw WebMediaDownloadException.PixivFetchFailed("HTTP $statusCode")
            }
        }

        val parsed = parsePixivIllustJson(body, illustId, canonicalUrl)
            ?: throw WebMediaDownloadException.PixivFetchFailed("作品データの解析に失敗しました")

        if (parsed.isRestricted) {
            if (!cookieHeader.isNullOrBlank()) {
                throw WebMediaDownloadException.PixivRestrictedAccountSettings()
            }
            throw WebMediaDownloadException.PixivLoginRequired()
        }

        if (parsed.pageCount > 1) {
            val (pagesStatus, pagesBody) = runCatching {
                fetchPixivString(
                    url = "https://www.pixiv.net/ajax/illust/$illustId/pages",
                    referer = canonicalUrl,
                    cookieHeader = cookieHeader
                )
            }.getOrElse { -1 to "" }
            if (pagesStatus in 200..299) {
                val pageCandidates = parsePixivPagesJson(pagesBody)
                if (pageCandidates.isNotEmpty()) {
                    return parsed.copy(pageUrlCandidates = pageCandidates)
                }
            }
        }

        if (parsed.pageUrlCandidates.isEmpty()) {
            throw IllegalStateException("この作品にはダウンロードできる画像が含まれていませんでした。")
        }
        return parsed
    }

    private data class ParsedPost(
        val mediaUrls: List<String>,
        val suggestedTitle: String,
        val artist: String,
        val canonicalUrl: String,
        val note: String
    )

    private fun fetchPostMetadata(post: XLinkKind.Post): ParsedPost {
        val userSegment = post.screenName ?: "i"
        val fxUrl = "https://api.fxtwitter.com/$userSegment/status/${post.statusId}"
        fetchString(fxUrl)?.let { body ->
            parseFxTwitterJson(body, post.canonicalUrl)?.let { return it }
        }

        val vxUrl = "https://api.vxtwitter.com/$userSegment/status/${post.statusId}"
        fetchString(vxUrl)?.let { body ->
            parseVxTwitterJson(body, post.canonicalUrl)?.let { return it }
        }

        throw IllegalStateException("投稿を取得できませんでした。非公開アカウント・年齢制限・削除済み、または一時的な通信エラーの可能性があります。")
    }

    private fun parseFxTwitterJson(body: String, fallbackUrl: String): ParsedPost? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        if (root["code"]?.jsonPrimitive?.intOrNull != 200) return null
        val tweet = root["tweet"]?.jsonObject ?: return null

        val photos = tweet["media"]?.jsonObject?.get("photos")?.jsonArray
            ?.mapNotNull { it.jsonObject["url"]?.jsonPrimitive?.contentOrNull }
            .orEmpty()
        if (photos.isEmpty()) return null

        val author = tweet["author"]?.jsonObject
        val screenName = author?.get("screen_name")?.jsonPrimitive?.contentOrNull.orEmpty()
        val artistName = author?.get("name")?.jsonPrimitive?.contentOrNull.orEmpty()
        val artist = if (screenName.isNotEmpty()) "@$screenName" else artistName
        val text = tweet["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val canonical = tweet["url"]?.jsonPrimitive?.contentOrNull ?: fallbackUrl

        return ParsedPost(
            mediaUrls = photos,
            suggestedTitle = cleanTitle(text),
            artist = artist,
            canonicalUrl = canonical.replace("twitter.com/", "x.com/"),
            note = text.trim()
        )
    }

    private fun parseVxTwitterJson(body: String, fallbackUrl: String): ParsedPost? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val media = root["media_extended"]?.jsonArray
            ?.filter { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "image" }
            ?.mapNotNull { it.jsonObject["url"]?.jsonPrimitive?.contentOrNull }
            .orEmpty()
        if (media.isEmpty()) return null

        val screenName = root["user_screen_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val userName = root["user_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val artist = if (screenName.isNotEmpty()) "@$screenName" else userName
        val text = root["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val tweetUrl = root["tweetURL"]?.jsonPrimitive?.contentOrNull ?: fallbackUrl

        return ParsedPost(
            mediaUrls = media,
            suggestedTitle = cleanTitle(text),
            artist = artist,
            canonicalUrl = tweetUrl.replace("twitter.com/", "x.com/"),
            note = text.trim()
        )
    }

    private fun downloadMediaList(urls: List<String>, stagingDir: File): List<File> =
        downloadCandidateLists(
            candidateLists = urls.map { preferredOriginalMediaCandidates(it) },
            stagingDir = stagingDir,
            filePrefix = "x",
            referer = null,
            cookieHeader = null
        )

    private fun downloadCandidateLists(
        candidateLists: List<List<String>>,
        stagingDir: File,
        filePrefix: String,
        referer: String?,
        cookieHeader: String?
    ): List<File> {
        val result = mutableListOf<File>()
        candidateLists.forEachIndexed { index, candidates ->
            var savedFile: File? = null
            for (candidate in candidates) {
                val bytesAndExt = fetchImageBytes(candidate, referer, cookieHeader) ?: continue
                val ext = bytesAndExt.second
                val file = File(stagingDir, "${filePrefix}_${index + 1}.$ext")
                file.writeBytes(bytesAndExt.first)
                savedFile = file
                break
            }
            if (savedFile != null) result += savedFile
        }
        return result
    }

    private fun fetchPixivString(url: String, referer: String, cookieHeader: String?): Pair<Int, String> {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", PixivAuthService.PIXIV_USER_AGENT)
            .header("Accept", "application/json")
            .header("Accept-Language", "ja,en-US;q=0.9,en;q=0.8")
            .header("Referer", referer)
        if (!cookieHeader.isNullOrBlank()) {
            builder.header("Cookie", cookieHeader)
        }
        client.newCall(builder.build()).execute().use { resp ->
            return resp.code to resp.body?.string().orEmpty()
        }
    }

    private fun fetchString(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Folio-Android/1.1.10")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        }.getOrNull()
    }

    private fun fetchImageBytes(url: String, referer: String?, cookieHeader: String?): Pair<ByteArray, String>? {
        val builder = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                if (referer != null) PixivAuthService.PIXIV_USER_AGENT else "Folio-Android/1.1.10"
            )
        if (referer != null) {
            builder.header("Referer", referer)
        }
        if (!cookieHeader.isNullOrBlank()) {
            builder.header("Cookie", cookieHeader)
        }
        return runCatching {
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.isEmpty()) return null
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val ext = when {
                    contentType.contains("png") -> "png"
                    contentType.contains("webp") -> "webp"
                    contentType.contains("gif") -> "gif"
                    contentType.contains("jpeg") || contentType.contains("jpg") -> "jpg"
                    url.contains("format=png") -> "png"
                    url.contains("format=webp") -> "webp"
                    url.substringBefore('?').lowercase().endsWith(".png") -> "png"
                    url.substringBefore('?').lowercase().endsWith(".webp") -> "webp"
                    url.substringBefore('?').lowercase().endsWith(".gif") -> "gif"
                    else -> "jpg"
                }
                bytes to ext
            }
        }.getOrNull()
    }
}
