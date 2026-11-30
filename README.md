# Folio for Android

[![Folio (macOS)](https://img.shields.io/badge/macOS-Folio-24292F?style=for-the-badge&logo=apple&logoColor=white)](https://github.com/burugou05-wq/Folio)
[![Folio-Windows](https://img.shields.io/badge/Windows-Folio--Windows-0078D4?style=for-the-badge&logo=windows&logoColor=white)](https://github.com/burugou05-wq/Folio-Windows)

[Folio (macOS)](https://github.com/burugou05-wq/Folio) / [Folio (Windows)](https://github.com/burugou05-wq/Folio-Windows) と Google Drive 経由で双方向同期できる Android 版イラスト管理アプリです。Kotlin / Jetpack Compose / Material Design 3 で実装しています。

## 主な機能

- **Material 3 純正デザイン**: Dynamic Color・低彩度ニュートラルサーフェス・Edge-to-Edge・Predictive Back・タブレット 2 ペイン表示に対応。
- **作品登録（端末 / X / pixiv）**: Android Photo Picker からの複数枚選択（並べ替え・除外対応）、X（Twitter）や pixiv（`pixiv.net/artworks/...`・`i.pximg.net`）リンクからのオリジナル画質取得、アプリ内 pixiv ログインによる年齢制限（R-18 等）作品の取得、共有シート連携（Share Intent）に対応。
- **イラスト / 漫画の種別管理**: 作品ごとに「イラスト / 漫画」を設定でき、検索バー下の「すべて / イラスト / 漫画」で切り替え可能（Google Drive 経由で macOS / Windows 版とも互換タグで同期）。
- **作品ビューア & 詳細編集**: X（Twitter）風フルブリード横スワイプ（ページ境界シームレス遷移・縦スワイプで閉じる）・連続縦スクロール切替（表示形式を自動保存）、ピンチ／ダブルタップ位置基準ズーム、ページ並べ替え・表紙設定、作者/元作品/キャラ/タグからの絞り込み遷移、AI解析結果・URLコピー対応。
- **統合検索（文字 + オンデバイス AI）**: 文字検索と色調・明るさ・彩度・ML Kit ラベル・日英コンセプト辞書を使ったオフライン AI 検索を 1 つの検索バーで統合利用。似たイラスト検索や WAL モード SQLite キャッシュにも対応。
- **Google Drive 双方向同期**: マイドライブの `Folio/` フォルダを使い、macOS / Windows 版と作品追加・編集・ページ変更・削除（Tombstone）を双方向同期。一時的通信エラー時の自動リトライ・サインアウト・アカウント切り替えに対応。
- **ヘルプ・自動アップデート**: アプリ内ヘルプ・ガイドを搭載し、GitHub Releases から SHA-256 検証付きで APK をダウンロード・インストールできます。

## 動作環境

- Android 10（API 29）以上

## インストール

[Releases](https://github.com/burugou05-wq/Folio-Android/releases) から最新の APK をダウンロードしてインストールしてください。

## ビルド方法

`local.properties`（または環境変数 `FOLIO_GOOGLE_CLIENT_ID` / `FOLIO_GOOGLE_CLIENT_SECRET`）を設定したうえで以下を実行します。

```bash
./gradlew testDebugUnitTest assembleDebug
```

`app/build/outputs/apk/debug/app-debug.apk` に APK が生成されます。

## 仕様書

- [Android アプリ仕様書](docs/android-app-spec.md)
- [Google Drive 同期仕様書](docs/google-drive-sync-spec.md)
