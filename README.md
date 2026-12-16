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
- In-app updates from GitHub Releases

## Install
Download `reelbox.apk` from [Releases](../../releases/latest). Android 10 or newer.

## Build
GitHub Actions builds and releases on each push to `main`. Forks first run `sh setup-key.sh`.

## Privacy
No accounts or tracking. Videos leave the phone only when you share them. The app contacts GitHub to check for updates.

## Credits
**a2z (Vnerxy)** · [github.com/a2z05](https://github.com/a2z05)

## AI features
Optional and off until you download the model (about 154 MB) in Settings. It uses OpenAI CLIP ViT-B/32 (MIT), the int8 ONNX export by Xenova, run with ONNX Runtime. Analysis happens on the phone and nothing is uploaded.
