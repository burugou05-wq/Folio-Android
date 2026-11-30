package io.github.burugou05.folio.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import io.github.burugou05.folio.BuildConfig
import io.github.burugou05.folio.model.Artwork
import io.github.burugou05.folio.model.ArtworkPage
import io.github.burugou05.folio.model.FolioJson
import io.github.burugou05.folio.model.GoogleAuthTokens
import io.github.burugou05.folio.model.GoogleSyncConfig
import io.github.burugou05.folio.model.LocalVisualAnalysis
import io.github.burugou05.folio.model.PixivSession
import io.github.burugou05.folio.model.SyncState
import io.github.burugou05.folio.model.newFolioUuid
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.InputStream

class LibraryStorage(
    val rootDir: File,
    private val appContext: Context? = null
) {

    constructor(context: Context) : this(File(context.filesDir, "Folio"), context.applicationContext)

    val metadataFile: File get() = File(rootDir, "library.json")
    val analysisCacheFile: File get() = File(rootDir, "local-analysis-cache.json")
    val analysisDbFile: File get() = File(rootDir, "local-analysis-cache.sqlite")
    val syncStateFile: File get() = File(rootDir, "sync-state.json")
    val authTokensFile: File get() = File(rootDir, "auth-tokens.json")
    val pixivSessionFile: File get() = File(rootDir, "pixiv-session.json")
    val syncConfigFile: File get() = File(rootDir, "sync-config.json")
    val artworksDir: File get() = File(rootDir, "Artworks")

    private val sqliteCacheStore: VisualAnalysisCacheStore? by lazy {
        appContext?.let { ctx ->
            ensureDirectories()
            VisualAnalysisCacheStore(ctx, analysisDbFile)
        }
    }

    fun ensureDirectories() {
        if (!rootDir.exists()) rootDir.mkdirs()
        if (!artworksDir.exists()) artworksDir.mkdirs()
    }

    fun loadArtworks(): List<Artwork> {
        ensureDirectories()
        if (!metadataFile.exists()) return emptyList()
        return runCatching {
            FolioJson.codec.decodeFromString<List<Artwork>>(metadataFile.readText())
        }.getOrDefault(emptyList())
    }

    fun saveArtworks(artworks: List<Artwork>) {
        ensureDirectories()
        val json = FolioJson.codec.encodeToString(artworks)
        atomicWrite(metadataFile, json.toByteArray(Charsets.UTF_8))
    }

    fun loadAnalysisCache(): Map<String, LocalVisualAnalysis> {
        val store = sqliteCacheStore
        if (store != null) {
            val sqliteEntries = runCatching { store.loadAll() }.getOrNull()
            if (sqliteEntries != null) {
                if (analysisCacheFile.exists()) {
                    val legacy = loadLegacyJsonAnalysisCache()
                    val missing = legacy.filterKeys { it.uppercase() !in sqliteEntries }
                    if (missing.isNotEmpty()) {
                        runCatching { store.upsertAll(missing) }
                    }
                    runCatching { analysisCacheFile.delete() }
                    if (missing.isNotEmpty()) {
                        return LinkedHashMap(sqliteEntries).apply {
                            missing.forEach { (k, v) -> put(k.uppercase(), v) }
                        }
                    }
                }
                return sqliteEntries
            }
        }
        return loadLegacyJsonAnalysisCache()
    }

    private fun loadLegacyJsonAnalysisCache(): Map<String, LocalVisualAnalysis> {
        if (!analysisCacheFile.exists()) return emptyMap()
        return runCatching {
            FolioJson.codec.decodeFromString<Map<String, LocalVisualAnalysis>>(analysisCacheFile.readText())
                .mapKeys { it.key.uppercase() }
        }.getOrDefault(emptyMap())
    }

    fun saveAnalysisCache(cache: Map<String, LocalVisualAnalysis>) {
        ensureDirectories()
        val store = sqliteCacheStore
        if (store != null) {
            val ok = runCatching {
                store.upsertAll(cache)
                store.pruneMissing(cache.keys)
            }.isSuccess
            if (ok) return
        }
        val json = FolioJson.codec.encodeToString(cache)
        atomicWrite(analysisCacheFile, json.toByteArray(Charsets.UTF_8))
    }

    fun upsertAnalysis(artworkId: String, analysis: LocalVisualAnalysis) {
        ensureDirectories()
        val store = sqliteCacheStore
        if (store != null) {
            val ok = runCatching { store.upsert(artworkId, analysis) }.isSuccess
            if (ok) return
        }
        val current = loadLegacyJsonAnalysisCache().toMutableMap()
        current[artworkId.uppercase()] = analysis
        val json = FolioJson.codec.encodeToString(current)
        atomicWrite(analysisCacheFile, json.toByteArray(Charsets.UTF_8))
    }

    fun removeAnalysis(artworkId: String) {
        val store = sqliteCacheStore
        if (store != null) {
            val ok = runCatching { store.remove(artworkId) }.isSuccess
            if (ok) return
        }
        if (analysisCacheFile.exists()) {
            val current = loadLegacyJsonAnalysisCache().toMutableMap()
            if (current.remove(artworkId.uppercase()) != null) {
                val json = FolioJson.codec.encodeToString(current)
                atomicWrite(analysisCacheFile, json.toByteArray(Charsets.UTF_8))
            }
        }
    }

    fun loadSyncState(): SyncState {
        if (!syncStateFile.exists()) return SyncState()
        return runCatching {
            FolioJson.codec.decodeFromString<SyncState>(syncStateFile.readText())
        }.getOrDefault(SyncState())
    }

    fun saveSyncState(state: SyncState) {
        ensureDirectories()
        val json = FolioJson.codec.encodeToString(state)
        atomicWrite(syncStateFile, json.toByteArray(Charsets.UTF_8))
    }

    fun loadAuthTokens(): GoogleAuthTokens? {
        if (!authTokensFile.exists()) return null
        return runCatching {
            FolioJson.codec.decodeFromString<GoogleAuthTokens>(authTokensFile.readText())
        }.getOrNull()
    }

    fun saveAuthTokens(tokens: GoogleAuthTokens) {
        ensureDirectories()
        val json = FolioJson.codec.encodeToString(tokens)
        atomicWrite(authTokensFile, json.toByteArray(Charsets.UTF_8))
    }

    fun clearAuthTokens() {
        if (authTokensFile.exists()) {
            authTokensFile.delete()
        }
    }

    fun loadPixivSession(): PixivSession? {
        if (!pixivSessionFile.exists()) return null
        return runCatching {
            FolioJson.codec.decodeFromString<PixivSession>(pixivSessionFile.readText())
        }.getOrNull()
    }

    fun savePixivSession(session: PixivSession) {
        ensureDirectories()
        val json = FolioJson.codec.encodeToString(session)
        atomicWrite(pixivSessionFile, json.toByteArray(Charsets.UTF_8))
    }

    fun clearPixivSession() {
        if (pixivSessionFile.exists()) {
            pixivSessionFile.delete()
        }
    }

    fun bundledDefaultSyncConfig(): GoogleSyncConfig = GoogleSyncConfig(
        clientId = BuildConfig.FOLIO_GOOGLE_CLIENT_ID.trim(),
        clientSecret = BuildConfig.FOLIO_GOOGLE_CLIENT_SECRET.trim(),
        autoSyncEnabled = true
    )

    fun loadSyncConfig(): GoogleSyncConfig {
        val defaults = bundledDefaultSyncConfig()
        if (!syncConfigFile.exists()) return defaults
        val decoded = runCatching {
            FolioJson.codec.decodeFromString<GoogleSyncConfig>(syncConfigFile.readText())
        }.getOrNull() ?: return defaults
        return if (decoded.clientId.isNotBlank()) {
            decoded
        } else {
            defaults.copy(autoSyncEnabled = decoded.autoSyncEnabled)
        }
    }

    fun saveSyncConfig(config: GoogleSyncConfig) {
        ensureDirectories()
        val json = FolioJson.codec.encodeToString(config)
        atomicWrite(syncConfigFile, json.toByteArray(Charsets.UTF_8))
    }

    fun fileFor(page: ArtworkPage): File {
        val cleanRelative = page.relativePath.replace("\\", "/").removePrefix("/")
        return File(rootDir, cleanRelative)
    }

    fun importImageFromUri(context: Context, uri: Uri, artworkId: String): ArtworkPage {
        ensureDirectories()
        val artworkDir = File(artworksDir, artworkId.uppercase()).apply { mkdirs() }
        val originalName = queryDisplayName(context, uri) ?: "image.png"
        val ext = originalName.substringAfterLast('.', "").lowercase().ifEmpty {
            mimeToExtension(context.contentResolver.getType(uri))
        }
        val pageId = newFolioUuid()
        val fileName = "$pageId.$ext"
        val destFile = File(artworkDir, fileName)

        context.contentResolver.openInputStream(uri)?.use { input ->
            copyToFile(input, destFile)
        } ?: error("選択された画像を読み込めませんでした")

        val dims = readPixelDimensions(destFile)
        val relativePath = "Artworks/${artworkId.uppercase()}/$fileName"
        return ArtworkPage(
            id = pageId,
            relativePath = relativePath,
            originalFileName = originalName,
            pixelWidth = dims.first,
            pixelHeight = dims.second,
            fileSizeBytes = destFile.length()
        )
    }

    fun importImageFromFile(sourceFile: File, artworkId: String, originalName: String? = null): ArtworkPage {
        ensureDirectories()
        val artworkDir = File(artworksDir, artworkId.uppercase()).apply { mkdirs() }
        val resolvedName = originalName ?: sourceFile.name
        val ext = resolvedName.substringAfterLast('.', "").lowercase().ifEmpty { "png" }
        val pageId = newFolioUuid()
        val fileName = "$pageId.$ext"
        val destFile = File(artworkDir, fileName)
        sourceFile.copyTo(destFile, overwrite = true)

        val dims = readPixelDimensions(destFile)
        return ArtworkPage(
            id = pageId,
            relativePath = "Artworks/${artworkId.uppercase()}/$fileName",
            originalFileName = resolvedName,
            pixelWidth = dims.first,
            pixelHeight = dims.second,
            fileSizeBytes = destFile.length()
        )
    }

    fun writeSyncedPageData(bytes: ByteArray, artworkId: String, page: ArtworkPage): File {
        ensureDirectories()
        val artworkDir = File(artworksDir, artworkId.uppercase()).apply { mkdirs() }
        val rawName = page.relativePath.replace("\\", "/").substringAfterLast('/')
        val ext = rawName.substringAfterLast('.', "").ifEmpty { "png" }.lowercase()
        val safeName = rawName.ifEmpty { "${page.id.uppercase()}.$ext" }
        val destFile = File(artworkDir, safeName)
        atomicWrite(destFile, bytes)
        return destFile
    }

    fun removePageFile(page: ArtworkPage) {
        val f = fileFor(page)
        if (f.exists()) f.delete()
    }

    fun removeArtworkDirectory(artworkId: String) {
        val dir = File(artworksDir, artworkId.uppercase())
        if (dir.exists()) dir.deleteRecursively()
    }

    fun readPixelDimensions(file: File): Pair<Int, Int> {
        if (!file.exists()) return 0 to 0
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
        }.getOrDefault(0 to 0)
    }

    private fun copyToFile(input: InputStream, dest: File) {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        tmp.outputStream().use { output -> input.copyTo(output) }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: rootDir
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun mimeToExtension(mimeType: String?): String = when (mimeType?.lowercase()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/heic" -> "heic"
        "image/heif" -> "heif"
        "image/bmp" -> "bmp"
        else -> "png"
    }
}
