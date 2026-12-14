<p align="center"><img src="icon-192.png" width="96" alt="Reelsbox icon"></p>
<h1 align="center">Reelsbox</h1>
<p align="center">An offline, private short-video feed made from the videos already on your device.</p>

## Features
- Vertical feed with For you and Liked tabs, ranked on the device
- Android app that plays videos in place, without copying them
- Source labels for TikTok, Instagram, camera and more (best-effort detection)
- Three interfaces: Material 3 (with Material You), Nothing and Classic
- Library, backup and restore, in-app updates from GitHub Releases

## Install
**Android:** download `reelbox.apk` from [Releases](../../releases/latest).

**Web:** serve the repository root from any static host (for example Vercel), open it and choose *Install app*. Videos in the web version are copied into browser storage.

## Build
GitHub Actions builds and releases the APK on every push to `main`. Forks first run `sh setup-key.sh` to create a signing key, stored in repository secrets.

## Privacy
Videos never leave your device unless you share them. There is no account, analytics or tracking. The app connects to GitHub to check for updates.

## Credits
Made by **a2z (Vnerxy)** · [github.com/a2z05](https://github.com/a2z05)

Uses [Material Web](https://github.com/material-components/material-web), [Material Color Utilities](https://github.com/material-foundation/material-color-utilities), [Material Symbols](https://fonts.google.com/icons) and [Doto](https://fonts.google.com/specimen/Doto).
