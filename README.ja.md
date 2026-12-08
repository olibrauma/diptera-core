# Diptera Core

[English](README.md) | 日本語

**SORACOM に対応した、自由・オープンソースの Android 向け IoT テストクライアントです。**

Diptera Core は、Android 端末をテスト用の IoT デバイスにします。位置、電池の残量と温度、
電波の強さ、加速度、照度を測り、決めた間隔で
[SORACOM Arc](https://soracom.jp/services/arc/) のバーチャル SIM (vSIM) を通して送ります。

ウェブサイト: [diptera.olibrauma.com/ja/core](https://diptera.olibrauma.com/ja/core/)

使い方: [docs/guide](docs/guide/README.ja.md)

## できること

- **QR コード 1 つで接続。** Arc の vSIM の QR コードを読み取ります。QR コードが
  なければ、端末で鍵ペアを作って登録できます。
- **送り方を選べる。** JSON、CBOR、MessagePack を、UDP、TCP、HTTP で
  SORACOM Unified Endpoint へ送ります。
- **届いたデータを確かめられる。** ホーム画面に、SORACOM Harvest Data に届いた
  データが並びます。
- **SIM を端末から管理。** SORACOM Air のメタデータサービスを通して、名前、タグ、
  グループ、セッションを扱えます。
- **デバイスの定義を足せる。** JSON の定義ファイルを置くだけで、別のデバイスの形式で
  送れます ([docs/device-definitions.md](docs/device-definitions.md))。
  Diptera Core が持つ定義は、センサーを選んで送る「この端末」の 1 つです。

Diptera Core が送るのは、アプリを開いている間だけです。

## 必要なもの

- Android 8.0 以降と、Google Play 開発者サービス (QR コードの読み取りに使います)
- [SORACOM Arc](https://soracom.jp/services/arc/) の vSIM がある SORACOM のアカウント
- 送ったデータの表示と SIM の設定の変更には、
  [SORACOM Air のメタデータサービス](https://users.soracom.io/ja-jp/docs/air/use-metadata/)と
  [SORACOM Harvest Data](https://soracom.jp/services/harvest/) をオンにしたグループ

データは [SORACOM Unified Endpoint](https://users.soracom.io/ja-jp/docs/unified-endpoint/) に届き、
そこから SORACOM Harvest Data、ほかの SORACOM のサービス、自分のサーバーへ渡ります。
SORACOM の利用料金は、SORACOM との契約に基づいて請求されます。

> [!NOTE]
> Diptera Core は、ISV (独立系ソフトウェアベンダ) の Olibrauma が開発しています。
> Diptera Core は、その対応サービスの事業者が提供、承認、または保証するものではありません。
> SORACOM は[株式会社ソラコム](https://soracom.jp/)の商標です。

## Diptera

Google Play で配っている [Diptera](https://diptera.olibrauma.com/ja/) は、Diptera Core を
もとにした IoT テストクライアントです。Pro へのアップグレードで、vSIM を 5 つまで
保存でき、バックグラウンドで送信でき、3 つのリファレンス機種を再現できます。
Pro は買い切りで、7 日間の無料トライアルがあります。

## 構成

| モジュール | 中身 |
|---|---|
| `:engine` | メタデータサービス、トンネル、センサー、送信、保存のインターフェース |
| `:ui` | Compose の画面、ナビゲーション、ViewModel、文言 |
| `:app` | Diptera Core のアプリ (無料の機能だけを持つ) |

## ビルド

```sh
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

## ライセンス

GNU GPL version 3 ([LICENSE](LICENSE)) に、Google Play 開発者サービスと ML Kit との
組み合わせを認める追加許可 ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)) を付けています。
名前とアイコンの扱いは [TRADEMARKS.ja.md](TRADEMARKS.ja.md) を、セキュリティの問題の報告は
[SECURITY.ja.md](SECURITY.ja.md) を、貢献については
[CONTRIBUTING.ja.md](CONTRIBUTING.ja.md) を見てください。
