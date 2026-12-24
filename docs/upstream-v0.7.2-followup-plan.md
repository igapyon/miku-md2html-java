# Node 0.7.2 追従計画

比較対象は [miku-md2html](https://github.com/igapyon/miku-md2html) の Node 0.7.2、
commit `157902fb61e891d1f99c0a308a344acec4636f21` です。ローカルの merge
commit を固定点にします。Java artifact と現在の互換性目標はいずれも 0.7.2 です。Node 0.4.0 は旧回帰テストの参照点です。Java 8 と単体 JAR を前提にします。

| 差分 | Java 側の照合先 | 受入条件 |
| --- | --- | --- |
| 0.5.0 画像処理の残差 | ImageEmbeddingSession、LocalAssetResolver、FileConversion | 既存27件の比較を維持し、サイズ境界、参照と埋め込み、出力衝突、報告失敗を確認する |
| 0.6.0 レンダラー | HtmlDocumentRenderer、HtmlOutputV060Test、GeneratedTableWhitespaceParityTest | 先頭 H1 と構造空行の既存検査を維持し、記録済みの表パーサー差分を再確認する |
| 0.7.0 目次と front matter | CliArguments、ConvertOptions、MarkdownConverter、HtmlDocumentRenderer | 深さ1〜6と既定値、no-toc 優先、見出し ID 維持、YAML コメントの位置・エスケープを比較する |
| 0.7.0〜0.7.1 テーマ | HtmlDocumentRenderer、同梱 CSS と viewer JS | 同じ順序でスタイルを埋め込み、Default・Ember・Harbor の切り替えと Harbor の暗色端末での白背景を検証する |
| 既存の構文ハイライト差分 | Java のコードブロック出力、既存 Rhino 調査 | 言語別マークアップ、上限超過時の警告とプレーン表示、単体 JAR を照合する |
| 0.7.2 CLI ヘルプ | MikuMd2htmlCli、docs/cli.md、README | CLI 契約を揃え、Java 固有の起動例と製品表記を除いた共通部分、stdout、stderr、終了値を比較する |

## HTML の比較方針

HTML のバイト比較は差を見つけるために使います。DOM の意味、ブラウザーでの表示、
コードなどの原文、機械向け契約に影響しない整形用の空白・改行差は許容します。
その差だけを消すための出力加工は加えず、必要な場合は比較ケースで許容範囲を明示します。
セルの分割、本文やコードの文字、診断、終了値などに影響する差は個別に評価します。

## 実装順

1. 固定 Node bundle で共通の入力を実行し、HTML・診断・JSON・終了値の基準を採取する。
   既存 0.4.0、0.5.0、0.6.0 fixture は回帰検査に使う。JSON の製品バージョンなど、
   比較から外す項目は理由を明記し、HTML の空白は比較前に正規化しない。
2. 目次と YAML の CLI・Core・出力を一緒に移植する。フェンス内の見出し風テキスト、
   YAML コメント終端を含む入力、既定時のコメント省略を検査する。
3. 同じ固定点から viewer 素材を移植し、埋め込み順、テーマ切り替え、印刷を確認する。
4. 画像処理と構文ハイライトの残差を固定出力で再現して解消する。構文ハイライトは
   実装方式を決める前に Java 8 と新しい LTS での単体実行と処理上限を検証する。
5. 実装済みの契約をヘルプと文書に反映し、Maven test/package、配布 JAR の smoke、
   固定 Node 出力との比較を実行する。Java 8 と新しい LTS の実行結果は別途確認する。
   互換性の確認範囲と残る差分を記録する。artifact は 0.7.2 に更新済み。

画像処理の詳しい受入項目は [0.5.0 計画](upstream-v0.5.0-followup-plan.md)、
既知差分は [移行状況](remaining-migration-items.md) を参照します。

## 実装後の比較

```sh
node scripts/compare-node-v0.7.2-java.mjs <node-0.7.2-bundle> <java-jar>
```

CLI ヘルプの共通本文、目次の深さ・非表示、見出し ID、front matter のエスケープ、
埋め込み CSS・JS、不正な深さ指定の終了値を比較しています。

構文ハイライトの調査では OpenJDK 17 上で Rhino 1.7.15.1 に upstream の
highlight.js 11.11.1 の core を渡しました。ES6 モードでも `class Response` を
構文解析できず、終了コード 3 でした。直接読み込みは不合格です。
変換済み素材での全 grammar、実行予算、Java 8/25 の確認は未実施です。

開発用の `scripts/probe-highlight-rhino.mjs` は、upstream の TypeScript で
highlight.js を ES5 に変換し、固定サンプルを Node と Rhino で比較します。
OpenJDK 17 では 13 サンプル中 10 件が一致しました。Python と HTML/XML の
計3件は、変換後も残る Unicode 正規表現の `u` フラグを Rhino が解析できず失敗しました。
この比較は言語ごとの独立実行です。言語をまたぐ埋め込み、製品のトークン emitter、
ホスト分離、実行予算、Java 8/25 の検証は残っています。

## ブラウザーでの構文ハイライト

Java 8 と単体 JAR を維持するため、固定した highlight.js 11.11.1 を生成 HTML に
同梱し、ブラウザーで実行します。`node scripts/build-highlight-viewer.mjs <node-project>`
で同梱素材を再生成できます。Java の CLI 実行と Maven ビルドに Node は不要です。
Node 版との違いは、変換時のトークン生成と診断がブラウザー側に移る点です。
JavaScript 無効時や処理を省略した場合もコードは平文で読めます。Chrome でローカル
HTML の JavaScript、Python、HTML の色付けと raw HTML の分離を確認しました。
