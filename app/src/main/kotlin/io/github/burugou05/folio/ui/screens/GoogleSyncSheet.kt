package io.github.burugou05.folio.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.burugou05.folio.model.FolioDateUtils
import io.github.burugou05.folio.model.SyncStatus
import io.github.burugou05.folio.ui.FolioViewModel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleSyncSheet(
    viewModel: FolioViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val defaults = remember { viewModel.storage.bundledDefaultSyncConfig() }
    val isUsingBundledDefaults = defaults.isConfigured &&
        viewModel.syncConfig.clientId == defaults.clientId &&
        viewModel.syncConfig.clientSecret == defaults.clientSecret

    var clientIdInput by remember(viewModel.syncConfig) {
        mutableStateOf(if (isUsingBundledDefaults) "" else viewModel.syncConfig.clientId)
    }
    var clientSecretInput by remember(viewModel.syncConfig) {
        mutableStateOf(if (isUsingBundledDefaults) "" else viewModel.syncConfig.clientSecret)
    }
    var isOAuthExpanded by remember { mutableStateOf(!viewModel.syncConfig.isConfigured) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Google Drive 同期", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (viewModel.isSignedIn) "連携中" else "未連携",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (viewModel.isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Account section
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (viewModel.isSignedIn) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(34.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                viewModel.signedInName ?: "Google アカウント",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                viewModel.signedInEmail ?: "サインイン済み",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { viewModel.signOutFromGoogleDrive() },
                            enabled = !viewModel.isSyncing
                        ) {
                            Text("サインアウト")
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "マイドライブの「Folio」フォルダを使い、Mac・Android・Windows 間で作品データを双方向同期します。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                if (clientIdInput.isNotBlank()) {
                                    viewModel.updateSyncConfig(
                                        viewModel.syncConfig.copy(
                                            clientId = clientIdInput,
                                            clientSecret = clientSecretInput
                                        )
                                    )
                                }
                                viewModel.signInToGoogleDrive(context)
                            },
                            enabled = !viewModel.isSyncing && (viewModel.syncConfig.isConfigured || clientIdInput.isNotBlank())
                        ) {
                            Text("Google でサインイン")
                        }
                    }
                }
            }

            // Sync status section
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when (val status = viewModel.syncStatus) {
                        SyncStatus.Idle -> {
                            Text(
                                if (viewModel.isSignedIn) "「今すぐ同期」または一覧画面の同期アイコンから最新化できます。" else "サインイン後に同期を開始できます。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SyncStatus.Authenticating -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("ブラウザで Google 認証を完了してください...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is SyncStatus.Syncing -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(status.message, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is SyncStatus.Succeeded -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(status.summary.summaryText, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is SyncStatus.Error -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    status.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    viewModel.syncState.lastSyncedAt?.let { iso ->
                        val ms = FolioDateUtils.parseEpochMillis(iso)
                        if (ms > 0L) {
                            val formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(ms))
                            Text(
                                "最終同期: $formatted（同期済み ${viewModel.syncState.syncedArtworks.size}件）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Auto-sync toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "起動時や変更後に自動同期する",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = viewModel.syncConfig.autoSyncEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSyncConfig(viewModel.syncConfig.copy(autoSyncEnabled = enabled))
                    }
                )
            }

            // OAuth Client ID setup (collapsible, hidden by default when bundled)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { isOAuthExpanded = !isOAuthExpanded },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("高度な設定（OAuth Client ID を変更する場合）", modifier = Modifier.weight(1f))
                    Icon(
                        if (isOAuthExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null
                    )
                }

                AnimatedVisibility(visible = isOAuthExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (isUsingBundledDefaults) {
                                "現在、組み込み済みの公式クライアント設定を使用中です（画面上には非表示）。独自の Google Cloud プロジェクトで上書きする場合のみ下に入力してください。"
                            } else {
                                "独自の Google Cloud プロジェクトを使用中です。元に戻す場合は下のボタンまたは空欄にして戻してください。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = clientIdInput,
                            onValueChange = {
                                clientIdInput = it
                                if (it.isBlank() && clientSecretInput.isBlank() && defaults.isConfigured) {
                                    viewModel.updateSyncConfig(
                                        viewModel.syncConfig.copy(
                                            clientId = defaults.clientId,
                                            clientSecret = defaults.clientSecret
                                        )
                                    )
                                } else if (it.isNotBlank()) {
                                    viewModel.updateSyncConfig(
                                        viewModel.syncConfig.copy(clientId = it, clientSecret = clientSecretInput)
                                    )
                                }
                            },
                            label = { Text("OAuth Client ID（上書き用）") },
                            placeholder = {
                                Text(if (defaults.isConfigured) "組み込み済み（変更時のみ入力）" else "xxxx.apps.googleusercontent.com")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = clientSecretInput,
                            onValueChange = {
                                clientSecretInput = it
                                if (clientIdInput.isBlank() && it.isBlank() && defaults.isConfigured) {
                                    viewModel.updateSyncConfig(
                                        viewModel.syncConfig.copy(
                                            clientId = defaults.clientId,
                                            clientSecret = defaults.clientSecret
                                        )
                                    )
                                } else if (clientIdInput.isNotBlank()) {
                                    viewModel.updateSyncConfig(
                                        viewModel.syncConfig.copy(clientId = clientIdInput, clientSecret = it)
                                    )
                                }
                            },
                            label = { Text("Client Secret（上書き用）") },
                            placeholder = {
                                Text(if (defaults.isConfigured) "組み込み済み（変更時のみ入力）" else "GOCSPX-...")
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (defaults.isConfigured && !isUsingBundledDefaults) {
                            OutlinedButton(
                                onClick = {
                                    clientIdInput = ""
                                    clientSecretInput = ""
                                    viewModel.updateSyncConfig(
                                        viewModel.syncConfig.copy(
                                            clientId = defaults.clientId,
                                            clientSecret = defaults.clientSecret
                                        )
                                    )
                                }
                            ) {
                                Text("初期設定（公式クライアント）に戻す")
                            }
                        }
                    }
                }
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                viewModel.driveRootFolderUrl?.let { folderUrl ->
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(folderUrl)))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" Drive を開く")
                    }
                }

                if (viewModel.isSignedIn) {
                    Button(
                        onClick = { viewModel.syncWithGoogleDrive(userInitiated = true) },
                        enabled = !viewModel.isSyncing,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(" 今すぐ同期")
                    }
                }
            }
        }
    }
}
