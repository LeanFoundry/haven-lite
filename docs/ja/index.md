---
layout: default
title: haven-lite
---

<p align="center" style="font-size:.9em">
  <a href="../">English</a> · <a href="../zh/">简体中文</a> · <a href="../es/">Español</a> · <a href="../fr/">Français</a> · <a href="../de/">Deutsch</a> · <a href="../pt/">Português</a> · <a href="../ru/">Русский</a> · <b>日本語</b> · <a href="../ko/">한국어</a> · <a href="../ar/">العربية</a> · <a href="../hi/">हिन्दी</a> · <a href="../bn/">বাংলা</a>
</p>

haven-lite は Android 向けのリモートアクセスアプリです。ターミナル、リモートデスクトップ、ファイルを扱えます。GlassHaven の Haven を個人的にフォークし、リモートアクセスに絞ったものです。

[Releases](https://github.com/LeanFoundry/haven-lite/releases)

## 機能

- **[ターミナル](../features/terminal.md)** — SSH、Mosh、Eternal Terminal、USB / Bluetooth / BLE シリアルコンソール、tmux セッションの復元、設定可能なキーボードツールバー。
- **[デスクトップ](../features/desktops.md)** — キーキャプチャとデバイスリダイレクトに対応した RDP、VNC、SPICE、GLKVM / PiKVM。
- **[ファイル](../features/files-and-cloud.md)** — SFTP/SCP、SMB、Google ドライブ、相互のコピーと移動、エディタ、プレビュー、アーカイブ、フォルダ同期、DLNA。
- **[接続](../features/connections.md)** — ポート転送（-L/-R/-D）、踏み台ホスト、SOCKS/HTTP プロキシ、ポートノッキングと SPA、SSH 鍵と FIDO2。
- **[Reticulum](../features/reticulum.md)** — メッシュネットワーク上のシェル、ファイル転送、ポート転送。
- **[USB 転送](../features/usb.md)** — スマートフォンに接続した USB 機器を USB/IP または usbredir でリモートホストに渡します。
- **[セキュリティ](../features/security.md)** — 画面ロック、ホスト鍵の検証、暗号化バックアップ、テレメトリなし。

[機能](../FEATURES.md)

## 含まれない機能

Haven と異なり、haven-lite には AI やエージェント機能、メール、VPN トンネル、ローカル Linux、メディア変換、文字やコードの読み取り、カメラ共有、内蔵認証システムがありません。クラウドストレージは Google ドライブと SFTP のみです。

## フレーバー

full はすべて入り。terminal は RDP、SPICE、クラウドストレージなし。storage は terminal にクラウドストレージを追加。

## ソースからビルド

必要な環境とコマンドは README にあります。 [README](https://github.com/LeanFoundry/haven-lite#build-from-source)

## 不具合の報告

[GitHub Issues](https://github.com/LeanFoundry/haven-lite/issues)

---

[プライバシーポリシー](../privacy-policy.html) · [ソースコード](https://github.com/LeanFoundry/haven-lite) · [翻訳に協力する](../translate.html)

AGPL-3.0 のオープンソースです。GlassHaven とコントリビューターによる Haven を基にしています。 ([Haven](https://github.com/GlassHaven/Haven), [LICENSE](https://github.com/LeanFoundry/haven-lite/blob/main/LICENSE))
