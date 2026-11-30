package io.github.burugou05.folio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import io.github.burugou05.folio.data.WebMediaDownloadException
import io.github.burugou05.folio.data.XMediaDownloader
import io.github.burugou05.folio.ui.FolioViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XLinkImportSheet(
    viewModel: FolioViewModel,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var inputText by remember(viewModel.prefilledXInput) {
        val initial = viewModel.prefilledXInput.ifBlank {
            val clip = clipboard.getText()?.text.orEmpty()
            if (XMediaDownloader.containsXUrl(clip)) clip else ""
        }
        mutableStateOf(initial)
    }
    var quickAdd by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showLoginHintButton by remember { mutableStateOf(false) }
    var isPixivLoginVisible by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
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
                    "X / pixiv のリンクから追加",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        val clip = clipboard.getText()?.text.orEmpty().trim()
                        if (clip.isNotEmpty()) {
                            inputText = clip
                            errorMsg = null
                        }
                    }
                ) {
                    Text("貼付")
                }
            }

            Text(
                "X（Twitter）の投稿・画像リンク、または pixiv の作品リンクを貼ると、オリジナル画質で取得して登録します。複数枚の画像・漫画は自動で1作品にまとまります。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                label = { Text("URL") },
                placeholder = {
                    Text("https://x.com/username/status/...\nhttps://www.pixiv.net/artworks/...")
                },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "編集画面を開かずそのまま追加",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = quickAdd, onCheckedChange = { quickAdd = it })
            }

            // Pixiv account status bar (matches macOS XLinkImportSheet)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (viewModel.isPixivSignedIn) {
                            Icons.Outlined.CheckCircle
                        } else {
                            Icons.Outlined.AccountCircle
                        },
                        contentDescription = null,
                        tint = if (viewModel.isPixivSignedIn) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (viewModel.isPixivSignedIn) {
                                "pixiv 連携中（${viewModel.pixivAccountLabel}）"
                            } else {
                                "pixiv 未ログイン"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = if (viewModel.isPixivSignedIn) {
                                "アカウント設定に応じた公開・R-18作品を取得できます"
                            } else {
                                "R-18・ログイン必須の pixiv 作品にはログインが必要です"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (viewModel.isPixivSignedIn) {
                        TextButton(
                            onClick = { viewModel.signOutFromPixiv() },
                            enabled = !isDownloading
                        ) {
                            Text("ログアウト")
                        }
                    } else {
                        OutlinedButton(
                            onClick = { isPixivLoginVisible = true },
                            enabled = !isDownloading
                        ) {
                            Text("ログイン")
                        }
                    }
                }
            }

            if (isDownloading) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("画像を取得しています...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            errorMsg?.let { msg ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    if (showLoginHintButton) {
                        OutlinedButton(onClick = { isPixivLoginVisible = true }) {
                            Text("pixiv にログインして再試行")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss, enabled = !isDownloading) {
                    Text("キャンセル")
                }
                Button(
                    onClick = {
                        isDownloading = true
                        errorMsg = null
                        showLoginHintButton = false
                        scope.launch {
                            val result = viewModel.downloadFromX(inputText)
                            isDownloading = false
                            result.onSuccess { downloaded ->
                                viewModel.prefilledXInput = ""
                                if (quickAdd) {
                                    viewModel.quickImportFromX(downloaded)
                                } else {
                                    viewModel.queueImportFromX(downloaded)
                                }
                                onDismiss()
                            }.onFailure { err ->
                                showLoginHintButton = (err as? WebMediaDownloadException)?.offersPixivLogin == true
                                errorMsg = err.localizedMessage ?: "取得に失敗しました"
                            }
                        }
                    },
                    enabled = !isDownloading && inputText.isNotBlank()
                ) {
                    Text(if (quickAdd) "取得してすぐ追加" else "取得して次へ")
                }
            }
        }
    }

    if (isPixivLoginVisible) {
        PixivLoginSheet(
            viewModel = viewModel,
            onSuccess = {
                errorMsg = null
                showLoginHintButton = false
            },
            onDismiss = { isPixivLoginVisible = false }
        )
    }
}
