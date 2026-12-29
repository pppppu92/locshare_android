# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Core rules

- Never hardcode or commit a Google Apps Script (GAS) web app URL. Users enter it on the in-app Settings screen; it is stored only in SharedPreferences (`SettingsRepository`). Anyone with the URL can read every member's location.
- Room has no destructive fallback: bumping the DB version without a migration crashes at startup. Always add an explicit migration when changing the schema, and commit the exported schema JSON in `app/schemas/`.
- Keep location requests battery-friendly (balanced power accuracy, batched uploads). Intervals follow the speed tiers in `service/SpeedTier.kt`; do not raise them or switch to high accuracy without a stated requirement.
- UI strings and code comments are written in Japanese.

## Further docs

- Commands: [docs/development.md](docs/development.md)
- Architecture and event flow: [docs/architecture.md](docs/architecture.md)
- GAS / spreadsheet setup: [docs/sheets-setup.md](docs/sheets-setup.md)

## 設計とレビューの進め方
- **agy（Gemini）に相談しながら進める**: 次の節目では、ユーザーに言われなくても agy に相談する。誤字の修正など、判断の余地がない変更では不要。
  - 設計を決めるとき: 先に自分の案を固め、それを見せずに同じ問いを聞いてから、相違点を話し合う
  - 実装を終えて PR を作る前: 差分を見せて、バグと見落としを聞く
- 指摘はコードや公式資料で確かめてから採否を決め、採用しなかったものは理由とともにユーザーに報告する。agy に実装はさせない。
- 相談の内容は Google に送信される。GAS の URL、位置情報、ユーザー名などの個人情報は送らない。

## Git 運用
- **Issue 着手時のコミット先**: `origin/main` から `issue-{番号}-{英語の要約}` ブランチを新規に切ってコミット・push し、`main` 向けのドラフト PR を作成する。既存の worktree ブランチ（`worktree-*`）には直接コミットしない。この手順はユーザーへの確認なしで進めてよい。
- **未マージのブランチに依存する場合**: 着手する Issue が未マージのブランチの変更を前提とするときだけ、そのブランチから分岐し、PR のベースもそのブランチにする。PR 本文に依存関係を 1 行書く。