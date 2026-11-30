package io.github.burugou05.folio.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.burugou05.folio.data.AndroidReleaseInfo
import io.github.burugou05.folio.data.ApkInstallLaunchResult
import io.github.burugou05.folio.data.AppUpdater
import io.github.burugou05.folio.data.GoogleAuthService
import io.github.burugou05.folio.data.GoogleDriveClient
import io.github.burugou05.folio.data.GoogleDriveTransport
import io.github.burugou05.folio.data.LibraryStorage
import io.github.burugou05.folio.data.LibrarySyncEngine
import io.github.burugou05.folio.data.PixivAuthService
import io.github.burugou05.folio.data.SemanticSearchEngine
import io.github.burugou05.folio.data.SyncErrorFormatter
import io.github.burugou05.folio.data.VisualAnalyzer
import io.github.burugou05.folio.data.XDownloadResult
import io.github.burugou05.folio.data.XMediaDownloader
import io.github.burugou05.folio.model.Artwork
import io.github.burugou05.folio.model.ArtworkMediaKind
import io.github.burugou05.folio.model.ArtworkPage
import io.github.burugou05.folio.model.ArtworkSearchResult
import io.github.burugou05.folio.model.FolioDateUtils
import io.github.burugou05.folio.model.GoogleSyncConfig
import io.github.burugou05.folio.model.LocalVisualAnalysis
import io.github.burugou05.folio.model.MediaKindFilter
import io.github.burugou05.folio.model.SearchMode
import io.github.burugou05.folio.model.SidebarFilter
import io.github.burugou05.folio.model.SortOrder
import io.github.burugou05.folio.model.SourceLink
import io.github.burugou05.folio.model.SyncState
import io.github.burugou05.folio.model.SyncStatus
import io.github.burugou05.folio.model.ViewerLayoutMode
import io.github.burugou05.folio.model.WorkKind
import io.github.burugou05.folio.model.newFolioUuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateDialogState {
    data object Checking : UpdateDialogState
    data object UpToDate : UpdateDialogState
    data class Available(
        val release: AndroidReleaseInfo,
        val downloadedApk: File? = null,
        val isDownloading: Boolean = false,
        val progress: Float = 0f,
        val statusMessage: String? = null
    ) : UpdateDialogState
    data class Error(val message: String) : UpdateDialogState
}

data class NavigationSnapshot(
    val selectedFilter: SidebarFilter,
    val selectedMediaKindFilter: MediaKindFilter,
    val selectedArtworkId: String?,
    val similarityAnchorId: String?,
    val searchText: String,
    val searchMode: SearchMode,
    val scrollIndex: Int = 0,
    val scrollOffset: Int = 0
)

data class PendingImportPayload(
    val uris: List<Uri> = emptyList(),
    val files: List<File> = emptyList(),
    val suggestedTitle: String = "",
    val suggestedArtist: String = "",
    val suggestedWorkKind: WorkKind? = null,
    val suggestedMediaKind: ArtworkMediaKind? = null,
    val suggestedTags: List<String> = emptyList(),
    val suggestedSourceUrl: String = "",
    val suggestedSourceLabel: String = "",
    val suggestedNote: String = "",
    val stagingDir: File? = null
) {
    val totalCount: Int get() = uris.size + files.size
}

class FolioViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("folio_prefs", Context.MODE_PRIVATE)

    val storage = LibraryStorage(application)
    val authService = GoogleAuthService(storage)
    val pixivAuthService = PixivAuthService(storage)
    private val searchEngine = SemanticSearchEngine()
    private val xDownloader = XMediaDownloader()
    private val appUpdater = AppUpdater()

    var artworks by mutableStateOf<List<Artwork>>(emptyList())
        private set
    var analysisCache by mutableStateOf<Map<String, LocalVisualAnalysis>>(emptyMap())
        private set
    var syncState by mutableStateOf(SyncState())
        private set
    var syncStatus by mutableStateOf<SyncStatus>(SyncStatus.Idle)
        private set
    var syncConfig by mutableStateOf(authService.config)
        private set
    var isSignedIn by mutableStateOf(authService.isSignedIn)
        private set
    var signedInEmail by mutableStateOf(authService.tokens?.userEmail)
        private set
    var signedInName by mutableStateOf(authService.tokens?.userName)
        private set

    var isPixivSignedIn by mutableStateOf(pixivAuthService.isSignedIn)
        private set
    var pixivAccountLabel by mutableStateOf(pixivAuthService.displayAccountLabel)
        private set

    var selectedFilter by mutableStateOf<SidebarFilter>(SidebarFilter.All)
    var selectedMediaKindFilter by mutableStateOf(MediaKindFilter.ALL)
    var searchText by mutableStateOf("")
    var searchMode by mutableStateOf(SearchMode.TEXT)
    var sortOrder by mutableStateOf(SortOrder.NEWEST)
    var gridColumns by mutableIntStateOf(2)
    var viewerLayoutMode by mutableStateOf(loadViewerLayoutMode())
        private set
    var selectedArtworkId by mutableStateOf<String?>(null)
    var similarityAnchorId by mutableStateOf<String?>(null)

    var pendingImport by mutableStateOf<PendingImportPayload?>(null)
    var prefilledXInput by mutableStateOf("")
    var isXLinkSheetVisible by mutableStateOf(false)
    var isSyncSheetVisible by mutableStateOf(false)
    var isHelpSheetVisible by mutableStateOf(false)
    var isIndexingInBackground by mutableStateOf(false)
        private set
    var indexingCompleted by mutableIntStateOf(0)
        private set
    var indexingTotal by mutableIntStateOf(0)
        private set
    var updateDialogState by mutableStateOf<UpdateDialogState?>(null)
        private set
    var pendingScrollRestore by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var errorMessage by mutableStateOf<String?>(null)

    private var currentScrollIndex = 0
    private var currentScrollOffset = 0

    private val backStack = mutableListOf<NavigationSnapshot>()
    private val forwardStack = mutableListOf<NavigationSnapshot>()
    var canGoBack by mutableStateOf(false)
        private set

    private var indexingJob: Job? = null
    private var autoSyncJob: Job? = null
    private var updateJob: Job? = null
    private var hasPerformedLaunchSync = false
    private var hasPerformedLaunchUpdateCheck = false

    init {
        loadAll()
        performLaunchSyncIfNeeded()
        performLaunchUpdateCheck()
    }

    fun loadAll() {
        artworks = storage.loadArtworks()
        analysisCache = storage.loadAnalysisCache()
        syncState = storage.loadSyncState()
        refreshAuthSnapshot()
        scheduleMissingAnalysis()
    }

    private fun refreshAuthSnapshot() {
        isSignedIn = authService.isSignedIn
        signedInEmail = authService.tokens?.userEmail
        signedInName = authService.tokens?.userName
        syncConfig = authService.config
    }

    private fun refreshPixivSnapshot() {
        isPixivSignedIn = pixivAuthService.isSignedIn
        pixivAccountLabel = pixivAuthService.displayAccountLabel
    }

    private fun loadViewerLayoutMode(): ViewerLayoutMode {
        val raw = prefs.getString("viewer_layout_mode", null) ?: return ViewerLayoutMode.SINGLE_PAGE
        return ViewerLayoutMode.entries.firstOrNull { it.name == raw } ?: ViewerLayoutMode.SINGLE_PAGE
    }

    fun updateViewerLayoutMode(mode: ViewerLayoutMode) {
        viewerLayoutMode = mode
        prefs.edit().putString("viewer_layout_mode", mode.name).apply()
    }

    private fun save(triggerAutoSync: Boolean = true) {
        storage.saveArtworks(artworks)
        if (triggerAutoSync) {
            scheduleAutoSyncIfNeeded()
        }
    }

    // MARK: - Derived Collections

    val favoritesCount: Int get() = artworks.count { it.isFavorite }
    val originalCount: Int get() = artworks.count { it.workKind == WorkKind.ORIGINAL }
    val derivativeCount: Int get() = artworks.count { it.workKind == WorkKind.DERIVATIVE }
    val multiPageCount: Int get() = artworks.count { it.pageCount > 1 }

    val allTags: List<Pair<String, Int>> get() = countedStrings(artworks.map { it.userVisibleTags })
    val allCharacters: List<Pair<String, Int>> get() = countedStrings(artworks.map { it.characters })

    val allArtists: List<Pair<String, Int>>
        get() {
            val counts = mutableMapOf<String, Int>()
            for (artwork in artworks) {
                val name = artwork.artist.trim()
                if (name.isNotEmpty()) counts[name] = (counts[name] ?: 0) + 1
            }
            return counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .map { it.key to it.value }
        }

    val allSeries: List<Pair<String, Int>>
        get() {
            val counts = mutableMapOf<String, Int>()
            for (artwork in artworks) {
                if (artwork.workKind == WorkKind.DERIVATIVE) {
                    val name = artwork.sourceSeries.trim()
                    if (name.isNotEmpty()) counts[name] = (counts[name] ?: 0) + 1
                }
            }
            return counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .map { it.key to it.value }
        }

    val selectedArtwork: Artwork?
        get() = selectedArtworkId?.let { id -> artworks.firstOrNull { it.id == id } }

    val similarityAnchorArtwork: Artwork?
        get() = similarityAnchorId?.let { id -> artworks.firstOrNull { it.id == id } }

    val filteredResults: List<ArtworkSearchResult>
        get() {
            val anchor = similarityAnchorArtwork
            if (anchor != null) {
                val similar = searchEngine.findVisuallySimilar(anchor, artworks, analysisCache)
                    .filter { matchesMediaKind(it.artwork) }
                val trimmed = searchText.trim()
                if (trimmed.isEmpty()) return similar
                val matchedIds = searchEngine.unifiedSearch(trimmed, similar.map { it.artwork }, analysisCache)
                    .map { it.artwork.id }.toSet()
                return similar.filter { it.artwork.id in matchedIds }
            }

            val base = artworks.filter { artwork ->
                if (!matchesMediaKind(artwork)) return@filter false
                when (val f = selectedFilter) {
                    SidebarFilter.All -> true
                    SidebarFilter.Favorites -> artwork.isFavorite
                    SidebarFilter.Original -> artwork.workKind == WorkKind.ORIGINAL
                    SidebarFilter.Derivative -> artwork.workKind == WorkKind.DERIVATIVE
                    SidebarFilter.MultiPage -> artwork.pageCount > 1
                    is SidebarFilter.Tag -> f.name in artwork.tags
                    is SidebarFilter.Character -> f.name in artwork.characters
                    is SidebarFilter.Artist -> artwork.artist == f.name
                    is SidebarFilter.Series -> artwork.workKind == WorkKind.DERIVATIVE && artwork.sourceSeries == f.name
                }
            }

            val trimmed = searchText.trim()
            if (trimmed.isNotEmpty()) {
                return searchEngine.unifiedSearch(trimmed, base, analysisCache)
            }

            val sorted = when (sortOrder) {
                SortOrder.NEWEST -> base.sortedByDescending { it.createdAtMillis }
                SortOrder.OLDEST -> base.sortedBy { it.createdAtMillis }
                SortOrder.TITLE_ASC -> base.sortedBy { it.displayTitle.lowercase() }
                SortOrder.ARTIST_ASC -> base.sortedBy { it.displayArtist.lowercase() }
            }
            return sorted.map { ArtworkSearchResult(artwork = it) }
        }

    private fun matchesMediaKind(artwork: Artwork): Boolean = when (selectedMediaKindFilter) {
        MediaKindFilter.ALL -> true
        MediaKindFilter.ILLUSTRATION -> artwork.mediaKind == ArtworkMediaKind.ILLUSTRATION
        MediaKindFilter.MANGA -> artwork.mediaKind == ArtworkMediaKind.MANGA
    }

    val isSyncing: Boolean
        get() = syncStatus is SyncStatus.Authenticating || syncStatus is SyncStatus.Syncing

    val driveRootFolderUrl: String?
        get() = syncState.rootFolderId?.takeIf { it.isNotEmpty() }?.let {
            "https://drive.google.com/drive/folders/$it"
        }

    private fun countedStrings(groups: List<List<String>>): List<Pair<String, Int>> {
        val counts = mutableMapOf<String, Int>()
        for (group in groups) {
            for (item in group.map { it.trim() }.filter { it.isNotEmpty() }.distinct()) {
                counts[item] = (counts[item] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key to it.value }
    }

    // MARK: - Navigation

    fun updateCurrentScrollPosition(index: Int, offset: Int) {
        currentScrollIndex = index
        currentScrollOffset = offset
    }

    fun consumePendingScrollRestore() {
        pendingScrollRestore = null
    }

    private fun currentSnapshot() = NavigationSnapshot(
        selectedFilter = selectedFilter,
        selectedMediaKindFilter = selectedMediaKindFilter,
        selectedArtworkId = selectedArtworkId,
        similarityAnchorId = similarityAnchorId,
        searchText = searchText,
        searchMode = searchMode,
        scrollIndex = currentScrollIndex,
        scrollOffset = currentScrollOffset
    )

    private fun isSameListContext(a: NavigationSnapshot, b: NavigationSnapshot): Boolean =
        a.selectedFilter == b.selectedFilter &&
            a.selectedMediaKindFilter == b.selectedMediaKindFilter &&
            a.similarityAnchorId == b.similarityAnchorId &&
            a.searchText == b.searchText &&
            a.searchMode == b.searchMode

    private fun performNavigation(mutate: () -> Unit) {
        val before = currentSnapshot()
        mutate()
        val after = currentSnapshot()
        if (before != after) {
            if (backStack.lastOrNull() != before) {
                backStack += before
                if (backStack.size > 50) backStack.removeAt(0)
            }
            forwardStack.clear()
            canGoBack = backStack.isNotEmpty()
            if (!isSameListContext(before, after)) {
                pendingScrollRestore = 0 to 0
            }
        }
    }

    fun openArtwork(artworkId: String) = performNavigation { selectedArtworkId = artworkId }
    fun closeArtwork() {
        if (selectedArtworkId != null) performNavigation { selectedArtworkId = null }
    }
    fun navigateToFilter(filter: SidebarFilter) = performNavigation {
        similarityAnchorId = null
        selectedArtworkId = null
        selectedFilter = filter
    }
    fun findSimilarArtworks(artworkId: String) = performNavigation {
        similarityAnchorId = artworkId
        selectedArtworkId = null
    }
    fun clearSimilaritySearch() {
        if (similarityAnchorId != null) performNavigation { similarityAnchorId = null }
    }

    fun goBack(): Boolean {
        while (backStack.isNotEmpty()) {
            val prev = backStack.removeAt(backStack.lastIndex)
            if (!isSnapshotValid(prev)) continue
            val current = currentSnapshot()
            forwardStack += current
            if (!isSameListContext(current, prev)) {
                pendingScrollRestore = prev.scrollIndex to prev.scrollOffset
            }
            selectedFilter = prev.selectedFilter
            selectedMediaKindFilter = prev.selectedMediaKindFilter
            selectedArtworkId = prev.selectedArtworkId
            similarityAnchorId = prev.similarityAnchorId
            searchText = prev.searchText
            searchMode = prev.searchMode
            canGoBack = backStack.isNotEmpty()
            return true
        }
        canGoBack = false
        if (selectedArtworkId != null) {
            selectedArtworkId = null
            return true
        }
        return false
    }

    private fun isSnapshotValid(snapshot: NavigationSnapshot): Boolean {
        if (snapshot.selectedArtworkId != null && artworks.none { it.id == snapshot.selectedArtworkId }) return false
        if (snapshot.similarityAnchorId != null && artworks.none { it.id == snapshot.similarityAnchorId }) return false
        return true
    }

    // MARK: - Artwork Creation & Mutations

    fun createArtwork(
        payload: PendingImportPayload,
        title: String,
        artist: String,
        workKind: WorkKind,
        mediaKind: ArtworkMediaKind = ArtworkMediaKind.ILLUSTRATION,
        sourceSeries: String,
        characters: List<String>,
        tags: List<String>,
        sourceUrl: String,
        sourceLabel: String,
        note: String,
        importAsSingle: Boolean
    ) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            runCatching {
                val links = buildList {
                    val trimmedUrl = sourceUrl.trim()
                    if (trimmedUrl.isNotEmpty()) {
                        add(SourceLink(urlString = trimmedUrl, label = sourceLabel.trim().ifEmpty { null }))
                    }
                }
                val cleanTags = normalizeList(tags).filterNot { it in ArtworkMediaKind.reservedTagNames }
                if (importAsSingle || payload.totalCount <= 1) {
                    val artworkId = newFolioUuid()
                    val pages = importPages(context, payload, artworkId)
                    val fallbackTitle = pages.firstOrNull()?.originalFileName?.substringBeforeLast('.') ?: "無題"
                    val now = FolioDateUtils.nowIso()
                    val artwork = Artwork(
                        id = artworkId,
                        title = title.trim().ifEmpty { fallbackTitle },
                        artist = artist.trim(),
                        workKind = workKind,
                        sourceSeries = if (workKind == WorkKind.DERIVATIVE) sourceSeries.trim() else "",
                        characters = normalizeList(characters),
                        tags = cleanTags,
                        sourceLinks = links,
                        pages = pages,
                        note = note.trim(),
                        isFavorite = false,
                        createdAt = now,
                        updatedAt = now
                    ).withMediaKind(mediaKind)
                    artworks = listOf(artwork) + artworks
                    save()
                    indexArtwork(artwork.id)
                } else {
                    val items = mutableListOf<Artwork>()
                    val now = FolioDateUtils.nowIso()
                    for (uri in payload.uris) {
                        val id = newFolioUuid()
                        val page = storage.importImageFromUri(context, uri, id)
                        items += Artwork(
                            id = id,
                            title = page.originalFileName.substringBeforeLast('.').ifEmpty { "無題" },
                            artist = artist.trim(),
                            workKind = workKind,
                            sourceSeries = if (workKind == WorkKind.DERIVATIVE) sourceSeries.trim() else "",
                            characters = normalizeList(characters),
                            tags = cleanTags,
                            sourceLinks = links,
                            pages = listOf(page),
                            createdAt = now,
                            updatedAt = now
                        ).withMediaKind(mediaKind)
                    }
                    for (file in payload.files) {
                        val id = newFolioUuid()
                        val page = storage.importImageFromFile(file, id)
                        items += Artwork(
                            id = id,
                            title = page.originalFileName.substringBeforeLast('.').ifEmpty { "無題" },
                            artist = artist.trim(),
                            workKind = workKind,
                            sourceSeries = if (workKind == WorkKind.DERIVATIVE) sourceSeries.trim() else "",
                            characters = normalizeList(characters),
                            tags = cleanTags,
                            sourceLinks = links,
                            pages = listOf(page),
                            createdAt = now,
                            updatedAt = now
                        ).withMediaKind(mediaKind)
                    }
                    artworks = items.reversed() + artworks
                    save()
                    items.forEach { indexArtwork(it.id) }
                }
            }.onFailure {
                errorMessage = "作品の追加に失敗しました: ${it.localizedMessage}"
            }
            clearPendingImport()
        }
    }

    private fun importPages(context: Context, payload: PendingImportPayload, artworkId: String): List<ArtworkPage> {
        val pages = mutableListOf<ArtworkPage>()
        for (uri in payload.uris) {
            pages += storage.importImageFromUri(context, uri, artworkId)
        }
        for (file in payload.files) {
            pages += storage.importImageFromFile(file, artworkId)
        }
        return pages
    }

    fun clearPendingImport() {
        pendingImport?.stagingDir?.let { dir ->
            if (dir.exists()) dir.deleteRecursively()
        }
        pendingImport = null
    }

    fun updateArtwork(updated: Artwork) {
        val idx = artworks.indexOfFirst { it.id == updated.id }
        if (idx < 0) return
        val normalized = updated.copy(
            characters = normalizeList(updated.characters),
            tags = normalizeList(updated.tags),
            sourceSeries = if (updated.workKind == WorkKind.ORIGINAL) "" else updated.sourceSeries,
            updatedAt = FolioDateUtils.nowIso()
        )
        artworks = artworks.toMutableList().apply { set(idx, normalized) }
        save()
    }

    fun toggleFavorite(artworkId: String) {
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        updateArtwork(item.copy(isFavorite = !item.isFavorite))
    }

    fun setMediaKind(artworkId: String, mediaKind: ArtworkMediaKind) {
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        updateArtwork(item.withMediaKind(mediaKind))
    }

    fun addTag(artworkId: String, tag: String) {
        val cleaned = tag.trim()
        if (cleaned.isEmpty()) return
        if (cleaned == ArtworkMediaKind.MANGA.tagName) {
            setMediaKind(artworkId, ArtworkMediaKind.MANGA)
            return
        }
        if (cleaned == ArtworkMediaKind.ILLUSTRATION.tagName) {
            setMediaKind(artworkId, ArtworkMediaKind.ILLUSTRATION)
            return
        }
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        if (cleaned !in item.tags) updateArtwork(item.copy(tags = item.tags + cleaned))
    }

    fun removeTag(artworkId: String, tag: String) {
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        updateArtwork(item.copy(tags = item.tags.filterNot { it == tag }))
    }

    fun addCharacter(artworkId: String, character: String) {
        val cleaned = character.trim()
        if (cleaned.isEmpty()) return
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        if (cleaned !in item.characters) updateArtwork(item.copy(characters = item.characters + cleaned))
    }

    fun removeCharacter(artworkId: String, character: String) {
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        updateArtwork(item.copy(characters = item.characters.filterNot { it == character }))
    }

    fun addSourceLink(artworkId: String, url: String, label: String?) {
        val cleaned = url.trim()
        if (cleaned.isEmpty()) return
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        val link = SourceLink(urlString = cleaned, label = label?.trim()?.ifEmpty { null })
        updateArtwork(item.copy(sourceLinks = item.sourceLinks + link))
    }

    fun removeSourceLink(artworkId: String, linkId: String) {
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        updateArtwork(item.copy(sourceLinks = item.sourceLinks.filterNot { it.id == linkId }))
    }

    fun appendPagesFromUris(artworkId: String, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val context = getApplication<Application>()
        val idx = artworks.indexOfFirst { it.id == artworkId }
        if (idx < 0) return
        val item = artworks[idx]
        val wasEmpty = item.pages.isEmpty()
        runCatching {
            val newPages = uris.map { storage.importImageFromUri(context, it, artworkId) }
            val updated = item.copy(pages = item.pages + newPages, updatedAt = FolioDateUtils.nowIso())
            artworks = artworks.toMutableList().apply { set(idx, updated) }
            save()
            if (wasEmpty || analysisCache[artworkId] == null) {
                indexArtwork(artworkId)
            }
        }.onFailure {
            errorMessage = "ページの追加に失敗しました: ${it.localizedMessage}"
        }
    }

    fun movePage(artworkId: String, fromIndex: Int, toIndex: Int) {
        val idx = artworks.indexOfFirst { it.id == artworkId }
        if (idx < 0) return
        val pages = artworks[idx].pages.toMutableList()
        if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) return
        val moved = pages.removeAt(fromIndex)
        pages.add(toIndex, moved)
        val updated = artworks[idx].copy(pages = pages, updatedAt = FolioDateUtils.nowIso())
        artworks = artworks.toMutableList().apply { set(idx, updated) }
        save()
        if (fromIndex == 0 || toIndex == 0) indexArtwork(artworkId)
    }

    fun setCoverPage(artworkId: String, pageId: String) {
        val item = artworks.firstOrNull { it.id == artworkId } ?: return
        val pageIndex = item.pages.indexOfFirst { it.id == pageId }
        if (pageIndex > 0) movePage(artworkId, pageIndex, 0)
    }

    fun removePage(artworkId: String, pageId: String) {
        val idx = artworks.indexOfFirst { it.id == artworkId }
        if (idx < 0) return
        val item = artworks[idx]
        if (item.pages.size <= 1) return
        val pageIndex = item.pages.indexOfFirst { it.id == pageId }
        if (pageIndex < 0) return
        val removed = item.pages[pageIndex]
        storage.removePageFile(removed)
        val updated = item.copy(
            pages = item.pages.filterNot { it.id == pageId },
            updatedAt = FolioDateUtils.nowIso()
        )
        artworks = artworks.toMutableList().apply { set(idx, updated) }
        save()
        if (pageIndex == 0) indexArtwork(artworkId)
    }

    fun deleteArtwork(artworkId: String) {
        if (artworks.none { it.id == artworkId }) return
        artworks = artworks.filterNot { it.id == artworkId }
        storage.removeArtworkDirectory(artworkId)
        storage.removeAnalysis(artworkId)
        if (analysisCache.containsKey(artworkId) || analysisCache.containsKey(artworkId.uppercase())) {
            analysisCache = analysisCache.filterKeys { !it.equals(artworkId, ignoreCase = true) }
        }
        if (syncState.recordFor(artworkId) != null) {
            val nextPending = syncState.pendingDeletions.toMutableMap().apply {
                put(artworkId.uppercase(), FolioDateUtils.nowIso())
            }
            syncState = syncState.copy(pendingDeletions = nextPending)
            storage.saveSyncState(syncState)
        }
        if (selectedArtworkId == artworkId) selectedArtworkId = null
        if (similarityAnchorId == artworkId) similarityAnchorId = null
        backStack.removeAll { it.selectedArtworkId == artworkId || it.similarityAnchorId == artworkId }
        forwardStack.removeAll { it.selectedArtworkId == artworkId || it.similarityAnchorId == artworkId }
        canGoBack = backStack.isNotEmpty()
        save()
    }

    // MARK: - X / pixiv Media Download & Share Intent

    suspend fun savePixivSessionFromCookies(rawCookieHeader: String?): Boolean {
        val ok = pixivAuthService.saveFromRawCookieHeader(rawCookieHeader)
        refreshPixivSnapshot()
        return ok
    }

    suspend fun saveManualPixivSession(rawInput: String): Boolean {
        val ok = pixivAuthService.saveManualSessionId(rawInput)
        refreshPixivSnapshot()
        return ok
    }

    fun signOutFromPixiv() {
        pixivAuthService.signOut()
        refreshPixivSnapshot()
    }

    suspend fun downloadFromX(input: String): Result<XDownloadResult> {
        return runCatching {
            xDownloader.download(
                context = getApplication(),
                input = input,
                pixivCookieHeader = pixivAuthService.cookieHeaderValue
            )
        }
    }

    fun quickImportFromX(result: XDownloadResult) {
        val defaultMediaKind = result.suggestedMediaKind
            ?: if (result.imageFiles.size > 1) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION
        val payload = PendingImportPayload(
            files = result.imageFiles,
            suggestedTitle = result.suggestedTitle,
            suggestedArtist = result.suggestedArtist,
            suggestedWorkKind = result.suggestedWorkKind,
            suggestedMediaKind = defaultMediaKind,
            suggestedTags = result.suggestedTags,
            suggestedSourceUrl = result.sourceLink?.urlString.orEmpty(),
            suggestedSourceLabel = result.sourceLink?.label.orEmpty(),
            suggestedNote = result.note,
            stagingDir = result.stagingDir
        )
        createArtwork(
            payload = payload,
            title = result.suggestedTitle,
            artist = result.suggestedArtist,
            workKind = result.suggestedWorkKind ?: WorkKind.ORIGINAL,
            mediaKind = defaultMediaKind,
            sourceSeries = "",
            characters = emptyList(),
            tags = result.suggestedTags,
            sourceUrl = result.sourceLink?.urlString.orEmpty(),
            sourceLabel = result.sourceLink?.label.orEmpty(),
            note = result.note,
            importAsSingle = true
        )
    }

    fun queueImportFromX(result: XDownloadResult) {
        clearPendingImport()
        pendingImport = PendingImportPayload(
            files = result.imageFiles,
            suggestedTitle = result.suggestedTitle,
            suggestedArtist = result.suggestedArtist,
            suggestedWorkKind = result.suggestedWorkKind,
            suggestedMediaKind = result.suggestedMediaKind
                ?: if (result.imageFiles.size > 1) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION,
            suggestedTags = result.suggestedTags,
            suggestedSourceUrl = result.sourceLink?.urlString.orEmpty(),
            suggestedSourceLabel = result.sourceLink?.label.orEmpty(),
            suggestedNote = result.note,
            stagingDir = result.stagingDir
        )
    }

    @Suppress("DEPRECATION")
    fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val type = intent.type.orEmpty()
                if (type.startsWith("text/")) {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
                    if (sharedText.isNotEmpty()) {
                        prefilledXInput = sharedText
                        isXLinkSheetVisible = true
                    }
                } else if (type.startsWith("image/")) {
                    val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    } else {
                        intent.getParcelableExtra(Intent.EXTRA_STREAM)
                    }
                    if (uri != null) {
                        clearPendingImport()
                        pendingImport = PendingImportPayload(uris = listOf(uri))
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!uris.isNullOrEmpty()) {
                    clearPendingImport()
                    pendingImport = PendingImportPayload(uris = uris)
                }
            }
        }
    }

    // MARK: - Google Drive Sync

    fun updateSyncConfig(config: GoogleSyncConfig) {
        authService.updateConfig(config)
        syncConfig = authService.config
    }

    fun signInToGoogleDrive(context: Context) {
        if (isSyncing) return
        viewModelScope.launch {
            syncStatus = SyncStatus.Authenticating
            runCatching {
                authService.signIn(context)
            }.onSuccess {
                refreshAuthSnapshot()
                syncStatus = SyncStatus.Idle
                syncWithGoogleDrive(userInitiated = true)
            }.onFailure { err ->
                refreshAuthSnapshot()
                syncStatus = SyncStatus.Error(SyncErrorFormatter.format(err))
            }
        }
    }

    fun signOutFromGoogleDrive() {
        autoSyncJob?.cancel()
        authService.signOut()
        syncState = SyncState()
        storage.saveSyncState(syncState)
        refreshAuthSnapshot()
        syncStatus = SyncStatus.Idle
    }

    fun performLaunchSyncIfNeeded() {
        if (hasPerformedLaunchSync) return
        hasPerformedLaunchSync = true
        if (authService.isSignedIn && authService.config.autoSyncEnabled) {
            syncWithGoogleDrive(userInitiated = false)
        }
    }

    private fun performLaunchUpdateCheck() {
        if (hasPerformedLaunchUpdateCheck) return
        hasPerformedLaunchUpdateCheck = true
        checkForUpdates(userInitiated = false)
    }

    fun checkForUpdates(userInitiated: Boolean = true) {
        updateJob?.cancel()
        if (userInitiated) {
            updateDialogState = UpdateDialogState.Checking
        }
        updateJob = viewModelScope.launch {
            when (val result = appUpdater.checkForUpdates()) {
                is AppUpdater.CheckResult.UpdateAvailable -> {
                    updateDialogState = UpdateDialogState.Available(result.release)
                }
                is AppUpdater.CheckResult.UpToDate -> {
                    if (userInitiated) updateDialogState = UpdateDialogState.UpToDate
                }
                is AppUpdater.CheckResult.Failed -> {
                    if (userInitiated) updateDialogState = UpdateDialogState.Error(result.message)
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context, release: AndroidReleaseInfo) {
        val current = updateDialogState as? UpdateDialogState.Available
        if (current?.isDownloading == true) return
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            updateDialogState = UpdateDialogState.Available(
                release = release,
                isDownloading = true,
                progress = 0f,
                statusMessage = "APK をダウンロードしています..."
            )
            runCatching {
                appUpdater.downloadAndVerifyApk(context, release) { progress ->
                    viewModelScope.launch(Dispatchers.Main.immediate) {
                        val state = updateDialogState as? UpdateDialogState.Available
                        if (state?.isDownloading == true) {
                            updateDialogState = state.copy(
                                progress = progress,
                                statusMessage = "ダウンロード中... ${(progress * 100).toInt()}%"
                            )
                        }
                    }
                }
            }.onSuccess { apkFile ->
                installDownloadedApk(context, apkFile, release)
            }.onFailure { err ->
                updateDialogState = UpdateDialogState.Available(
                    release = release,
                    isDownloading = false,
                    progress = 0f,
                    statusMessage = "更新エラー: ${err.localizedMessage ?: "ダウンロードに失敗しました。"}"
                )
            }
        }
    }

    fun installDownloadedApk(context: Context, apkFile: File, release: AndroidReleaseInfo) {
        runCatching {
            appUpdater.installApk(context, apkFile)
        }.onSuccess { res ->
            updateDialogState = when (res) {
                ApkInstallLaunchResult.PermissionSettingsOpened -> UpdateDialogState.Available(
                    release = release,
                    downloadedApk = apkFile,
                    statusMessage = "設定画面で「この提供元のアプリを許可」をオンにしてから、もう一度「インストール」を押してください。"
                )
                ApkInstallLaunchResult.LaunchedInstaller -> null
            }
        }.onFailure { err ->
            updateDialogState = UpdateDialogState.Available(
                release = release,
                downloadedApk = apkFile,
                statusMessage = "インストーラの起動に失敗しました: ${err.localizedMessage ?: "不明なエラー"}"
            )
        }
    }

    fun dismissUpdateDialog() {
        updateDialogState = null
    }

    fun syncWithGoogleDrive(
        userInitiated: Boolean = true,
        customTransport: GoogleDriveTransport? = null
    ) {
        if (isSyncing) return
        if (customTransport == null && !authService.isSignedIn) {
            if (userInitiated) isSyncSheetVisible = true
            return
        }

        autoSyncJob?.cancel()
        viewModelScope.launch {
            syncStatus = SyncStatus.Syncing("同期の準備をしています...")
            val transport = customTransport ?: GoogleDriveClient { authService.validAccessToken() }
            val engine = LibrarySyncEngine(transport)
            val snapshotArtworks = artworks
            val snapshotState = syncState

            runCatching {
                engine.sync(snapshotArtworks, snapshotState, storage) { message ->
                    syncStatus = SyncStatus.Syncing(message)
                }
            }.onSuccess { result ->
                val snapshotById = snapshotArtworks.associateBy { it.id }
                val merged = result.artworks.toMutableList()
                val mergedIds = merged.map { it.id }.toMutableSet()
                for (current in artworks) {
                    val before = snapshotById[current.id]
                    if (before != null) {
                        if (current.updatedAtMillis > before.updatedAtMillis) {
                            val idx = merged.indexOfFirst { it.id == current.id }
                            if (idx >= 0 && current.updatedAtMillis >= merged[idx].updatedAtMillis) {
                                merged[idx] = current
                            }
                        }
                    } else if (result.syncState.pendingDeletionFor(current.id) == null && current.id !in mergedIds) {
                        merged.add(0, current)
                        mergedIds += current.id
                    }
                }

                artworks = merged
                syncState = result.syncState
                if (selectedArtworkId != null && artworks.none { it.id == selectedArtworkId }) {
                    selectedArtworkId = null
                }
                if (similarityAnchorId != null && artworks.none { it.id == similarityAnchorId }) {
                    similarityAnchorId = null
                }
                save(triggerAutoSync = false)
                storage.saveSyncState(syncState)
                syncStatus = SyncStatus.Succeeded(result.summary)

                if (result.artworkIdsNeedingAnalysis.isNotEmpty()) {
                    scheduleMissingAnalysis()
                }
            }.onFailure { err ->
                val msg = SyncErrorFormatter.format(err)
                syncStatus = SyncStatus.Error(msg)
                if (userInitiated && !isSyncSheetVisible) {
                    errorMessage = "Google Drive 同期エラー: $msg"
                }
            }
        }
    }

    private fun scheduleAutoSyncIfNeeded() {
        if (!authService.isSignedIn || !authService.config.autoSyncEnabled) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            delay(2_500L)
            syncWithGoogleDrive(userInitiated = false)
        }
    }

    // MARK: - Background Visual Analysis

    fun reindexAllArtworks() {
        runBatchAnalysis(artworks.map { it.id })
    }

    private fun scheduleMissingAnalysis() {
        val missing = artworks.filter {
            analysisCache[it.id.uppercase()] == null && analysisCache[it.id] == null && it.coverPage != null
        }.map { it.id }
        if (missing.isNotEmpty()) runBatchAnalysis(missing)
    }

    private fun indexArtwork(artworkId: String) {
        viewModelScope.launch {
            val cover = artworks.firstOrNull { it.id == artworkId }?.coverPage ?: return@launch
            val analysis = VisualAnalyzer.analyzeImage(storage.fileFor(cover)) ?: return@launch
            val key = artworkId.uppercase()
            val updated = analysisCache.toMutableMap().apply { put(key, analysis) }
            analysisCache = updated
            storage.upsertAnalysis(key, analysis)
        }
    }

    private fun runBatchAnalysis(ids: List<String>) {
        indexingJob?.cancel()
        indexingJob = viewModelScope.launch {
            isIndexingInBackground = true
            indexingCompleted = 0
            indexingTotal = ids.size
            try {
                val updated = analysisCache.toMutableMap()
                for ((idx, id) in ids.withIndex()) {
                    val cover = artworks.firstOrNull { it.id == id }?.coverPage
                    if (cover != null) {
                        val analysis = VisualAnalyzer.analyzeImage(storage.fileFor(cover))
                        if (analysis != null) {
                            val key = id.uppercase()
                            updated[key] = analysis
                            storage.upsertAnalysis(key, analysis)
                            analysisCache = updated.toMap()
                        }
                    }
                    indexingCompleted = idx + 1
                }
            } finally {
                isIndexingInBackground = false
                indexingCompleted = 0
                indexingTotal = 0
            }
        }
    }

    private fun normalizeList(items: List<String>): List<String> =
        items.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
