# ScriptHub · Userscript enhancements for Android browsers

[![Android CI](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml/badge.svg?branch=master)](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml)
![LSPosed](https://img.shields.io/badge/Hook-LSPosed-blue)

An LSPosed module that brings userscript support to Android browsers, built on [ChromeXt](https://github.com/JingMatrix/ChromeXt). It covers the Quark UC/U4 kernel and Chromium-based browsers, and ships a standalone script manager app.

**The LSP build now uses the modern libxposed API 102 and needs a framework that supports API 102 (Android 8.0+). The app needs no root permission; root is only used for the optional enhanced log read. Old API 82 frameworks no longer work with this build. The standalone Zygisk build lives on the `zygisk-standalone` branch.**

[Download the release APK](https://github.com/YJ-Lazy/ChromeXt_all/releases/latest) · [CI builds](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml) · [Issues](https://github.com/YJ-Lazy/ChromeXt_all/issues) · [Upstream English docs](README.upstream.md)

## What's new in v4.2

Build 38 adds **Custom** sources to the Repository tab: store several sources, query one at a time, and opt each one into the combined search.

Build 37 replaces the bottom-bar refresh action with **Repository**: online search, per-source filters, paging and preview-before-import. Tap the ScriptHub title in the script list to refresh the local policy.

Build 36 redesigns the script, browser and log screens as iOS-style grouped lists with system dark mode. Filter scripts by enabled state; tap a row to expand browser assignment and source actions. The slider icon in the header configures the swipe gestures; tapping ScriptHub shows the shared-policy status.

Build 35 trims the Quark adapter down to userscripts and logs. Page navigation, network settings and downloads are left to the browser or other modules. The bottom bar has **Refresh** again, and **Logs** shows matched script counts, injection results and console errors. Force-stop and reopen Quark after updating.

- Fixed module asset loading and GM.js / Local initialization that blocked userscripts.
- Fixed cross-process policy sync; per-browser enable state is preserved.
- Hardened Chrome menu asset loading with a fallback path.
- Tightened Quark UC/U4 injection timing to reduce missed and duplicate runs.
- Added Eruda initialization diagnostics and web script manager handshake logs.
- Keeps the new UI, bulk import/export and the standalone module log.

Built on the 4.1.3 fixes; on-device people report scripts working. Other browsers, the full GM API, Eruda and the web script manager still need more testing.

This release is signed with the debug key. Back up your scripts before an over-the-top install; a different signature may block it. Force-stop the target browser after updating.

## Features

- Install, match and run userscripts with ChromeXt's GM API.
- Quark-specific floating menu, native script manager and JavaScript debugging entry.
- Chromium menu integration and Eruda web debugging (kernel dependent).
- View, search and inspect scripts and their source in the app; assign and toggle them per browser.
- Import by script URL in the app: Greasy Fork, ScriptCat, GitHub; a normal website jumps to a matching-script search.
- Cross-browser source sync, with GM data kept separately per browser.
- Automatic browser discovery with kernel-based adapter selection.
- Standalone module log plus optional root-enhanced diagnostics; copy, share and delete local logs.
- Native UI with system dark mode.

## Browser compatibility

| Browser | Status |
| --- | --- |
| Quark 10.15.0.1125 | Basic injection, script install and menu verified on Android 16 |
| Chrome 158.0.8127.92 | Module, script install, policy sync and standalone log verified on Android 16 |
| Brave, Kiwi, Vivaldi, … | Inherit the Chromium adapter; versions untested |
| Edge, Samsung Internet, … | Chromium dynamic adapter attempted |
| Via, … | Generic WebView adapter attempted |
| Mi Browser, 360 Browser | Existing dedicated adapter paths |
| UC, QQ Browser | Untested |
| Firefox | No Gecko adapter |

Versions are not pinned. An open scope does not mean every browser works; actual behaviour depends on the version and kernel. The device checks above do not cover the full GM API, every script, or every debugging feature.

## Install and use

1. Install and enable LSPosed on the device.
2. Get the APK from [Releases](https://github.com/YJ-Lazy/ChromeXt_all/releases/latest), or take a CI artifact from the [Android build](https://github.com/YJ-Lazy/ChromeXt_all/actions/workflows/android.yml) (GitHub login may be required). Unsigned APKs must be signed first.
3. Install the module, enable it in LSPosed and tick the browsers you need.
4. Force-stop the target browser, then open it again.
5. Install userscripts from the browser menu or the Quark floating entry.
6. Open the ScriptHub app to manage scripts and browser assignments, then reload the page to apply changes.

Do not enable the module for the system or System UI. Non-root frameworks and embedded-APK approaches are not supported.

## Online repository

Open **Repository** to browse popular entries; type a keyword and tap the search icon or the keyboard search key. The combined search sends the keyword to Greasy Fork, ScriptCat, OpenUserJS, GitHub and GitLab. Swipe the source bar to query one source; Sleazy Fork is only queried when selected. Local script searches are never sent anywhere.

- Tap an entry for its original page, or use **Preview import** to inspect source, match rules and permissions before anything is saved.
- GitHub and GitLab queries look for public projects tagged `userscript`. **View scripts** lists `.user.js` files on the default branch. GitLab reads the first 500 tree entries; for large repositories or untagged projects use **Site directory**.
- Results depend on each site's indexing, rate limits and markup. Tap the failure hint to see sources and retry. **Site directory** also links other GitHub topics, Gist, Userscript.Zone and mobile script collections.

### Custom sources

In **Repository → Custom**, enter a name and an HTTPS address. The source opens once saved; long-press its chip to edit or delete it. Deleting a source keeps scripts you already imported. Sources stay on the device and are excluded from the combined search by default.

- Works with public GitHub / GitLab project pages (e.g. `https://github.com/examplecode/useful-user-scripts`), a single `.user.js` link, a static page listing such links, or a JSON list. Project pages list userscripts from the default branch.
- Static lists are filtered locally by name and description. Search endpoints accept templates such as `https://example.org/scripts?q={q}&page={page}`: `{q}` is the URL-encoded keyword and `{page}` starts at 1. Sources without a page placeholder only query page 1. Never put a password or key in the address.
- JSON may be a bare array or an array under `scripts`, `items`, `results` or `data`. Each entry is a link string or an object like the one below; relative links resolve against the list URL. Check the download address, source and permissions before importing.

```json
[
  {"name": "Reader helper", "description": "Reading mode", "url": "./reader.user.js"}
]
```

## Importing scripts in the app

Tap **+** in the script header and choose **From URL**, then paste an HTTPS script link or a script detail page; inspect metadata, permissions and source, then confirm and assign browsers. A normal website opens a Greasy Fork search for matching scripts. Downloads are capped at 5 MiB. Importing a script with the same identity offers an update.

## Backup and restore

Tap the up-arrow in the header to export scripts; multi-select and select-all are supported. A single script exports as `.user.js`, several as a ScriptHub JSON backup. Import accepts URLs and multiple local files; duplicates and invalid scripts are skipped and imported scripts start disabled. Backups contain source only — no GM data and no browser assignments. One backup is capped at 16 MiB, one imported script at 5 MiB.

## Cross-browser script management

Install a script in browser A and load a page so it syncs to the app. In the app, select that script, assign it to browser B and enable it. Browser B imports and runs matching scripts on its next injection.

Sync is basic for now: about 5 MiB per source transfer, toggles apply on the next injection, and source-version conflicts, unified edit/delete and browser-menu state sync are still open.

## Logs and compatibility feedback

Open **Logs** in the app:

| Action | Behaviour |
| --- | --- |
| Refresh | Reads the module's own log; no root needed |
| Root read | Optional; merges the module log, Logcat and raw LSPosed log; needs root |
| Copy compatibility log | Copies device version, module version and the visible log |
| Share log | Shares the current diagnostics |
| Delete | Deletes the module's own log file; system and LSPosed logs stay |

Standalone logging is confirmed working on Chrome hardware; full regression after denying root and the root-enhanced read still need confirmation. If the standalone log is empty, check the scope, restart the browser, and fall back to root read or an export from the LSPosed manager.

When filing an [issue](https://github.com/YJ-Lazy/ChromeXt_all/issues), include browser name and version, Android and LSPosed versions, reproduction steps and the compatibility log. Strip sensitive URLs and personal data before sharing.

## Development

Use JDK 21:

```bash
./gradlew app:testDebugUnitTest app:assembleDebug
./gradlew app:assembleRelease
```

On Windows use `gradlew.bat`. [GitHub Actions](https://github.com/YJ-Lazy/ChromeXt_all/actions) is the reference for builds and artifacts. The release workflow `Release APK` builds a signed release APK and attaches it to a GitHub release when a `v*` tag is pushed; any other run keeps it as a workflow artifact.

The script engine is still ChromeXt; the Violentmonkey upstream build is migration research, not a finished Android runtime port.

## Credits

- [ChromeXt](https://github.com/JingMatrix/ChromeXt)
- [Violentmonkey](https://github.com/violentmonkey/violentmonkey)
- [Eruda](https://github.com/liriliri/eruda)
- [LSPosed](https://github.com/LSPosed/LSPosed)

[Project license](LICENSE) · [Violentmonkey MIT license](third_party/violentmonkey/LICENSE) · [Original README](README.upstream.md)

Installation and compatibility notes in the upstream docs are not support commitments for this project.

## Quark CX floating entry

- Tap to open script manager, install the current script, developer console, JavaScript execution test and web script manager.
- Long-press until it vibrates (system haptics on) and keep holding to drag; releasing saves the position.
- Moves freely in both axes, clamped to the visible window; the position is scaled back after rotation or a tab switch.

### Google Chrome floating entry and settings

Stable / Beta / Dev / Canary show the CX floating entry on the main browser activity: long-press to drag, tap for the menu; it closes when you leave the browser page. Chrome settings → Developer options keeps the native page with no extension widgets injected; the CX floating menu and the supported Chrome overflow menu open the separate ChromeXt settings. That dialog can turn the floating entry on or off, reset its position, and manage script storage, console and bookmarks; native tracing and disabling developer options stay with Chrome. If Developer options is missing, tap the version number repeatedly under About Chrome. The native menu is kept; when the current tab cannot be resolved reliably no page script runs — use the native menu.

Quark and Google Chrome share the floating entry, which uses the ScriptHub launcher icon and falls back to a CX text button if the icon cannot be read; long-press dragging and position memory are unchanged.

### Chrome developer-options flash fix

Chrome's DeveloperSettings fragment lifecycle and WindowInsets are no longer hooked, and the extension gesture overlay is disabled to isolate the conflict. Extension settings are reached from the floating menu or the supported Chrome overflow menu; the icon, dragging and position memory are unchanged. No browser data needs clearing.
