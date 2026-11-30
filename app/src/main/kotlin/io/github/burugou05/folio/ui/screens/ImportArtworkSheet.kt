package io.github.burugou05.folio.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.burugou05.folio.model.ArtworkMediaKind
import io.github.burugou05.folio.model.WorkKind
import io.github.burugou05.folio.ui.FolioViewModel
import io.github.burugou05.folio.ui.PendingImportPayload
import io.github.burugou05.folio.ui.SuggestionUtils
import java.io.File

private sealed interface ImportMediaItem {
    val model: Any
    data class UriItem(val uri: Uri) : ImportMediaItem { override val model: Any get() = uri }
    data class FileItem(val file: File) : ImportMediaItem { override val model: Any get() = file }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ImportArtworkSheet(
    viewModel: FolioViewModel,
    payload: PendingImportPayload,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var items by remember(payload) {
        mutableStateOf(
            payload.uris.map { ImportMediaItem.UriItem(it) } +
                payload.files.map { ImportMediaItem.FileItem(it) }
        )
    }
    var importAsSingle by remember(payload) { mutableStateOf(true) }
    var title by remember(payload) { mutableStateOf(payload.suggestedTitle) }
    var artist by remember(payload) { mutableStateOf(payload.suggestedArtist) }
    var isArtistQueryActive by remember(payload) { mutableStateOf(false) }
    var userEditedMediaKind by remember(payload) { mutableStateOf(false) }
    var mediaKind by remember(payload) {
        mutableStateOf(
            payload.suggestedMediaKind
                ?: if (payload.totalCount > 1) ArtworkMediaKind.MANGA else ArtworkMediaKind.ILLUSTRATION
        )
    }
    var workKind by remember(payload) { mutableStateOf(payload.suggestedWorkKind ?: WorkKind.ORIGINAL) }
    var sourceSeries by remember(payload) { mutableStateOf("") }
    var isSeriesQueryActive by remember(payload) { mutableStateOf(false) }
    var characters by remember(payload) { mutableStateOf(emptyList<String>()) }
    var tags by remember(payload) {
        mutableStateOf(payload.suggestedTags.filterNot { it in ArtworkMediaKind.reservedTagNames })
    }
    var sourceUrl by remember(payload) { mutableStateOf(payload.suggestedSourceUrl) }
    var sourceLabel by remember(payload) { mutableStateOf(payload.suggestedSourceLabel) }
    var note by remember(payload) { mutableStateOf(payload.suggestedNote) }

    fun moveItem(index: Int, delta: Int) {
        val target = index + delta
        if (index !in items.indices || target !in items.indices) return
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(index)
        mutable.add(target, moved)
        items = mutable
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "作品を追加 (${items.size}枚)",
                    style = MaterialTheme.typography.titleLarge
                )
                TextButton(onClick = onDismiss) {
                    Text("キャンセル")
                }
            }

            // Reorderable / removable image preview strip (parity with macOS ImportArtworkSheet)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items.forEachIndexed { index, item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 76.dp, height = 94.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            AsyncImage(
                                model = item.model,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(4.dp)
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = { moveItem(index, -1) },
                                enabled = index > 0,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                    contentDescription = "前へ",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (items.size > 1) {
                                        items = items.filterIndexed { i, _ -> i != index }
                                    }
                                },
                                enabled = items.size > 1,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = "除外",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            IconButton(
                                onClick = { moveItem(index, 1) },
                                enabled = index < items.lastIndex,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = "次へ",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (items.size > 1) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                importAsSingle = true
                                if (!userEditedMediaKind) {
                                    mediaKind = payload.suggestedMediaKind ?: ArtworkMediaKind.MANGA
                                }
                            }
                    ) {
                        RadioButton(
                            selected = importAsSingle,
                            onClick = {
                                importAsSingle = true
                                if (!userEditedMediaKind) {
                                    mediaKind = payload.suggestedMediaKind ?: ArtworkMediaKind.MANGA
                                }
                            }
                        )
                        Text("1つの作品としてまとめる（複数枚）", style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                importAsSingle = false
                                if (!userEditedMediaKind) {
                                    mediaKind = payload.suggestedMediaKind ?: ArtworkMediaKind.ILLUSTRATION
                                }
                            }
                    ) {
                        RadioButton(
                            selected = !importAsSingle,
                            onClick = {
                                importAsSingle = false
                                if (!userEditedMediaKind) {
                                    mediaKind = payload.suggestedMediaKind ?: ArtworkMediaKind.ILLUSTRATION
                                }
                            }
                        )
                        Text("1枚ずつ別の作品として登録", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            HorizontalDivider()

            if (importAsSingle || items.size <= 1) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("タイトル（空欄時はファイル名）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = artist,
                onValueChange = {
                    artist = it
                    isArtistQueryActive = true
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
                }
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("種別", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ArtworkMediaKind.entries.forEachIndexed { index, kind ->
                        SegmentedButton(
                            selected = mediaKind == kind,
                            onClick = {
                                mediaKind = kind
                                userEditedMediaKind = true
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, ArtworkMediaKind.entries.size)
                        ) {
                            Text(kind.displayName)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("区分", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    WorkKind.entries.forEachIndexed { index, kind ->
                        SegmentedButton(
                            selected = workKind == kind,
                            onClick = { workKind = kind },
                            shape = SegmentedButtonDefaults.itemShape(index, WorkKind.entries.size)
                        ) {
                            Text(kind.displayName)
                        }
                    }
                }
            }

            if (workKind == WorkKind.DERIVATIVE) {
                OutlinedTextField(
                    value = sourceSeries,
                    onValueChange = {
                        sourceSeries = it
                        isSeriesQueryActive = true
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
                    }
                )
            }

            ChipInputSection(
                title = "キャラクター",
                items = characters,
                suggestions = viewModel.allCharacters.map { it.first },
                onAdd = { item -> if (item !in characters) characters = characters + item },
                onRemove = { item -> characters = characters - item }
            )

            ChipInputSection(
                title = "タグ",
                items = tags,
                suggestions = viewModel.allTags.map { it.first },
                onAdd = { item ->
                    when (item) {
                        ArtworkMediaKind.MANGA.tagName -> {
                            mediaKind = ArtworkMediaKind.MANGA
                            userEditedMediaKind = true
                        }
                        ArtworkMediaKind.ILLUSTRATION.tagName -> {
                            mediaKind = ArtworkMediaKind.ILLUSTRATION
                            userEditedMediaKind = true
                        }
                        else -> if (item !in tags) tags = tags + item
                    }
                },
                onRemove = { item -> tags = tags - item }
            )

            OutlinedTextField(
                value = sourceUrl,
                onValueChange = { sourceUrl = it },
                label = { Text("元リンク（pixiv / X など）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = sourceLabel,
                onValueChange = { sourceLabel = it },
                label = { Text("リンク表示名（任意）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (importAsSingle || items.size <= 1) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("メモ") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    val finalPayload = payload.copy(
                        uris = items.filterIsInstance<ImportMediaItem.UriItem>().map { it.uri },
                        files = items.filterIsInstance<ImportMediaItem.FileItem>().map { it.file }
                    )
                    viewModel.createArtwork(
                        payload = finalPayload,
                        title = title,
                        artist = artist,
                        workKind = workKind,
                        mediaKind = mediaKind,
                        sourceSeries = sourceSeries,
                        characters = characters,
                        tags = tags,
                        sourceUrl = sourceUrl,
                        sourceLabel = sourceLabel,
                        note = note,
                        importAsSingle = importAsSingle
                    )
                },
                enabled = items.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (importAsSingle || items.size <= 1) "ライブラリに追加" else "${items.size} 件を追加")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SingleValueSuggestionsRow(
    allNames: List<String>,
    query: String,
    currentValue: String,
    onSelect: (String) -> Unit
) {
    val trimmedCurrent = currentValue.trim()
    val exclude = if (trimmedCurrent.isEmpty()) emptySet() else setOf(trimmedCurrent)
    val matches = SuggestionUtils.filterSuggestions(
        candidates = allNames,
        query = query,
        exclude = exclude,
        limit = 8
    )
    if (matches.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            matches.forEach { name ->
                AssistChip(onClick = { onSelect(name) }, label = { Text(name) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipInputSection(
    title: String,
    items: List<String>,
    suggestions: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSelect: ((String) -> Unit)? = null
) {
    var draft by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("入力して追加（カンマ区切り可）") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    draft.split(',', '、').map { it.trim() }.filter { it.isNotEmpty() }.forEach(onAdd)
                    draft = ""
                },
                enabled = draft.isNotBlank()
            ) {
                Text("追加")
            }
        }

        if (items.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEach { item ->
                    InputChip(
                        selected = true,
                        onClick = {
                            if (onSelect != null) {
                                onSelect(item)
                            } else {
                                onRemove(item)
                            }
                        },
                        label = { Text(item) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "削除",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onRemove(item) }
                            )
                        }
                    )
                }
            }
        }

        val activeQuery = SuggestionUtils.extractActiveQuery(draft)
        val unusedSuggestions = SuggestionUtils.filterSuggestions(
            candidates = suggestions,
            query = activeQuery,
            exclude = items.toSet(),
            limit = 8
        )
        if (unusedSuggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                unusedSuggestions.forEach { suggestion ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            draft = SuggestionUtils.stripActiveQuery(draft)
                            onAdd(suggestion)
                        },
                        label = { Text("+ $suggestion") }
                    )
                }
            }
        }
    }
}
