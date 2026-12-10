# 使い方

[English](README.md) | 日本語

このガイドでは、アプリの使い方を説明します。vSIM の接続、送信内容の設定、記録、
届いたデータの確認、端末からの SIM の管理を扱います。

<!-- slot: developers -->
アプリのビルドやデバイス定義の追加については、[README](../../README.ja.md) と
[device-definitions.md](../device-definitions.md) を参照してください。
<!-- /slot: developers -->

## できること

このアプリは、Android 端末をテスト用の IoT デバイスにします。位置、電池の残量と温度、
電波強度、加速度、照度を測定し、設定した間隔で、SORACOM Arc のバーチャル SIM (vSIM)
を通して SORACOM Unified Endpoint へ送信します。SORACOM Harvest Data に届いたデータは
ホーム画面に一覧で表示されるため、端末から離れずに到達を確認できます。

<!-- slot: about -->
送信するのは、アプリを開いている間だけです。アプリを離れると送信は一時停止し、
戻ると再開します。
<!-- /slot: about -->

## 必要なもの

- Android 8.0 以降と、QR コードの読み取りに使う Google Play 開発者サービス
- Arc の vSIM がある SORACOM のアカウント
- 送信データの一覧表示と、アプリからの SIM の設定変更には、SORACOM Air の
  メタデータサービスと SORACOM Harvest Data を有効にしたグループ

> [!WARNING]
> SORACOM の利用料金は、SORACOM との契約に基づいて請求されます。

## 目次

<!-- slot: pages-start -->
<!-- /slot: pages-start -->
1. [はじめに](getting-started.ja.md): vSIM を登録して接続する
2. [設定の状態](setup-status.ja.md): 5 つの確認項目の意味と、設定の完了のしかた
3. [テレメトリ](telemetry.ja.md): デバイス、センサー、間隔、形式、プロトコル
4. [記録と送信データ](recording.ja.md): 送信を始め、届いたデータを確認する
5. [SIM の管理](sim.ja.md): 名前、タグ、グループ、セッション、解約
6. [接続構成](connection-config.ja.md): サーバー、鍵、AllowedIPs、書き出し
7. [トラブルシューティング](troubleshooting.ja.md): 表示されるメッセージと対処
<!-- slot: pages -->
<!-- /slot: pages -->
