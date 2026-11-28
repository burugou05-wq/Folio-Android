package io.github.burugou05.folio.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.burugou05.folio.BuildConfig
import io.github.burugou05.folio.ui.FolioViewModel
import io.github.burugou05.folio.ui.UpdateDialogState

@Composable
fun UpdateDialog(
    viewModel: FolioViewModel,
    state: UpdateDialogState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    when (state) {
        UpdateDialogState.Checking -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("アップデートの確認") },
                text = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text("GitHub Releases で新しいバージョンを確認しています...")
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text("閉じる") }
                }
            )
        }

        is UpdateDialogState.UpToDate -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("最新バージョンです") },
                text = { Text("現在お使いの Folio (v${BuildConfig.VERSION_NAME}) は最新です。") },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text("OK") }
                }
            )
        }

        is UpdateDialogState.Available -> {
            val release = state.release
            AlertDialog(
                onDismissRequest = { if (!state.isDownloading) onDismiss() },
                title = { Text("新しいバージョン v${release.version} が利用可能です") },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "現在のバージョン: v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (release.releaseNotes.isNotBlank()) {
                            Text(
                                text = release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState())
                            )
                        }

                        if (state.isDownloading) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = state.statusMessage ?: "APK をダウンロードしています...",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                if (state.progress > 0f) {
                                    LinearProgressIndicator(
                                        progress = { state.progress },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        } else if (!state.statusMessage.isNullOrBlank()) {
                            Text(
                                text = state.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    when {
                        state.downloadedApk != null -> {
                            TextButton(
                                onClick = { viewModel.installDownloadedApk(context, state.downloadedApk, release) }
                            ) {
                                Text("インストール")
                            }
                        }
                        release.apkDownloadUrl != null -> {
                            TextButton(
                                enabled = !state.isDownloading,
                                onClick = { viewModel.downloadAndInstallUpdate(context, release) }
                            ) {
                                Text("ダウンロードして更新")
                            }
                        }
                        else -> {
                            TextButton(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.releaseUrl)))
                                    onDismiss()
                                }
                            ) {
                                Text("リリースページを開く")
                            }
                        }
                    }
                },
                dismissButton = {
                    Row {
                        if (release.apkDownloadUrl != null && !state.isDownloading) {
                            TextButton(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.releaseUrl)))
                                }
                            ) {
                                Text("ブラウザで開く")
                            }
                        }
                        TextButton(
                            enabled = !state.isDownloading,
                            onClick = onDismiss
                        ) {
                            Text("あとで")
                        }
                    }
                }
            )
        }

        is UpdateDialogState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("アップデート確認に失敗しました") },
                text = { Text(state.message) },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text("OK") }
                }
            )
        }
    }
}
