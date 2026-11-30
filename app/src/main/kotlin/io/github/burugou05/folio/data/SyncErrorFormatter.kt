package io.github.burugou05.folio.data

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.SerializationException
import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Translates raw network, OAuth, and Google Drive API exceptions into clear Japanese messages.
 */
object SyncErrorFormatter {

    fun format(err: Throwable): String {
        if (err is TimeoutCancellationException || hasCause<SocketTimeoutException>(err)) {
            return "Google サーバーとの通信がタイムアウトしました。通信環境を確認してからもう一度お試しください。"
        }
        if (hasCause<EOFException>(err) || hasCause<ProtocolException>(err) || hasCause<SocketException>(err)) {
            return "Google サーバーとの通信が途中で切断されました。もう一度同期をお試しください。"
        }
        if (hasCause<UnknownHostException>(err) ||
            hasCause<ConnectException>(err) ||
            hasCause<NoRouteToHostException>(err)
        ) {
            return "ネットワークに接続できません。Wi-Fi やモバイルデータ通信を確認してからもう一度お試しください。"
        }
        if (hasCause<SSLException>(err)) {
            return "安全な通信の確立に失敗しました。端末の日時設定やネットワーク環境をご確認ください。"
        }
        if (err is SerializationException) {
            return "サーバーからの応答データの解析に失敗しました。"
        }

        val raw = err.localizedMessage ?: err.message.orEmpty()
        val lower = raw.lowercase()

        return when {
            "unable to resolve host" in lower || "no address associated with hostname" in lower ->
                "ネットワークに接続できません。Wi-Fi やモバイルデータ通信を確認してからもう一度お試しください。"
            "timed out" in lower || "timeout" in lower ->
                "Google サーバーとの通信がタイムアウトしました。通信環境を確認してからもう一度お試しください。"
            "invalid_grant" in lower || "token has been expired or revoked" in lower || "401" in lower || "認証が期限切れ" in lower ->
                "Google アカウントの認証が期限切れ、または無効になりました。Google Drive 同期設定から再度サインインしてください。"
            "access_denied" in lower ->
                "Google アカウントのアクセス許可がキャンセルまたは拒否されました。"
            "invalid_client" in lower || "unauthorized_client" in lower ->
                "Google OAuth クライアント設定が無効です。同期設定を確認してください。"
            "storagequotaexceeded" in lower || ("quota" in lower && "exceeded" in lower) ->
                "Google ドライブの空き容量が不足しているためアップロードできません。"
            "ratelimitexceeded" in lower || "userratelimitexceeded" in lower || "http 429" in lower ->
                "Google Drive へのアクセスが一時的に集中しています。少し時間を置いてから再試行してください。"
            "http 403" in lower ->
                "Google Drive へのアクセス権限が不足しています。再度サインインして権限を許可してください。"
            "http 500" in lower || "http 502" in lower || "http 503" in lower || "http 504" in lower ->
                "Google Drive サーバー側で一時的なエラーが発生しています。しばらく待ってからもう一度お試しください。"
            raw.isBlank() ->
                "Google Drive との同期中に不明なエラーが発生しました。"
            containsJapanese(raw) -> raw
            else -> "Google Drive との通信中にエラーが発生しました（$raw）。"
        }
    }

    private inline fun <reified T : Throwable> hasCause(err: Throwable): Boolean {
        var cur: Throwable? = err
        var depth = 0
        while (cur != null && depth < 12) {
            if (cur is T) return true
            cur = cur.cause
            depth++
        }
        return false
    }

    private fun containsJapanese(text: String): Boolean =
        text.any { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' }
}
