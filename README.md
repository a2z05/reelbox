<p align="center"><img src="icon-192.png" width="96" alt="Reelsbox icon"></p>
<h1 align="center">Reelsbox</h1>
<p align="center">An offline short-video feed for the videos already on your Android phone.</p>

## Features
- Native Kotlin and Jetpack Compose with Material 3 and Material You
- Eight designs: Material 3, Material 3 Expressive, Swiss Editorial, Fluent 2, Geist, Carbon, Cupertino and Noir
- App lock, background playback, duplicate and missing-video checks
- Tags (yours and AI), tag search, tag management, optional on-device AI (CLIP) for smart search
- Setup wizard, and import methods that keep videos where they are (phone library, linked folders, chosen files)
- Search, sorting, filters, collections and hidden videos
- Subtitles, resume, gesture and playback settings
- Share videos into Reelsbox from any app
- Vertical feed ranked on the device, with For you and Liked tabs
- Choose exactly which videos to add; files are played in place
- Backup and restore as a zip, saved or shared
- Data-budget downloads: set a limit like 100 MB and the app picks how many videos, quality and length fit, and never goes over
- A tag button on every design's feed for adding tags, and a separate search for tags or AI descriptions
- Liquid glass (blur and refraction over the playing video) for the nav bar, seek bar, feed buttons and volume panel, plus a frame preview while you drag the seek bar
- Six designs, each with its own icon set
- Find old downloads scans storage for TikTok and Instagram videos that Android never indexed, and adds them without copying
- Photos you already have become slide posts: pick photos for one post, or choose a folder (each folder, or photos named post_1, post_2, becomes a post)
- Updates ask first, show a progress bar in the style of your design, and wait for you to tap Install
- Paste TikTok or Instagram links to download them on a data budget with no login, including photo posts
- Tap a video in the library to play it there, then tag, hide, share or remove it; a re-sync button refreshes folders, music and the AI
- The AI learns from the videos you tag (nearest tagged videos vote, Wrong answers count against) and from what you like, to rank your feed
- Frosted liquid glass on more surfaces (top bar, sheets with window blur), light haptics and springy animations
- Settings is a menu with sub menus (Look, Motion and glass, Import, Playback, Gestures, Feed, Smart features, Privacy, About)
- The app asks before it downloads an update and before a data-budget download
- New videos in linked folders are picked up every time the app opens
- Photo posts from Instagram and TikTok stay together as one slide post, with a random song from a folder you choose (optionally matched to the photos by the on-device AI) and a button to change it
- Download on a data budget from Instagram (reels, saved, hashtag) and TikTok (for you, search), including photo posts
- Motion blur and bouncy scrolling, both on by default and adjustable
- Setup wizard covers look, motion and glass, and music
- Backups can include tags, AI feedback and the AI analysis
- Your tags teach the on-device AI, and backups can carry tags, AI feedback and the AI analysis
- In-app updates from GitHub Releases

## Install
Download `reelbox.apk` from [Releases](../../releases/latest). Android 10 or newer.

## Build
GitHub Actions builds and releases on each push to `main`. Forks first run `sh setup-key.sh`.

## Privacy
No tracking. Videos leave the phone only when you share them. The app contacts GitHub to check for updates. If you use the optional data-budget download, you log in to Instagram inside the app; the session stays in the app's own WebView storage and is never backed up or sent anywhere else.

## Credits
**a2z (Vnerxy)** · [github.com/a2z05](https://github.com/a2z05)

## AI features
Optional and off until you download the model (about 154 MB) in Settings. It uses OpenAI CLIP ViT-B/32 (MIT), the int8 ONNX export by Xenova, run with ONNX Runtime. Analysis happens on the phone and nothing is uploaded.
