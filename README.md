# HyprDroid

**Hyprland philosophy, built for Android.** A touch-first, riceable home screen with tiling widgets, named workspaces and shareable dotfiles. No root, open source.

[Русская версия](README.ru.md)

<p>
  <img src="docs/images/alpha/monolith.png" width="24%" alt="Monolith rice: monochrome tiles and icons, rain wallpaper, terminal with help output">
  <img src="docs/images/alpha/velvet.png" width="24%" alt="Velvet rice: translucent purple tiles, gradient focus border, glow wallpaper">
  <img src="docs/images/alpha/forge.png" width="24%" alt="Forge rice: JetBrains Mono, square tiles, orange accent icons, grid wallpaper">
  <img src="docs/images/alpha/mocha.png" width="24%" alt="Mocha rice: the classic HyprDroid look with a starfield">
</p>

*The same layout in four rices — Monolith, Velvet, Forge and Mocha. Every look is data: one token system, no hard-coded themes. Screenshots come from the CI emulator (Android 17).*

> **Status: public Alpha (v1.0.0-alpha.3).** Tested on the author's Pixel 9 and on Android 15/17 emulators in CI; expect rough edges. English and Russian interface. See [Known limitations](#known-limitations).

## What it does

- **Tiling home screen.** Split the desktop into tiles — app launcher, terminal and modules installed from the signed GitHub catalog (clock, battery). Resize with two fingers, swap tiles by long-pressing a header and dragging, split right or down from the tile menu. Gaps and focus borders follow your theme.
- **Named workspaces.** 1–9 workspaces with their own apps and tile layouts. Swipe between them, add with `+`, long-press a workspace to rename, move or delete it. Slide, fade or instant transitions.
- **Deep theming without code.** Palette, accent, corner radii, gaps, border width and gradient, tile opacity, fonts (system or bundled JetBrains Mono), themed icons (shape and monochrome style) and original procedural wallpapers — with live preview and one-step undo.
- **Dotfiles.** Export your whole setup to a human-readable `hyprdroid.toml`, keep it in Git, share it. Importing shows a preview and a report (missing apps, modules), applies atomically per store and can be undone. Files are data only: nothing is ever executed or installed. → [Dotfiles guide](docs/user/DOTFILES.md)
- **Panels and quick settings.** Left and right side panels with clock, battery, Android widgets, app shortcuts and quick-setting tiles; optional panels over other apps; a pull-down shade.
- **Built-in terminal.** Safe shell-like commands (`help`, `hypr search`, `hypr install clock-tile`, `hypr tile add` …) — not a Linux shell, and it never runs arbitrary programs.
- **Signed modules.** `.hyp` tile packages with Ed25519 signatures and SHA-256 checks, rendered through a sandboxed, isolated-process Lua runtime. → [SDK](https://github.com/PseudoEF/HyprDroid-SDK), [official packages](https://github.com/PseudoEF/HyprDroid-Packages)

## Try a rice in 30 seconds

1. Install HyprDroid and pick it as your home app.
2. Download one of the rices: [`monolith.toml`](rices/monolith.toml), [`velvet.toml`](rices/velvet.toml), [`forge.toml`](rices/forge.toml).
3. The rices use the clock and battery tiles, which install from the signed catalog. In a terminal tile run `hypr repo update`, `hypr install clock-tile` and `hypr install battery-tile` (the import preview lists anything missing).
4. Open **⋮ → Settings → Appearance → Dotfiles → Import** (*Настройки → Оформление → Dotfiles → Импорт*), choose the file, check the preview, tap **Apply** (*Применить*).
5. Didn't like it? **Undo import** (*Откатить импорт*) brings your previous setup back.

| Settings | Imported rice | Tile actions |
| --- | --- | --- |
| <img src="docs/images/alpha/shell-settings.png" width="220" alt="Settings: rice carousel with live miniatures, sections with icons"> | <img src="docs/images/alpha/dotfile-velvet-applied.png" width="220" alt="Velvet rice applied from a dotfile"> | <img src="docs/images/alpha/w1-tiling-actions.png" width="220" alt="Tiles after split and swap"> |

## Install

- **Download** the APK from [Releases](https://github.com/PseudoEF/HyprDroid/releases) and check it against the `.sha256` file next to it.
- Android 10 (API 29) or newer. No root, Shizuku, ADB or unlocked bootloader.
- After installing, press Home and choose HyprDroid. You can switch back to any launcher in Android settings or from **⋮ → Settings → System → Other launcher** (*Система → Другой лаунчер*).
- Updates install over the previous version and keep your data. → [Updating and signing](docs/UPDATING.md)

## Known limitations

- **Tiling is for HyprDroid's own tiles.** Android does not let a launcher place or resize other apps' windows without privileged APIs; HyprDroid does not fake it.
- **The system status bar cannot be replaced.** The top bar lives on the home screen only.
- **Quick settings use public Android APIs.** Wi-Fi and Bluetooth tiles open the system panel where Android requires it instead of pretending to toggle.
- **Optional permissions are opt-in:** panels over other apps (display over other apps) and the power menu shortcut (a minimal accessibility service with no event access). The launcher works without both.
- **Running your own Lua packages** is limited to the separate Developer Edition and currently disabled while the runtime gate is closed. → [Developer Edition](docs/DEVELOPER_EDITION.md)
- Work profiles are not supported yet.

## Roadmap

Visual foundation, dotfiles, tiling actions and named workspaces are done. Next: polishing settings UX, side-panel content, measurements on real devices and the public Alpha. → [ROADMAP](docs/ROADMAP.md)

## For module and theme authors

- Themes and setups: [dotfile format (ADR 0004)](docs/adr/0004-dotfiles.md), [design tokens (ADR 0003)](docs/adr/0003-design-tokens.md).
- Tile modules: [HyprDroid SDK](https://github.com/PseudoEF/HyprDroid-SDK) (`hyp` CLI: create, validate, test, build, sign, preview), [Plugin API v2](docs/adr/0002-plugin-api-v2.md).
- Architecture and constraints: [technical description](docs/PROJECT.md), [build guide](docs/BUILD.md).

## License

HyprDroid Core is licensed under the [GNU GPL v3.0](LICENSE). Bundled third-party components keep their licenses (JetBrains Mono — SIL OFL 1.1, tomlj — Apache-2.0, ANTLR runtime — BSD-3, LuaJ — MIT; texts in `app/src/main/assets/licenses`).
