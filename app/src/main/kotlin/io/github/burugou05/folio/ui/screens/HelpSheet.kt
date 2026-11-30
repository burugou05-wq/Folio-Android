package io.github.burugou05.folio.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.burugou05.folio.BuildConfig
import io.github.burugou05.folio.ui.FolioViewModel

private enum class HelpCategory(val title: String) {
    IMPORTING("取り込み・X / pixiv"),
    VIEWER("ビューア操作"),
    SEARCH("検索・AI検索"),
    SYNC("Google Drive 同期"),
    FAQ("Q&A・アプリ情報")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpSheet(
    viewModel: FolioViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by remember { mutableStateOf(HelpCategory.IMPORTING) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null)
                    Text("Folio ヘルプ・ガイド", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HelpCategory.entries.forEach { category ->
                    FilterChip(
                        selected = selectedCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category.title) }
                    )
                }
            }

            HorizontalDivider()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedCategory) {
                    HelpCategory.IMPORTING -> {
                        HelpCard(
                            icon = Icons.Outlined.PhotoLibrary,
                            title = "端末の画像・共有シートからの取り込み",
                            description = "右下の「+」ボタンから端末の画像を選択できます（複数選択で「1作品にまとめる」か「個別登録」か選択可能）。ギャラリーや他のアプリから共有シート（Share）で Folio に直接送ることもできます。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.Link,
                            title = "X（Twitter）・pixiv リンクからの画像取得",
                            description = "X の投稿 URL（x.com / twitter.com）、画像直リンク（pbs.twimg.com）、pixiv の作品 URL（pixiv.net/artworks/...）、i.pximg.net の URL を貼るだけでオリジナル画質を取得できます。複数枚・漫画も自動で1作品にまとまり、タイトル・作者・タグ・元リンクが補完されます。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.Shield,
                            title = "pixiv ログインと年齢制限（R-18）作品",
                            description = "「X / pixiv リンクから追加」画面の「pixiv にログイン」から自分のアカウントでサインインすると、アカウント設定で許可されている R-18・ログイン限定作品も取得できます。セッションは端末内にのみ保存され、Google Drive には同期されません。"
                        )
                    }

                    HelpCategory.VIEWER -> {
                        HelpCard(
                            icon = Icons.Outlined.Swipe,
                            title = "1ページ表示と連続縦スクロール表示",
                            description = "画面上部のレイアウト切替アイコンから「1ページ表示（X風横スワイプ）」と「連続縦スクロール表示」を切り替えられます。選択した表示形式は自動保存されます。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.TouchApp,
                            title = "ジェスチャー操作（ズーム・ページ送り・閉じる）",
                            description = "・画面タップ: 上下の操作バー表示/非表示\n・ダブルタップ（位置基準ズーム） / ピンチ操作: 拡大・縮小\n・拡大中に端までドラッグしてさらにスワイプ: 前後ページへ移動\n・等倍時に上下へ大きくスワイプ: 一覧へ戻る"
                        )
                        HelpCard(
                            icon = Icons.Outlined.Collections,
                            title = "詳細編集・ページ管理・タブレット2ペイン",
                            description = "右上の情報アイコンからタイトル・作者・種別（イラスト / 漫画）・区分・元作品・キャラ・タグ・元リンク・メモを編集できます。タブレット等の大画面では2ペイン表示になり、作者・元作品・キャラ・タグをタップして一覧を絞り込めます。"
                        )
                    }

                    HelpCategory.SEARCH -> {
                        HelpCard(
                            icon = Icons.Outlined.Search,
                            title = "統合検索（文字 + オンデバイス AI）",
                            description = "検索バーに入力するだけで、タイトル・作者・元作品・キャラ・タグ・メモの AND 一致と、端末内 AI 解析（色調・明るさ・ML Kit 画像ラベル・日英コンセプト辞書）を自動で組み合わせて検索します。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.AutoAwesome,
                            title = "オフライン AI 検索のヒント & 類似作品",
                            description = "・色や雰囲気の例: 「夜空」「青い」「パステル」「淡い」「透明感」「暗い」「モノクロ」「夕焼け」\n・被写体の例: 「猫」「花」「海」「森」「女の子」「ファンタジー」\nカードを長押し、または詳細画面の「似たイラスト」から視覚的に近い作品をランキング表示できます。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.Collections,
                            title = "イラスト / 漫画のフィルタ",
                            description = "検索バー下の「すべて / イラスト / 漫画」で表示対象を切り替えられます。複数枚の画像や pixiv 漫画を取り込むと自動で「漫画」に設定され、追加時や詳細編集からいつでも変更できます。"
                        )
                    }

                    HelpCategory.SYNC -> {
                        HelpCard(
                            icon = Icons.Outlined.Cloud,
                            title = "Mac・Android・Windows 間の双方向同期",
                            description = "マイドライブの「Folio」フォルダを使い、作品画像・メタデータ・削除履歴（Tombstone）を端末間で双方向同期します。「イラスト / 漫画」の種別も互換タグでそのまま同期されます。ローカルの AI キャッシュや pixiv ログイン情報は同期されません。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.Sync,
                            title = "サインアウトと通信リトライ",
                            description = "一時的な通信切断時は自動でリトライします。同期設定画面の「サインアウト」を実行するとトークンを失効（revoke）して同期状態をリセットし、別アカウントへ切り替えられます。"
                        )
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                viewModel.isSyncSheetVisible = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Google Drive 同期設定を開く...")
                        }
                    }

                    HelpCategory.FAQ -> {
                        HelpCard(
                            icon = Icons.Outlined.Shield,
                            title = "pixiv にログインしても R-18 作品が取得できない",
                            description = "pixiv アカウント側の年齢制限コンテンツ表示設定が OFF になっている可能性があります。pixiv Web サイトの「設定 ＞ 閲覧と表示」で R-18 / R-18G の表示を許可した上で再試行してください。"
                        )
                        HelpCard(
                            icon = Icons.Outlined.SystemUpdate,
                            title = "自動アップデートと SHA-256 検証",
                            description = "GitHub Releases から最新バージョンを自動確認し、ダウンロードした APK の SHA-256 ハッシュを検証してからインストールを行います。"
                        )
                        Button(
                            onClick = {
                                onDismiss()
                                viewModel.checkForUpdates(userInitiated = true)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("アップデートを確認する")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RepoLinkButton("macOS 版", "https://github.com/burugou05-wq/Folio", Modifier.weight(1f))
                            RepoLinkButton("Android 版", "https://github.com/burugou05-wq/Folio-Android", Modifier.weight(1f))
                            RepoLinkButton("Windows 版", "https://github.com/burugou05-wq/Folio-Windows", Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HelpCard(
    icon: ImageVector,
    title: String,
    description: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RepoLinkButton(
    label: String,
    url: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        },
        modifier = modifier
    ) {
        Icon(
            Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
