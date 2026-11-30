package io.github.burugou05.folio.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ViewDay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.burugou05.folio.model.Artwork
import io.github.burugou05.folio.model.ArtworkMediaKind
import io.github.burugou05.folio.model.SidebarFilter
import io.github.burugou05.folio.model.ViewerLayoutMode
import io.github.burugou05.folio.model.WorkKind
import io.github.burugou05.folio.ui.FolioViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

internal object ViewerZoomMath {
    fun fittedContentSize(container: IntSize, intrinsic: Size): Size {
        if (container.width <= 0 || container.height <= 0) return Size.Zero
        val cw = container.width.toFloat()
        val ch = container.height.toFloat()
        if (intrinsic.width <= 0f || intrinsic.height <= 0f) return Size(cw, ch)
        val aspectC = cw / ch
        val aspectI = intrinsic.width / intrinsic.height
        return if (aspectI > aspectC) {
            Size(cw, cw / aspectI)
        } else {
            Size(ch * aspectI, ch)
        }
    }

    fun maxPanOffset(container: IntSize, fitted: Size, scale: Float): Offset {
        if (container.width <= 0 || container.height <= 0 || scale <= 1f) return Offset.Zero
        val maxX = ((fitted.width * scale - container.width) / 2f).coerceAtLeast(0f)
        val maxY = ((fitted.height * scale - container.height) / 2f).coerceAtLeast(0f)
        return Offset(maxX, maxY)
    }

    fun clampOffset(raw: Offset, container: IntSize, fitted: Size, scale: Float): Offset {
        if (scale <= 1f) return Offset.Zero
        val max = maxPanOffset(container, fitted, scale)
        return Offset(
            x = raw.x.coerceIn(-max.x, max.x),
            y = raw.y.coerceIn(-max.y, max.y)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtworkViewerScreen(
    viewModel: FolioViewModel,
    artwork: Artwork,
    isExpandedWidth: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // Persisted layout mode (matches macOS @AppStorage viewer layout mode)
    val layoutMode = viewModel.viewerLayoutMode
    var showOverlayControls by remember { mutableStateOf(true) }
    var showInspectorSheet by remember { mutableStateOf(false) }
    var showTwoPaneInspector by remember { mutableStateOf(true) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val pageCount = artwork.pages.size.coerceAtLeast(1)
    var currentPageIndex by remember(artwork.id) { mutableIntStateOf(0) }
    var activeZoomScale by remember(artwork.id) { mutableFloatStateOf(1f) }
    var zoomResetTrigger by remember(artwork.id) { mutableIntStateOf(0) }

    // Swipe-up / swipe-down to dismiss state (when scale == 1f in horizontal pager mode)
    var dismissDragY by remember(artwork.id) { mutableFloatStateOf(0f) }
    var isDraggingDismiss by remember(artwork.id) { mutableStateOf(false) }
    val animatedDismissY by animateFloatAsState(
        targetValue = if (isDraggingDismiss) dismissDragY else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "dismissY"
    )
    val dismissThresholdPx = with(density) { 120.dp.toPx() }

    val scrollListState = key(artwork.id) { rememberLazyListState() }
    val pagerState = key(artwork.id) {
        rememberPagerState(initialPage = 0, pageCount = { artwork.pages.size.coerceAtLeast(1) })
    }

    LaunchedEffect(artwork.id, artwork.pages.size) {
        val maxIdx = (artwork.pages.size - 1).coerceAtLeast(0)
        if (currentPageIndex > maxIdx) currentPageIndex = maxIdx
        if (pagerState.currentPage > maxIdx && artwork.pages.isNotEmpty()) {
            pagerState.scrollToPage(maxIdx)
        }
    }

    LaunchedEffect(pagerState.currentPage, layoutMode) {
        if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
            currentPageIndex = pagerState.currentPage.coerceIn(0, (artwork.pages.size - 1).coerceAtLeast(0))
            activeZoomScale = 1f
        }
    }

    LaunchedEffect(scrollListState.firstVisibleItemIndex, layoutMode) {
        if (layoutMode == ViewerLayoutMode.VERTICAL_SCROLL) {
            currentPageIndex = scrollListState.firstVisibleItemIndex.coerceIn(0, (artwork.pages.size - 1).coerceAtLeast(0))
        }
    }

    val appendPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.appendPagesFromUris(artwork.id, uris)
        }
    }

    val bgAlpha = (1f - (abs(animatedDismissY) / with(density) { 420.dp.toPx() })).coerceIn(0.35f, 1f)

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = bgAlpha))
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .graphicsLayer {
                    translationY = animatedDismissY
                }
        ) {
            if (artwork.pages.isEmpty()) {
                Text(
                    text = "画像がありません",
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.Center)
                )
            } else if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
                HorizontalPager(
                    state = pagerState,
                    key = { idx ->
                        artwork.pages.getOrNull(idx)?.id ?: "empty-$idx"
                    },
                    userScrollEnabled = activeZoomScale <= 1.02f,
                    pageSpacing = 16.dp,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val safeIdx = pageIndex.coerceIn(0, artwork.pages.lastIndex)
                    val page = artwork.pages[safeIdx]
                    val file = viewModel.storage.fileFor(page)
                    val imageRequest = remember(file.absolutePath, file.length()) {
                        ImageRequest.Builder(context)
                            .data(file)
                            .size(4096)
                            .build()
                    }
                    ZoomablePhotoBox(
                        pageKey = "${artwork.id}:${page.id}:$zoomResetTrigger",
                        model = imageRequest,
                        intrinsicHint = Size(page.pixelWidth.toFloat(), page.pixelHeight.toFloat()),
                        horizontalPagerMode = true,
                        onScaleChanged = { newScale ->
                            if (safeIdx == pagerState.currentPage) {
                                activeZoomScale = newScale
                            }
                        },
                        onSingleTap = { showOverlayControls = !showOverlayControls },
                        onTurnPage = { delta ->
                            val next = (safeIdx + delta).coerceIn(0, artwork.pages.lastIndex)
                            if (next != safeIdx) {
                                scope.launch { pagerState.animateScrollToPage(next) }
                            }
                        },
                        onVerticalDismissDrag = { deltaY ->
                            isDraggingDismiss = true
                            dismissDragY += deltaY
                        },
                        onVerticalDismissEnd = {
                            isDraggingDismiss = false
                            if (abs(dismissDragY) > dismissThresholdPx) {
                                onBack()
                            } else {
                                dismissDragY = 0f
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                LazyColumn(
                    state = scrollListState,
                    contentPadding = PaddingValues(top = 84.dp, bottom = 96.dp, start = 4.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(artwork.pages, key = { _, p -> p.id }) { idx, page ->
                        val file = viewModel.storage.fileFor(page)
                        val imageRequest = remember(file.absolutePath, file.length()) {
                            ImageRequest.Builder(context)
                                .data(file)
                                .size(4096)
                                .build()
                        }
                        val aspect = if (page.pixelWidth > 0 && page.pixelHeight > 0) {
                            page.pixelWidth.toFloat() / page.pixelHeight.toFloat()
                        } else {
                            0.75f
                        }
                        ZoomablePhotoBox(
                            pageKey = "${artwork.id}:${page.id}:v:$zoomResetTrigger",
                            model = imageRequest,
                            intrinsicHint = Size(page.pixelWidth.toFloat(), page.pixelHeight.toFloat()),
                            horizontalPagerMode = false,
                            onScaleChanged = { newScale ->
                                if (idx == currentPageIndex) activeZoomScale = newScale
                            },
                            onSingleTap = { showOverlayControls = !showOverlayControls },
                            onVerticalDismissDrag = {},
                            onVerticalDismissEnd = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect.coerceIn(0.25f, 4f))
                        )
                    }
                }
            }

            // X-style Top Overlay Scrim & Controls
            androidx.compose.animation.AnimatedVisibility(
                visible = showOverlayControls && !isDraggingDismiss,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "戻る",
                            tint = Color.White
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = artwork.displayTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (artwork.workKind == WorkKind.DERIVATIVE && artwork.sourceSeries.isNotEmpty()) {
                                "${artwork.displayArtist} ・ ${artwork.sourceSeries}"
                            } else {
                                artwork.displayArtist
                            },
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (artwork.pages.size > 1) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Text(
                                text = "${(currentPageIndex + 1).coerceIn(1, pageCount)} / ${artwork.pages.size}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            val targetPage = currentPageIndex
                            val nextMode = if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
                                ViewerLayoutMode.VERTICAL_SCROLL
                            } else {
                                ViewerLayoutMode.SINGLE_PAGE
                            }
                            viewModel.updateViewerLayoutMode(nextMode)
                            activeZoomScale = 1f
                            scope.launch {
                                if (nextMode == ViewerLayoutMode.SINGLE_PAGE) {
                                    pagerState.scrollToPage(targetPage.coerceIn(0, (artwork.pages.size - 1).coerceAtLeast(0)))
                                } else {
                                    scrollListState.scrollToItem(targetPage.coerceIn(0, (artwork.pages.size - 1).coerceAtLeast(0)))
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
                                Icons.Outlined.ViewDay
                            } else {
                                Icons.Outlined.ViewCarousel
                            },
                            contentDescription = if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) "縦スクロール表示に切替" else "横スワイプ表示に切替",
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = {
                            if (isExpandedWidth) {
                                showTwoPaneInspector = !showTwoPaneInspector
                            } else {
                                showInspectorSheet = true
                            }
                        }
                    ) {
                        Icon(
                            Icons.Outlined.Info,
                            contentDescription = "作品情報",
                            tint = Color.White
                        )
                    }
                }
            }

            // X-style Bottom Overlay Scrim, Page Dots & Quick Actions
            androidx.compose.animation.AnimatedVisibility(
                visible = showOverlayControls && !isDraggingDismiss,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (activeZoomScale > 1.05f) {
                        Surface(
                            onClick = {
                                zoomResetTrigger++
                                activeZoomScale = 1f
                            },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "${(activeZoomScale * 100).toInt()}% (タップでリセット)",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (artwork.pages.size in 2..12 && layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(artwork.pages.size) { idx ->
                                val isActive = idx == pagerState.currentPage
                                Box(
                                    modifier = Modifier
                                        .size(if (isActive) 8.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isActive) Color.White else Color.White.copy(alpha = 0.4f)
                                        )
                                        .clickable {
                                            scope.launch { pagerState.animateScrollToPage(idx) }
                                        }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { viewModel.toggleFavorite(artwork.id) }) {
                            Icon(
                                imageVector = if (artwork.isFavorite) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                contentDescription = "お気に入り",
                                tint = if (artwork.isFavorite) Color(0xFFFFD13B) else Color.White
                            )
                        }
                        IconButton(onClick = { viewModel.findSimilarArtworks(artwork.id) }) {
                            Icon(
                                imageVector = Icons.Outlined.GridView,
                                contentDescription = "似たイラスト",
                                tint = Color.White
                            )
                        }
                        IconButton(
                            onClick = {
                                appendPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddPhotoAlternate,
                                contentDescription = "ページ追加",
                                tint = Color.White
                            )
                        }
                        IconButton(
                            onClick = {
                                if (isExpandedWidth) {
                                    showTwoPaneInspector = !showTwoPaneInspector
                                } else {
                                    showInspectorSheet = true
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = "情報・タグ編集",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Tablet / Foldable 2-pane inspector
        if (isExpandedWidth && showTwoPaneInspector) {
            VerticalDivider()
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .width(340.dp)
                    .fillMaxHeight()
            ) {
                ArtworkInspectorContent(
                    viewModel = viewModel,
                    artwork = artwork,
                    currentPageIndex = currentPageIndex,
                    onJumpToPage = { idx ->
                        val clamped = idx.coerceIn(0, (artwork.pages.size - 1).coerceAtLeast(0))
                        currentPageIndex = clamped
                        scope.launch {
                            if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
                                pagerState.animateScrollToPage(clamped)
                            } else {
                                scrollListState.animateScrollToItem(clamped)
                            }
                        }
                    },
                    onRequestDelete = { showDeleteDialog = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                )
            }
        }
    }

    // Mobile modal inspector sheet
    if (!isExpandedWidth && showInspectorSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showInspectorSheet = false },
            sheetState = sheetState
        ) {
            ArtworkInspectorContent(
                viewModel = viewModel,
                artwork = artwork,
                currentPageIndex = currentPageIndex,
                onJumpToPage = { idx ->
                    val clamped = idx.coerceIn(0, (artwork.pages.size - 1).coerceAtLeast(0))
                    currentPageIndex = clamped
                    showInspectorSheet = false
                    scope.launch {
                        if (layoutMode == ViewerLayoutMode.SINGLE_PAGE) {
                            pagerState.animateScrollToPage(clamped)
                        } else {
                            scrollListState.animateScrollToItem(clamped)
                        }
                    }
                },
                onRequestDelete = {
                    showInspectorSheet = false
                    showDeleteDialog = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            )
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("「${artwork.displayTitle}」を削除しますか？") },
            text = { Text("端末内のコピー画像とメタデータが削除されます。") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.deleteArtwork(artwork.id)
                }) {
                    Text("削除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("キャンセル")
                }
            }
        )
    }
}

@Composable
private fun ZoomablePhotoBox(
    pageKey: String,
    model: Any,
    intrinsicHint: Size,
    horizontalPagerMode: Boolean,
    onScaleChanged: (Float) -> Unit,
    onSingleTap: () -> Unit,
    onTurnPage: (Int) -> Unit = {},
    onVerticalDismissDrag: (Float) -> Unit,
    onVerticalDismissEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(pageKey) { mutableStateOf(intrinsicHint) }
    var scale by remember(pageKey) { mutableFloatStateOf(1f) }
    var offset by remember(pageKey) { mutableStateOf(Offset.Zero) }
    var animJob by remember(pageKey) { mutableStateOf<Job?>(null) }

    val fittedSize = remember(containerSize, imageSize) {
        ViewerZoomMath.fittedContentSize(containerSize, imageSize)
    }

    fun updateZoom(nextScale: Float, nextOffset: Offset) {
        scale = nextScale
        offset = ViewerZoomMath.clampOffset(nextOffset, containerSize, fittedSize, nextScale)
        onScaleChanged(nextScale)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .pointerInput(pageKey, horizontalPagerMode) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { tapPos ->
                        animJob?.cancel()
                        val startScale = scale
                        val startOffset = offset
                        val targetScale: Float
                        val targetOffset: Offset
                        if (startScale > 1.15f) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        } else {
                            targetScale = 2.5f
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val tapFromCenter = tapPos - center
                            targetOffset = ViewerZoomMath.clampOffset(
                                tapFromCenter * (1f - targetScale),
                                containerSize,
                                fittedSize,
                                targetScale
                            )
                        }
                        animJob = scope.launch {
                            AnimationState(0f).animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            ) {
                                val t = value
                                updateZoom(
                                    startScale + (targetScale - startScale) * t,
                                    Offset(
                                        startOffset.x + (targetOffset.x - startOffset.x) * t,
                                        startOffset.y + (targetOffset.y - startOffset.y) * t
                                    )
                                )
                            }
                        }
                    }
                )
            }
            .pointerInput(pageKey, horizontalPagerMode) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    animJob?.cancel()

                    val touchSlop = viewConfiguration.touchSlop
                    val overswipeThreshold = 48.dp.toPx()
                    var pastSlop = false
                    var accumulatedPan = Offset.Zero
                    var draggingDismiss = false
                    var edgeOverswipeX = 0f
                    var turnedPageThisGesture = false

                    do {
                        val event = awaitPointerEvent()
                        val pressedChanges = event.changes.filter { it.pressed }
                        if (pressedChanges.isEmpty()) break

                        if (pressedChanges.size >= 2) {
                            if (draggingDismiss) {
                                draggingDismiss = false
                                onVerticalDismissEnd()
                            }
                            edgeOverswipeX = 0f
                            // Always allow pinch-to-zoom from 1f smoothly without stealing single-finger pager swipes
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)

                            val oldScale = scale
                            val newScale = (oldScale * zoom).coerceIn(1f, 5f)
                            val zoomFactor = if (oldScale > 0f) newScale / oldScale else 1f
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val centroidFromCenter = if (centroid == Offset.Unspecified) Offset.Zero else centroid - center
                            val rawOffset = offset * zoomFactor + pan + centroidFromCenter * (1f - zoomFactor)

                            updateZoom(newScale, rawOffset)
                            pastSlop = true
                            pressedChanges.forEach { it.consume() }
                        } else {
                            val pan = event.calculatePan()
                            accumulatedPan += pan
                            if (!pastSlop && accumulatedPan.getDistance() > touchSlop) {
                                pastSlop = true
                            }

                            if (pastSlop) {
                                if (draggingDismiss) {
                                    onVerticalDismissDrag(pan.y)
                                    pressedChanges.forEach { it.consume() }
                                } else if (scale > 1.02f) {
                                    val maxOff = ViewerZoomMath.maxPanOffset(containerSize, fittedSize, scale)
                                    val horizontalDominant = abs(pan.x) > abs(pan.y)
                                    val atLeftEdgeAndSwipingRight = pan.x > 0f && offset.x >= maxOff.x - 1.5f
                                    val atRightEdgeAndSwipingLeft = pan.x < 0f && offset.x <= -maxOff.x + 1.5f

                                    if (horizontalPagerMode && horizontalDominant && (atLeftEdgeAndSwipingRight || atRightEdgeAndSwipingLeft)) {
                                        if (!turnedPageThisGesture) {
                                            edgeOverswipeX += pan.x
                                            if (abs(edgeOverswipeX) >= overswipeThreshold) {
                                                turnedPageThisGesture = true
                                                onTurnPage(if (edgeOverswipeX < 0f) 1 else -1)
                                            }
                                        }
                                        pressedChanges.forEach { it.consume() }
                                    } else {
                                        edgeOverswipeX = 0f
                                        updateZoom(scale, offset + pan)
                                        pressedChanges.forEach { it.consume() }
                                    }
                                } else if (horizontalPagerMode && abs(accumulatedPan.y) > abs(accumulatedPan.x) * 1.35f) {
                                    // Vertical swipe down/up at 1f -> swipe to dismiss back to library
                                    draggingDismiss = true
                                    onVerticalDismissDrag(accumulatedPan.y)
                                    pressedChanges.forEach { it.consume() }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (draggingDismiss) {
                        onVerticalDismissEnd()
                    }
                }
            }
    ) {
        AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onSuccess = { state ->
                val intrinsic = state.painter.intrinsicSize
                if (intrinsic.width > 0f && intrinsic.height > 0f) {
                    imageSize = intrinsic
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtworkInspectorContent(
    viewModel: FolioViewModel,
    artwork: Artwork,
    currentPageIndex: Int,
    onJumpToPage: (Int) -> Unit,
    onRequestDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var title by remember(artwork.id, artwork.title) { mutableStateOf(artwork.title) }
    var artist by remember(artwork.id, artwork.artist) { mutableStateOf(artwork.artist) }
    var isArtistQueryActive by remember(artwork.id) { mutableStateOf(false) }
    var sourceSeries by remember(artwork.id, artwork.sourceSeries) { mutableStateOf(artwork.sourceSeries) }
    var isSeriesQueryActive by remember(artwork.id) { mutableStateOf(false) }
    var note by remember(artwork.id, artwork.note) { mutableStateOf(artwork.note) }
    var newLinkUrl by remember { mutableStateOf("") }
    var newLinkLabel by remember { mutableStateOf("") }

    val appendPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.appendPagesFromUris(artwork.id, uris)
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Summary Pill Bar (matches macOS ArtworkDetailView)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (artwork.mediaKind == ArtworkMediaKind.MANGA) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                Text(
                    text = artwork.mediaKind.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (artwork.mediaKind == ArtworkMediaKind.MANGA) {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Surface(
                shape = CircleShape,
                color = if (artwork.workKind == WorkKind.DERIVATIVE) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                Text(
                    text = artwork.workKind.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (artwork.workKind == WorkKind.DERIVATIVE) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            if (artwork.workKind == WorkKind.DERIVATIVE && artwork.sourceSeries.isNotBlank()) {
                Surface(
                    onClick = { viewModel.navigateToFilter(SidebarFilter.Series(artwork.sourceSeries)) },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Collections,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = artwork.sourceSeries,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Quick actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { viewModel.findSimilarArtworks(artwork.id) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("似たイラスト")
            }
            OutlinedButton(
                onClick = {
                    appendPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("ページ追加")
            }
        }

        // Pages strip & reorder
        if (artwork.pages.isNotEmpty()) {
            Text("ページ (${artwork.pages.size})", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(artwork.pages, key = { _, p -> p.id }) { idx, page ->
                    val isSelected = idx == currentPageIndex
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box {
                            AsyncImage(
                                model = viewModel.storage.fileFor(page),
                                contentDescription = "ページ ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 64.dp, height = 80.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isSelected) 2.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onJumpToPage(idx) }
                            )
                            if (idx == 0) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(4.dp)
                                ) {
                                    Text(
                                        text = "表紙",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        if (page.pixelWidth > 0 && page.pixelHeight > 0) {
                            Text(
                                text = "${page.pixelWidth}×${page.pixelHeight}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.movePage(artwork.id, idx, idx - 1) },
                                enabled = idx > 0,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "前へ", modifier = Modifier.size(16.dp))
                            }
                            Text("${idx + 1}", style = MaterialTheme.typography.labelSmall)
                            IconButton(
                                onClick = { viewModel.movePage(artwork.id, idx, idx + 1) },
                                enabled = idx < artwork.pages.lastIndex,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "次へ", modifier = Modifier.size(16.dp))
                            }
                        }
                        if (artwork.pages.size > 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (idx != 0) {
                                    TextButton(
                                        onClick = { viewModel.setCoverPage(artwork.id, page.id) },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                    ) {
                                        Text("表紙に設定", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                TextButton(
                                    onClick = { viewModel.removePage(artwork.id, page.id) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text("削除", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                viewModel.updateArtwork(artwork.copy(title = it))
            },
            label = { Text("タイトル") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (artwork.artist.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { viewModel.navigateToFilter(SidebarFilter.Artist(artwork.artist)) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("この作者で絞り込む", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            OutlinedTextField(
                value = artist,
                onValueChange = {
                    artist = it
                    isArtistQueryActive = true
                    viewModel.updateArtwork(artwork.copy(artist = it))
                },
                label = { Text("作者") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            SingleValueSuggestionsRow(
                allNames = viewModel.allArtists.map { it.first },
                query = if (isArtistQueryActive) artist else "",
                currentValue = artist,
                onSelect = { selected ->
                    artist = selected
                    isArtistQueryActive = false
                    viewModel.updateArtwork(artwork.copy(artist = selected))
                }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("種別", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ArtworkMediaKind.entries.forEachIndexed { index, kind ->
                    SegmentedButton(
                        selected = artwork.mediaKind == kind,
                        onClick = { viewModel.setMediaKind(artwork.id, kind) },
                        shape = SegmentedButtonDefaults.itemShape(index, ArtworkMediaKind.entries.size)
                    ) {
                        Text(kind.displayName)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("作品区分", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                WorkKind.entries.forEachIndexed { index, kind ->
                    SegmentedButton(
                        selected = artwork.workKind == kind,
                        onClick = { viewModel.updateArtwork(artwork.copy(workKind = kind)) },
                        shape = SegmentedButtonDefaults.itemShape(index, WorkKind.entries.size)
                    ) {
                        Text(kind.displayName)
                    }
                }
            }
        }

        if (artwork.workKind == WorkKind.DERIVATIVE) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (artwork.sourceSeries.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { viewModel.navigateToFilter(SidebarFilter.Series(artwork.sourceSeries)) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("この元作品で絞り込む", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                OutlinedTextField(
                    value = sourceSeries,
                    onValueChange = {
                        sourceSeries = it
                        isSeriesQueryActive = true
                        viewModel.updateArtwork(artwork.copy(sourceSeries = it))
                    },
                    label = { Text("元作品") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SingleValueSuggestionsRow(
                    allNames = viewModel.allSeries.map { it.first },
                    query = if (isSeriesQueryActive) sourceSeries else "",
                    currentValue = sourceSeries,
                    onSelect = { selected ->
                        sourceSeries = selected
                        isSeriesQueryActive = false
                        viewModel.updateArtwork(artwork.copy(sourceSeries = selected))
                    }
                )
            }
        }

        ChipInputSection(
            title = "キャラクター（タップで絞り込み）",
            items = artwork.characters,
            suggestions = viewModel.allCharacters.map { it.first },
            onAdd = { viewModel.addCharacter(artwork.id, it) },
            onRemove = { viewModel.removeCharacter(artwork.id, it) },
            onSelect = { character -> viewModel.navigateToFilter(SidebarFilter.Character(character)) }
        )

        ChipInputSection(
            title = "タグ（タップで絞り込み）",
            items = artwork.userVisibleTags,
            suggestions = viewModel.allTags.map { it.first },
            onAdd = { viewModel.addTag(artwork.id, it) },
            onRemove = { viewModel.removeTag(artwork.id, it) },
            onSelect = { tag -> viewModel.navigateToFilter(SidebarFilter.Tag(tag)) }
        )

        // Source links
        Text("元リンク（pixiv / X など）", style = MaterialTheme.typography.labelLarge)
        artwork.sourceLinks.forEach { link ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AssistChip(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.normalizedUrlString)))
                    },
                    label = {
                        Text(
                            "${link.platformName}: ${link.urlString}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(link.urlString)) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "URLをコピー", modifier = Modifier.size(16.dp))
                }
                IconButton(
                    onClick = { viewModel.removeSourceLink(artwork.id, link.id) },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "リンクを削除", modifier = Modifier.size(18.dp))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = newLinkUrl,
                onValueChange = { newLinkUrl = it },
                placeholder = { Text("URLを追加") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    viewModel.addSourceLink(artwork.id, newLinkUrl, newLinkLabel)
                    newLinkUrl = ""
                    newLinkLabel = ""
                },
                enabled = newLinkUrl.isNotBlank()
            ) {
                Text("追加")
            }
        }

        // AI Visual Analysis section (matches macOS aiAnalysisSection)
        val analysis = viewModel.analysisCache[artwork.id.uppercase()] ?: viewModel.analysisCache[artwork.id]
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("AI画像解析・色調", style = MaterialTheme.typography.labelLarge)
            if (analysis != null) {
                if (analysis.colorTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        analysis.colorTags.forEach { colorTag ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = colorTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                if (analysis.labels.isNotEmpty()) {
                    Text(
                        text = "検出キーワード: ${analysis.labels.take(6).joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "解析インデックスを作成中です...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = {
                note = it
                viewModel.updateArtwork(artwork.copy(note = it))
            },
            label = { Text("メモ") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider()

        TextButton(
            onClick = onRequestDelete,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(6.dp))
            Text("この作品を削除", color = MaterialTheme.colorScheme.error)
        }
    }
}
