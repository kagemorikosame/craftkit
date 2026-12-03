# Contributing to CraftKit

**English** | [日本語](#日本語)

Thanks for your interest! Bug reports, ideas and pull requests are welcome.

## Development setup

Requirements: JDK 25+, Git. Gradle is provided by the wrapper.

```sh
./gradlew build                      # compile, tests, detekt, Spotless, Checkstyle, SpotBugs
./gradlew spotlessApply              # format before committing
./gradlew publishToMavenLocal        # use your build from other workspaces
cd examples && ../gradlew craftBuildAll
../gradlew craftDev -PcraftkitAcceptEula=true    # manual hot reload testing (accepts the Minecraft EULA)
```

## Guidelines

- Keep `craftkit.api` stable and Java-friendly. Breaking changes need a deprecation first (SemVer).
- Everything a module registers must be released on disable. Add a test to `dev-host` or `runtime`
  when you touch the lifecycle (see `HotReloadTest`).
- New features come with tests and documentation in **both** `docs/en` and `docs/ja`.
- Commit messages: imperative mood, e.g. `Add GUI pagination`.
- By contributing you agree that your contributions are licensed under the MIT License.

---

## 日本語

コントリビュートに興味を持っていただきありがとうございます。バグ報告、アイデア、プルリクエストを歓迎します。

### 開発環境

JDK 25 以上と Git が必要です。Gradle は Wrapper に含まれています。

```sh
./gradlew build              # コンパイル・テスト・detekt・Spotless・Checkstyle・SpotBugs
./gradlew spotlessApply      # コミット前に整形
./gradlew publishToMavenLocal
cd examples && ../gradlew craftBuildAll
```

### ガイドライン

- `craftkit.api` は安定した Java 互換 API として保ちます。互換性を壊す変更には、事前に非推奨化の期間を設けてください（SemVer）。
- モジュールが登録したものは、無効化されたときにすべて解放される必要があります。ライフサイクルに関わる変更には `dev-host` または `runtime` のテストを追加してください（`HotReloadTest` を参照）。
- 新機能にはテストを付け、`docs/en` と `docs/ja` の**両方**にドキュメントを書いてください。
- コントリビュートした内容は MIT ライセンスで提供されることに同意したものとみなします。
