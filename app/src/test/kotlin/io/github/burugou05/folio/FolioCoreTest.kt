package io.github.burugou05.folio

import io.github.burugou05.folio.data.AppUpdater
import io.github.burugou05.folio.data.DriveFile
import io.github.burugou05.folio.data.DriveRootStructure
import io.github.burugou05.folio.data.GoogleDriveClient
import io.github.burugou05.folio.data.GoogleDriveTransport
import io.github.burugou05.folio.data.LibraryStorage
import io.github.burugou05.folio.data.LibrarySyncEngine
import io.github.burugou05.folio.data.PixivAuthService
import io.github.burugou05.folio.data.SemanticSearchEngine
import io.github.burugou05.folio.data.SyncErrorFormatter
import io.github.burugou05.folio.data.VisualAnalysisCacheStore
import io.github.burugou05.folio.data.XLinkKind
import io.github.burugou05.folio.data.XMediaDownloader
import io.github.burugou05.folio.model.Artwork
import io.github.burugou05.folio.model.ArtworkMediaKind
import io.github.burugou05.folio.model.ArtworkPage
import io.github.burugou05.folio.model.FolioDateUtils
import io.github.burugou05.folio.model.FolioJson
import io.github.burugou05.folio.model.LocalVisualAnalysis
import io.github.burugou05.folio.model.PortableArtwork
import io.github.burugou05.folio.model.SearchMode
import io.github.burugou05.folio.model.SourceLink
import io.github.burugou05.folio.model.SyncState
import io.github.burugou05.folio.model.WorkKind
import io.github.burugou05.folio.model.newFolioUuid
import io.github.burugou05.folio.ui.SuggestionUtils
import io.github.burugou05.folio.ui.screens.ViewerZoomMath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolioCoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun portableArtworkInteroperabilityAndSourceLink() {
        val pixiv = SourceLink(urlString = "https://www.pixiv.net/artworks/123456")
        val xLink = SourceLink(urlString = "https://x.com/artist_a/status/999")
        assertEquals("pixiv", pixiv.platformName)
        assertEquals("X", xLink.platformName)

        // Ensure macOS-style JSON without schemaVersion or with fractional ISO dates decodes cleanly
        val macJson = """
            {
              "schemaVersion": 1,
              "id": "550E8400-E29B-41D4-A716-446655440000",
              "title": "星降る夜",
              "artist": "@mac_artist",
              "workKind": "derivative",
              "sourceSeries": "東方Project",
              "characters": ["霧雨魔理沙"],
              "tags": ["夜", "青"],
              "sourceLinks": [{"id": "11111111-1111-1111-1111-111111111111", "urlString": "https://x.com/mac_artist/status/1"}],
              "pages": [{"id": "22222222-2222-2222-2222-222222222222", "relativePath": "Artworks/550E8400-E29B-41D4-A716-446655440000/22222222-2222-2222-2222-222222222222.png", "originalFileName": "star.png", "pixelWidth": 1000, "pixelHeight": 1200, "fileSizeBytes": 12345}],
              "note": "memo",
              "isFavorite": true,
              "createdAt": "2026-11-28T04:40:00Z",
              "updatedAt": "2026-11-28T04:40:00.456Z"
            }
        """.trimIndent()

        val decoded = FolioJson.codec.decodeFromString<PortableArtwork>(macJson)
        assertEquals("星降る夜", decoded.title)
        assertEquals(WorkKind.DERIVATIVE, decoded.workKind)
        assertEquals(1, decoded.pages.size)
        assertTrue(FolioDateUtils.parseEpochMillis(decoded.updatedAt) > FolioDateUtils.parseEpochMillis(decoded.createdAt))
    }

    @Test
    fun xMediaDownloaderClassificationAndOrigCandidates() {
        val kind = XMediaDownloader.classify("https://x.com/test_user/status/123456789/photo/1")
        assertTrue(kind is XLinkKind.Post)
        val post = kind as XLinkKind.Post
        assertEquals("test_user", post.screenName)
        assertEquals("123456789", post.statusId)

        val candidates = XMediaDownloader.preferredOriginalMediaCandidates("https://pbs.twimg.com/media/Abc?format=jpg&name=small")
        assertTrue(candidates.first().contains("name=orig"))
        assertEquals("新作です", XMediaDownloader.cleanTitle("新作です\nhttps://t.co/xyz"))
    }

    @Test
    fun semanticSearchEngineTextAndAiConceptBridge() {
        val engine = SemanticSearchEngine()
        val nightId = newFolioUuid()
        val sunnyId = newFolioUuid()

        val night = Artwork(id = nightId, title = "静かな海辺", artist = "海野", tags = listOf("星"))
        val sunny = Artwork(id = sunnyId, title = "ひまわり畑", artist = "日向", tags = listOf("夏"))
        val cache = mapOf(
            nightId to LocalVisualAnalysis(
                labels = listOf("night", "sky", "ocean"),
                colorTags = listOf("青", "暗い"),
                featureVector = listOf(0.9f, 0.1f, 0.1f)
            ),
            sunnyId to LocalVisualAnalysis(
                labels = listOf("flower", "sun"),
                colorTags = listOf("黄", "明るい"),
                featureVector = listOf(0.1f, 0.9f, 0.1f)
            )
        )

        val textHit = engine.search("海野", listOf(night, sunny), cache, SearchMode.TEXT)
        assertEquals(listOf(nightId), textHit.map { it.artwork.id })

        val aiHit = engine.search("夜空", listOf(night, sunny), cache, SearchMode.AI)
        assertEquals(nightId, aiHit.first().artwork.id)
    }

    @Test
    fun twoWayDriveSyncBetweenAndroidAndSimulatedMac() = runBlocking {
        val drive = InMemoryDriveTransport()
        val androidStorage = LibraryStorage(tempFolder.newFolder("android_store"))
        val macStorage = LibraryStorage(tempFolder.newFolder("mac_store"))

        // 1. Android creates an artwork and syncs
        val androidArtId = newFolioUuid()
        val pageFile = tempFolder.newFile("sample.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val page = androidStorage.importImageFromFile(pageFile, androidArtId, "sample.png")
        val androidArtwork = Artwork(
            id = androidArtId,
            title = "Android追加作品",
            artist = "@android_user",
            tags = listOf("風景"),
            pages = listOf(page),
            createdAt = "2026-11-28T05:00:00.000Z",
            updatedAt = "2026-11-28T05:00:00.000Z"
        )
        androidStorage.saveArtworks(listOf(androidArtwork))

        val androidEngine = LibrarySyncEngine(drive)
        val res1 = androidEngine.sync(listOf(androidArtwork), SyncState(), androidStorage)
        assertEquals(1, res1.summary.uploadedCount)

        // 2. Simulated Mac syncs and receives Android's artwork + image bytes
        val macEngine = LibrarySyncEngine(drive)
        val macRes1 = macEngine.sync(emptyList(), SyncState(), macStorage)
        assertEquals(1, macRes1.summary.downloadedCount)
        assertEquals("Android追加作品", macRes1.artworks.first().title)
        val macPageFile = macStorage.fileFor(macRes1.artworks.first().pages.first())
        assertTrue(macPageFile.exists())
        assertEquals(5L, macPageFile.length())

        // 3. Mac edits tag & syncs; Android syncs and gets update
        val editedOnMac = macRes1.artworks.first().copy(
            tags = listOf("風景", "お気に入り"),
            updatedAt = "2026-11-28T05:01:00.000Z"
        )
        val macRes2 = macEngine.sync(listOf(editedOnMac), macRes1.syncState, macStorage)
        assertEquals(1, macRes2.summary.uploadedCount)

        val res2 = androidEngine.sync(res1.artworks, res1.syncState, androidStorage)
        assertEquals(1, res2.summary.downloadedCount)
        assertTrue("お気に入り" in res2.artworks.first().tags)

        // 4. Android deletes artwork -> tombstone propagates to Mac
        androidStorage.removeArtworkDirectory(androidArtId)
        val androidPendingDeleteState = res2.syncState.copy(
            pendingDeletions = mapOf(androidArtId to "2026-11-28T05:02:00.000Z")
        )
        val res3 = androidEngine.sync(emptyList(), androidPendingDeleteState, androidStorage)
        assertEquals(1, res3.summary.deletedRemotelyCount)

        val macRes3 = macEngine.sync(macRes2.artworks, macRes2.syncState, macStorage)
        assertEquals(1, macRes3.summary.deletedLocallyCount)
        assertTrue(macRes3.artworks.isEmpty())
    }

    @Test
    fun suggestionUtilsFiltersBeyondTopEightAndPrioritizesPrefix() {
        val candidates = listOf(
            "風景", "背景", "女の子", "オリジナル", "創作", "夏", "海", "青",
            "星降る夜", "青い夜空", "夜明け", "深夜"
        )
        assertEquals(
            listOf("夜明け", "星降る夜", "青い夜空", "深夜"),
            SuggestionUtils.filterSuggestions(candidates, query = "夜", limit = 8)
        )
        assertEquals("miku", SuggestionUtils.extractActiveQuery("rin, miku"))
        assertEquals("len", SuggestionUtils.extractActiveQuery("rin、len"))
        assertEquals("rin, ", SuggestionUtils.stripActiveQuery("rin, miku"))
        assertEquals("", SuggestionUtils.stripActiveQuery("miku"))
    }

    @Test
    fun appUpdaterParsesApkReleaseAndComparesVersions() {
        val sampleJson = """
            {
              "tag_name": "v1.1.3",
              "html_url": "https://github.com/burugou05-wq/Folio-Android/releases/tag/v1.1.3",
              "draft": false,
              "prerelease": false,
              "body": "Release notes\nabcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789  Folio-v1.1.3-android.apk",
              "assets": [
                {
                  "name": "Folio-v1.1.3-macOS.dmg",
                  "browser_download_url": "https://example.com/Folio-v1.1.3-macOS.dmg",
                  "size": 100
                },
                {
                  "name": "Folio-v1.1.3-android.apk",
                  "browser_download_url": "https://example.com/Folio-v1.1.3-android.apk",
                  "size": 2000
                },
                {
                  "name": "SHA256SUMS.txt",
                  "browser_download_url": "https://example.com/SHA256SUMS.txt",
                  "size": 120
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdater.parseLatestReleaseJson(sampleJson)
        assertNotNull(release)
        assertEquals("1.1.3", release!!.version)
        assertEquals("Folio-v1.1.3-android.apk", release.apkFileName)
        assertEquals("https://example.com/Folio-v1.1.3-android.apk", release.apkDownloadUrl)
        assertEquals(
            "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789",
            release.expectedSha256
        )
        assertTrue(AppUpdater.isVersionNewer("1.1.3", "1.1.2"))
        assertFalse(AppUpdater.isVersionNewer("1.1.2", "1.1.2"))
        assertFalse(AppUpdater.isVersionNewer("1.1.1", "1.1.2"))
    }

    @Test
    fun viewerZoomMathClampsPanBoundsAccurately() {
        val container = IntSize(1000, 2000)
        // Landscape image 2000x1000 fits to 1000x500 inside 1000x2000
        val fitted = ViewerZoomMath.fittedContentSize(container, Size(2000f, 1000f))
        assertEquals(1000f, fitted.width, 0.01f)
        assertEquals(500f, fitted.height, 0.01f)

        // At 1f, zero pan allowed
        assertEquals(Offset.Zero, ViewerZoomMath.clampOffset(Offset(100f, 100f), container, fitted, 1f))

        // At 2f, image is 2000x1000 inside 1000x2000 -> horizontal excess = 500, vertical excess = 0
        val max2x = ViewerZoomMath.maxPanOffset(container, fitted, 2f)
        assertEquals(500f, max2x.x, 0.01f)
        assertEquals(0f, max2x.y, 0.01f)
        assertEquals(Offset(500f, 0f), ViewerZoomMath.clampOffset(Offset(999f, 300f), container, fitted, 2f))
    }

    @Test
    fun syncErrorFormatterTranslatesNetworkAndOAuthErrorsToJapanese() {
        val dns = java.net.UnknownHostException("oauth2.googleapis.com")
        assertTrue(SyncErrorFormatter.format(dns).contains("ネットワークに接続できません"))

        val auth = IllegalStateException("invalid_grant: Token has been expired or revoked.")
        assertTrue(SyncErrorFormatter.format(auth).contains("認証が期限切れ"))

        val quota = IllegalStateException("Google Drive API error (HTTP 403): storageQuotaExceeded")
        assertTrue(SyncErrorFormatter.format(quota).contains("空き容量が不足"))

        val eof = java.io.EOFException("unexpected end of stream")
        assertTrue(SyncErrorFormatter.format(eof).contains("途中で切断されました"))
    }

    @Test
    fun artworkMediaKindUsesReservedCompatibilityTags() {
        val base = Artwork(title = "テスト", tags = listOf("青", "風景"))
        assertEquals(ArtworkMediaKind.ILLUSTRATION, base.mediaKind)
        assertEquals(listOf("青", "風景"), base.userVisibleTags)

        val manga = base.withMediaKind(ArtworkMediaKind.MANGA)
        assertEquals(ArtworkMediaKind.MANGA, manga.mediaKind)
        assertTrue("漫画" in manga.tags)
        assertEquals(listOf("青", "風景"), manga.userVisibleTags)

        val backToIllust = manga.withMediaKind(ArtworkMediaKind.ILLUSTRATION)
        assertEquals(ArtworkMediaKind.ILLUSTRATION, backToIllust.mediaKind)
        assertFalse("漫画" in backToIllust.tags)
        assertTrue("イラスト" in backToIllust.tags)
        assertEquals(listOf("青", "風景"), backToIllust.userVisibleTags)
    }

    @Test
    fun xMediaDownloaderParsesPixivLinksAndJson() {
        val art1 = XMediaDownloader.classify("https://www.pixiv.net/artworks/12345678")
        assertEquals(XLinkKind.PixivArtwork("12345678", "https://www.pixiv.net/artworks/12345678"), art1)

        val art2 = XMediaDownloader.classify("https://www.pixiv.net/member_illust.php?mode=medium&illust_id=98765")
        assertEquals(XLinkKind.PixivArtwork("98765", "https://www.pixiv.net/artworks/98765"), art2)

        val direct = XMediaDownloader.classify("https://i.pximg.net/img-original/img/2026/11/28/00/00/00/12345678_p0.png")
        assertTrue(direct is XLinkKind.PixivDirectMedia)

        val illustJson = """
            {
              "error": false,
              "body": {
                "illustType": 1,
                "title": "星空コミック",
                "userName": "作者A",
                "description": "テスト<br />説明 &amp; メモ",
                "pageCount": 3,
                "urls": {
                  "original": "https://i.pximg.net/img-original/img/123_p0.png",
                  "regular": "https://i.pximg.net/img-master/img/123_p0.jpg"
                },
                "tags": {
                  "tags": [
                    {"tag": "オリジナル"},
                    {"tag": "R-18"},
                    {"tag": "星空"},
                    {"tag": "漫画"}
                  ]
                }
              }
            }
        """.trimIndent()
        val parsed = XMediaDownloader.parsePixivIllustJson(
            illustJson,
            "123",
            "https://www.pixiv.net/artworks/123"
        )
        assertNotNull(parsed)
        assertEquals("星空コミック", parsed!!.suggestedTitle)
        assertEquals("作者A", parsed.artist)
        assertEquals(WorkKind.ORIGINAL, parsed.suggestedWorkKind)
        assertEquals(ArtworkMediaKind.MANGA, parsed.suggestedMediaKind)
        assertEquals(listOf("星空"), parsed.suggestedTags)
        assertEquals("テスト\n説明 & メモ", parsed.note)
        assertFalse(parsed.isRestricted)

        val pagesJson = """
            {
              "error": false,
              "body": [
                {"urls": {"original": "https://i.pximg.net/p0.png"}},
                {"urls": {"original": "https://i.pximg.net/p1.png"}}
              ]
            }
        """.trimIndent()
        val pages = XMediaDownloader.parsePixivPagesJson(pagesJson)
        assertEquals(2, pages.size)
        assertEquals("https://i.pximg.net/p1.png", pages[1].first())
    }

    @Test
    fun pixivAuthServiceNormalizesSessionAndStripsCloudflareCookies() {
        assertEquals("12345_abcdef", PixivAuthService.normalizePhpSessionId("PHPSESSID=12345_abcdef; path=/"))
        assertTrue(PixivAuthService.isAuthenticatedSessionId("12345_abcdef"))
        assertFalse(PixivAuthService.isAuthenticatedSessionId("guest_session"))
        assertEquals("12345", PixivAuthService.extractUserId("12345_abcdef"))

        val cleaned = PixivAuthService.stripEphemeralCloudflareCookies(
            "__cf_bm=tmp1; PHPSESSID=12345_abcdef; cf_clearance=tmp2; device_token=xyz"
        )
        assertEquals("PHPSESSID=12345_abcdef; device_token=xyz", cleaned)
    }

    @Test
    fun unifiedSearchCombinesTextPriorityAiToneAndShortWordGuard() {
        val engine = SemanticSearchEngine()
        val uminoId = newFolioUuid()
        val oceanId = newFolioUuid()
        val pastelId = newFolioUuid()

        val umino = Artwork(id = uminoId, title = "ポートレート", artist = "海野")
        val ocean = Artwork(id = oceanId, title = "夏の風景", artist = "作者B")
        val pastel = Artwork(id = pastelId, title = "朝の光", artist = "作者C")

        val cache = mapOf(
            uminoId to LocalVisualAnalysis(labels = listOf("person"), colorTags = listOf("赤"), averageBrightness = 0.5, averageSaturation = 0.5),
            oceanId to LocalVisualAnalysis(labels = listOf("sea", "sky"), colorTags = listOf("青", "水色"), averageBrightness = 0.65, averageSaturation = 0.6),
            pastelId to LocalVisualAnalysis(labels = listOf("flower"), colorTags = listOf("桃", "淡い"), averageBrightness = 0.78, averageSaturation = 0.22)
        )

        // Short-word guard: searching "海野" should prioritize exact artist match and NOT falsely trigger "海" -> "水色/青" on other artworks
        val uminoResults = engine.unifiedSearch("海野", listOf(umino, ocean, pastel), cache)
        assertEquals(uminoId, uminoResults.first().artwork.id)
        assertFalse(uminoResults.any { it.artwork.id == oceanId })

        // Tone/pastel search hits pastel artwork via bridge + brightness/saturation heuristic
        val pastelResults = engine.unifiedSearch("パステル", listOf(umino, ocean, pastel), cache)
        assertEquals(pastelId, pastelResults.first().artwork.id)
    }

    @Test
    fun featureVectorBinaryBlobRoundTrips() {
        val vector = listOf(0.125f, -0.5f, 1.0f, 0.00390625f)
        val encoded = VisualAnalysisCacheStore.encodeFeatureVector(vector)
        assertNotNull(encoded)
        val decoded = VisualAnalysisCacheStore.decodeFeatureVector(encoded)
        assertEquals(vector.size, decoded.size)
        for (i in vector.indices) {
            assertEquals(vector[i], decoded[i], 1e-6f)
        }
    }

    @Test
    fun googleDriveClientRetriesOnTransient503AndSucceeds() = runBlocking {
        var callCount = 0
        val mockClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                callCount++
                if (callCount < 2) {
                    okhttp3.Response.Builder()
                        .request(chain.request())
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("unavailable".toResponseBody(null))
                        .build()
                } else {
                    okhttp3.Response.Builder()
                        .request(chain.request())
                        .protocol(okhttp3.Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"files":[]}""".toResponseBody(null))
                        .build()
                }
            }
            .build()

        val client = GoogleDriveClient(client = mockClient) { "test-token" }
        val files = client.listFolioFiles()
        assertTrue(files.isEmpty())
        assertEquals(2, callCount)
    }
}

private class InMemoryDriveTransport : GoogleDriveTransport {
    private val files = linkedMapOf<String, DriveFile>()
    private val contents = linkedMapOf<String, ByteArray>()
    private var seq = 1

    private fun nextId() = "mock-${seq++}"

    override suspend fun ensureRootStructure(
        cachedRootId: String?,
        cachedArtworksId: String?,
        cachedTombstonesId: String?
    ): DriveRootStructure {
        val active = files.values.filter { it.trashed != true }
        val root = cachedRootId?.let { files[it] }?.takeIf { it.trashed != true }
            ?: active.firstOrNull { it.isFolder && it.appProperties?.get("folioKind") == "root" }
            ?: createFolder("Folio", "root", mapOf("folioKind" to "root"))
        val artworks = cachedArtworksId?.let { files[it] }?.takeIf { it.trashed != true }
            ?: active.firstOrNull { it.isFolder && it.parents?.contains(root.id) == true && it.name == "Artworks" }
            ?: createFolder("Artworks", root.id, mapOf("folioKind" to "artworksRoot"))
        val tombstones = cachedTombstonesId?.let { files[it] }?.takeIf { it.trashed != true }
            ?: active.firstOrNull { it.isFolder && it.parents?.contains(root.id) == true && it.name == "Tombstones" }
            ?: createFolder("Tombstones", root.id, mapOf("folioKind" to "tombstonesRoot"))
        return DriveRootStructure(root.id, artworks.id, tombstones.id, null)
    }

    override suspend fun listFolioFiles(): List<DriveFile> = files.values.filter { it.trashed != true }

    override suspend fun createFolder(name: String, parentId: String, appProperties: Map<String, String>): DriveFile {
        val id = nextId()
        val file = DriveFile(id, name, GoogleDriveClient.FOLDER_MIME_TYPE, listOf(parentId), FolioDateUtils.nowIso(), null, null, appProperties, false)
        files[id] = file
        return file
    }

    override suspend fun uploadFile(
        name: String,
        mimeType: String,
        parentId: String,
        data: ByteArray,
        appProperties: Map<String, String>,
        existingFileId: String?
    ): DriveFile {
        val id = existingFileId ?: nextId()
        val parents = existingFileId?.let { files[it]?.parents } ?: listOf(parentId)
        val file = DriveFile(id, name, mimeType, parents, FolioDateUtils.nowIso(), data.size.toString(), null, appProperties, false)
        files[id] = file
        contents[id] = data
        return file
    }

    override suspend fun downloadData(fileId: String): ByteArray = contents[fileId] ?: error("Not found: $fileId")

    override suspend fun trashFile(fileId: String) {
        files[fileId]?.let { files[fileId] = it.copy(trashed = true) }
        files.entries.filter { it.value.parents?.contains(fileId) == true }.forEach { (k, v) ->
            files[k] = v.copy(trashed = true)
        }
    }
}
