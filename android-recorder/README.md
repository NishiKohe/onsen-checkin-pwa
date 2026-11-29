# 旅の記録 Android試作 v0.1

既存PWAを置き換えず、画面OFF中の測位と端末内保存を検証する独立したAndroidアプリです。Galaxy Watch6／Samsung Health／Health Connectへの接続はまだ行いません。

## 操作

1. テスト用APKをAndroid端末へインストールする。
2. 画面を開いて「旅行の記録を開始」。正確な位置情報を許可し、通知も許可する。位置情報は端末設定でONにする。
3. 位置を取得できたことと最終取得時刻を確認し、ホーム画面へ戻すか画面をOFFにして移動する。
4. アプリまたは記録中の通知から停止する。
5. 「記録の一覧を更新」で保存分を選び、GPXに書き出す。Androidの保存先選択画面で保存する。
6. GPX取込版の温泉チェックアプリを開き、「旅行」の「移動経路から復元」でGPXを選ぶ。その後「旅をまとめて記録」で訪問候補を確定する。

開始・停止・GPX出力を手動で行う試作です。PWAとの自動同期、アカウント紐付け、運動の自動検出は未実装です。GPX取込はPR #3の機能であり、同PRが未公開の場合は公開PWAへの取り込みはまだ利用できません。

## 保存と測位

- 位置情報用フォアグラウンドサービスを利用。画面を開いた状態でのユーザー操作から開始する。
- 常時位置情報の権限、再起動時の自動開始、WorkManagerによる継続測位は使わない。
- GPS・ネットワーク位置情報を登録し、30秒・20mを更新要求の目安とする。OSがこの間隔を保証するものではない。
- 精度150m以内・直近2分以内の位置だけを採用し、記録間隔は最低15秒。精度が低い場合は待機する。
- 各記録点をアプリ専用ファイルへ追記し同期する。途中で途切れた最終行は記録点として扱わない。
- UTC日付の切替または4万点で新しいファイルへ分割。過去ファイルを削除しない。
- GPXには実測座標、UTC日時、取得精度を記載。5分超の空白は別セグメントにする。
- INTERNET権限を持たず、独自サーバーへの送信やクラウド同期を実装しない。Androidの保存先選択画面でユーザーがクラウド保存先を選ぶことは可能。
- アプリの削除・データ消去で記録も消える。必要なデータは事前にGPXへ書き出す。

## 中断の扱い

`START_NOT_STICKY`を使用し、強制停止・再起動・プロセス消失後に勝手に追跡を再開しない。プロセス消失前に保存できた行は残す。再び画面を開いた時は、継続中のサービスがなければ記録中と表示しない。強制停止後などは新しい記録を明示的に開始する。

メーカー独自の省電力制御、圏外や屋内の測位欠落、GPS取得精度、実際の消費電力は実機検証が必要です。画面OFF中の継続記録をすべての端末・状況で保証する完成版ではありません。

## 検証

- JVMテスト：記録点の検証、未完了の末尾行からの復旧、順序、既存ファイル維持、GPXのXMLとUTC日時・セグメント分割。
- Android 15エミュレーター：画面上の開始操作、モック位置の記録、画面OFF後の追加記録、停止後のファイル再読込とGPX生成。
- 実機：ROG Phone 8 Proで、画面OFFの徒歩・鉄道移動、30分／2時間／半日の記録、OS省電力ON/OFF、圏外、位置権限の取消、強制停止、再起動、電池差分を今後測定する。
- Galaxy Watch6：Samsung Healthとの同期、GPX出力、Health Connectへの経路同期の有無を次段階で検証する。

## ビルド

JDK 17、Gradle 8.11.1、Android Gradle Plugin 8.9.2、Android SDK 35。最低Android 8.0（API26）、targetSdk35。Android Studioでこのフォルダーを開くか、Gradle導入済みの環境で以下を実行する。

```sh
gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

GitHub Actions `Android trip recorder prototype`でビルドとエミュレーターテストを行い、テスト用APKを成果物に保存する。デバッグ署名の試作用であり、Playストア配布・正式署名・更新用の鍵管理は別途設計する。

## 公式仕様の参照

- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.android.com/build/releases/agp-8-9-0-release-notes
