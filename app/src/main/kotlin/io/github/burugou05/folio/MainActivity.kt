package io.github.burugou05.folio

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import io.github.burugou05.folio.ui.FolioViewModel
import io.github.burugou05.folio.ui.screens.ArtworkViewerScreen
import io.github.burugou05.folio.ui.screens.GoogleSyncSheet
import io.github.burugou05.folio.ui.screens.HelpSheet
import io.github.burugou05.folio.ui.screens.ImportArtworkSheet
import io.github.burugou05.folio.ui.screens.LibraryScreen
import io.github.burugou05.folio.ui.screens.UpdateDialog
import io.github.burugou05.folio.ui.screens.XLinkImportSheet
import io.github.burugou05.folio.ui.theme.FolioTheme

class MainActivity : ComponentActivity() {

    private val viewModel: FolioViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.handleIncomingIntent(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val isExpandedWidth = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded

            FolioTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val libraryGridState = rememberLazyGridState()
                    var previousListContext by remember {
                        mutableStateOf(
                            listOf(
                                viewModel.selectedFilter,
                                viewModel.selectedMediaKindFilter,
                                viewModel.searchText,
                                viewModel.searchMode,
                                viewModel.sortOrder,
                                viewModel.similarityAnchorId
                            )
                        )
                    }

                    LaunchedEffect(libraryGridState) {
                        snapshotFlow {
                            libraryGridState.firstVisibleItemIndex to libraryGridState.firstVisibleItemScrollOffset
                        }.collect { (index, offset) ->
                            if (viewModel.selectedArtworkId == null) {
                                viewModel.updateCurrentScrollPosition(index, offset)
                            }
                        }
                    }

                    LaunchedEffect(
                        viewModel.selectedFilter,
                        viewModel.selectedMediaKindFilter,
                        viewModel.searchText,
                        viewModel.searchMode,
                        viewModel.sortOrder,
                        viewModel.similarityAnchorId
                    ) {
                        val currentKey = listOf(
                            viewModel.selectedFilter,
                            viewModel.selectedMediaKindFilter,
                            viewModel.searchText,
                            viewModel.searchMode,
                            viewModel.sortOrder,
                            viewModel.similarityAnchorId
                        )
                        if (currentKey != previousListContext) {
                            previousListContext = currentKey
                            if (viewModel.pendingScrollRestore == null && viewModel.selectedArtworkId == null) {
                                libraryGridState.scrollToItem(0, 0)
                            }
                        }
                    }

                    LaunchedEffect(viewModel.pendingScrollRestore, viewModel.selectedArtworkId) {
                        if (viewModel.selectedArtworkId == null) {
                            viewModel.pendingScrollRestore?.let { (index, offset) ->
                                libraryGridState.scrollToItem(index, offset)
                                viewModel.consumePendingScrollRestore()
                            }
                        }
                    }

                    BackHandler(enabled = viewModel.selectedArtworkId != null || viewModel.canGoBack) {
                        viewModel.goBack()
                    }

                    val selected = viewModel.selectedArtwork
                    if (selected != null) {
                        ArtworkViewerScreen(
                            viewModel = viewModel,
                            artwork = selected,
                            isExpandedWidth = isExpandedWidth,
                            onBack = { viewModel.closeArtwork() }
                        )
                    } else {
                        LibraryScreen(
                            viewModel = viewModel,
                            isExpandedWidth = isExpandedWidth,
                            gridState = libraryGridState
                        )
                    }

                    viewModel.pendingImport?.let { payload ->
                        ImportArtworkSheet(
                            viewModel = viewModel,
                            payload = payload,
                            onDismiss = { viewModel.clearPendingImport() }
                        )
                    }

                    if (viewModel.isXLinkSheetVisible) {
                        XLinkImportSheet(
                            viewModel = viewModel,
                            onDismiss = {
                                viewModel.isXLinkSheetVisible = false
                                viewModel.prefilledXInput = ""
                            }
                        )
                    }

                    if (viewModel.isSyncSheetVisible) {
                        GoogleSyncSheet(
                            viewModel = viewModel,
                            onDismiss = { viewModel.isSyncSheetVisible = false }
                        )
                    }

                    if (viewModel.isHelpSheetVisible) {
                        HelpSheet(
                            viewModel = viewModel,
                            onDismiss = { viewModel.isHelpSheetVisible = false }
                        )
                    }

                    viewModel.updateDialogState?.let { state ->
                        UpdateDialog(
                            viewModel = viewModel,
                            state = state,
                            onDismiss = { viewModel.dismissUpdateDialog() }
                        )
                    }

                    viewModel.errorMessage?.let { msg ->
                        AlertDialog(
                            onDismissRequest = { viewModel.errorMessage = null },
                            title = { Text("エラー") },
                            text = { Text(msg) },
                            confirmButton = {
                                TextButton(onClick = { viewModel.errorMessage = null }) {
                                    Text("OK")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent)
    }
}
