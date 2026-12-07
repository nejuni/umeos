<p align="center">
  <img src="icon.png" alt="umeos" width="120">
</p>

<h1 align="center">umeos</h1>

<p align="center">A simple Android note app for Memos. Use it with your own server or fully offline.</p>

---

## About

umeos is a lightweight note-taking app for Android built around [Memos](https://github.com/usememos/memos). Connect it to your Memos server to sync your notes, or skip the server and keep everything on your phone.

The design is glass-style, with a dark OLED theme by default, a light theme, and 19 more color palettes.

## Screenshots

<p align="center">
  <img src="screenshots/notes.jpg" width="30%" alt="Notes list">
  <img src="screenshots/editor.jpg" width="30%" alt="Editor">
  <img src="screenshots/sidebar.jpg" width="30%" alt="Sidebar">
</p>
<p align="center">
  <img src="screenshots/themes.jpg" width="30%" alt="Themes">
  <img src="screenshots/appearance.jpg" width="30%" alt="Appearance settings">
  <img src="screenshots/settings.jpg" width="30%" alt="Settings">
</p>

## Features

- Markdown editor with live preview, toolbar, code highlighting, tables, math and checklists
- Works with a Memos server or completely offline
- Offline edits sync back when your server returns, with conflict handling
- Tags, search, pinning, and a calendar filter
- Attachments with built-in image, video, audio and PDF viewers
- Spaces, comments, reactions and share links (server mode)
- Sign in with a token, username and password, or SSO
- Credentials stored in Android encrypted storage
- Export local notes as a `.zip` of Markdown files

## Requirements

- Android 8.0 (API 26) or newer

## Getting started

**With a Memos server**

1. Open the app and enter your server address.
2. Sign in with a personal access token, username and password, or SSO.

| Server location | Address |
| --- | --- |
| Same phone (Termux) | `http://localhost:5230/` |
| Android emulator | `http://10.0.2.2:5230` |
| Another computer or VPS | Your `https://...` URL or local IP |

**Offline**

Tap **Use offline on this device** on the sign-in screen. Notes stay on your phone, so export backups from Settings now and then.

## Good to know

- Notes under 9 KiB are saved to your server. Larger notes stay local only.
- Uninstalling the app deletes local notes, so keep an export.

## Build

You need JDK 17+ and Android SDK Platform 36.

```sh
./gradlew :app:assembleRelease
```

You can also push to GitHub and download the APKs from the Actions tab.

## License

GPL-3.0. See [LICENSE](LICENSE).

