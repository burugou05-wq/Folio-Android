package io.github.burugou05.folio.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.burugou05.folio.ui.FolioViewModel
import kotlinx.coroutines.launch

private const val PIXIV_LOGIN_URL =
    "https://accounts.pixiv.net/login?return_to=https%3A%2F%2Fwww.pixiv.net%2F"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PixivLoginSheet(
    viewModel: FolioViewModel,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isManualExpanded by remember { mutableStateOf(false) }
    var manualSessionId by remember { mutableStateOf("") }

    fun captureCookies(autoDismissIfValid: Boolean) {
        if (isSaving) return
        isSaving = true
        scope.launch {
            val rawCookie = runCatching {
                CookieManager.getInstance().getCookie("https://www.pixiv.net")
            }.getOrNull()
            val saved = runCatching { viewModel.savePixivSessionFromCookies(rawCookie) }.getOrDefault(false)
            isSaving = false
            if (saved) {
                onSuccess()
                onDismiss()
            } else if (!autoDismissIfValid) {
                statusMessage = "ログイン済みの pixiv セッションがまだ確認できません。サインイン完了後にもう一度お試しください。"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "閉じる")
                    }
                    Text(
                        text = "pixiv にログイン",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        TextButton(onClick = { captureCookies(autoDismissIfValid = false) }) {
                            Text("ログイン反映")
                        }
                    }
                }

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    HorizontalDivider()
                }

                Text(
                    text = "公式ページで pixiv にサインインすると、アカウント設定に応じた R-18・ログイン限定作品をリンクから取得できます。ログイン完了後は自動で閉じます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            WebView(ctx).apply {
                                cookieManager.setAcceptThirdPartyCookies(this, true)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: android.graphics.Bitmap?
                                    ) {
                                        isLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        val host = url?.let { runCatching { Uri.parse(it).host?.lowercase() }.getOrNull() }
                                        if (host == "www.pixiv.net" || host == "pixiv.net") {
                                            captureCookies(autoDismissIfValid = true)
                                        }
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean = false
                                }
                                loadUrl(PIXIV_LOGIN_URL)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    TextButton(
                        onClick = { isManualExpanded = !isManualExpanded },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "上級者向け: PHPSESSID を直接入力",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            if (isManualExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = isManualExpanded) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = manualSessionId,
                                onValueChange = { manualSessionId = it },
                                label = { Text("PHPSESSID") },
                                placeholder = { Text("12345678_xxxxxxxx...") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val input = manualSessionId.trim()
                                    if (input.isEmpty() || isSaving) return@Button
                                    isSaving = true
                                    statusMessage = null
                                    scope.launch {
                                        val ok = runCatching { viewModel.saveManualPixivSession(input) }
                                            .getOrDefault(false)
                                        isSaving = false
                                        if (ok) {
                                            onSuccess()
                                            onDismiss()
                                        } else {
                                            statusMessage = "有効な PHPSESSID を入力してください。"
                                        }
                                    }
                                },
                                enabled = !isSaving && manualSessionId.isNotBlank()
                            ) {
                                Text("保存")
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("閉じる")
                        }
                        Button(
                            onClick = { captureCookies(autoDismissIfValid = false) },
                            enabled = !isSaving,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("ログイン状態を反映")
                        }
                    }
                }
            }
        }
    }
}
