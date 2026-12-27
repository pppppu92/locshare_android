# GEMINI.md

This file provides guidance to Gemini CLI when working with code in this repository (same rules as CLAUDE.md).

## Core rules

- Never hardcode or commit a Google Apps Script (GAS) web app URL. Users enter it on the in-app Settings screen; it is stored only in SharedPreferences (`SettingsRepository`). Anyone with the URL can read every member's location.
- Room uses `fallbackToDestructiveMigration`: bumping the DB version without a migration wipes unsent `location_logs`. Always add an explicit migration when changing the schema.
- Keep location requests battery-friendly (balanced power accuracy, batched uploads). Intervals follow the speed tiers in `service/SpeedTier.kt`; do not raise them or switch to high accuracy without a stated requirement.
- UI strings and code comments are written in Japanese.

## Further docs

- Commands: [docs/development.md](docs/development.md)
- Architecture and event flow: [docs/architecture.md](docs/architecture.md)
- GAS / spreadsheet setup: [docs/sheets-setup.md](docs/sheets-setup.md)
