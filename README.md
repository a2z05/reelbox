<p align="center"><img src="icon-192.png" width="96" alt="Reelsbox icon"></p>
<h1 align="center">Reelsbox</h1>
<p align="center">A private, offline short-video feed for the videos already on your Android phone.</p>

Reelsbox turns the videos sitting in your Camera, Movies, WhatsApp and Downloads folders into a
vertical feed you can actually swipe through — without uploading anything, creating an account, or
copying files you already have.

## Features

**Feed**
- Vertical swipe feed ranked on-device from your likes, watch time and tags
- For you and Liked tabs, plus collections and per-tag feeds
- Double-tap to like, hold an edge to fast-forward at 1.5×–3× with an on-screen speed badge
- Subtitles (.srt / .vtt), resume where you left off, variable playback speed
- Whole-video or fill-screen scaling, portrait or landscape locking

**Library**
- Grid or table browsing, search by name or tag
- Sort by newest, oldest, name, length, size, last played or most played
- Filters for liked, unwatched, untagged, short, long, hidden, duplicates and missing files
- Multi-select to hide, collect, share or remove
- Detects duplicates **and** files that no longer exist on the phone

**Tags and smart search**
- Add your own tags; the on-device AI suggests more
- Corrections teach the suggester: **Right** boosts a label, **Wrong** lowers it and retires it
  after three rejections, **Never** removes it across the library
- Rename, merge or delete tags across the whole library
- Manage tags shows how much feedback the AI has learned and lets you reset it

**Importing**
- Pick from your phone's gallery, link a folder, or choose individual files
- **Keep where they are** (nothing copied, instant, zero extra space) or
  **Copy into Reelsbox** (survives the original being deleted or moved)
- Share videos into Reelsbox from any app
- Linked folders pick up new videos automatically

**Privacy**
- Nothing leaves the phone. No accounts, no analytics, no network calls except update checks
- Optional fingerprint / screen-lock protection
- Hide previews in the recent-apps switcher

**Backup and restore**
- Everything to a single zip, saved to Downloads or shared like any other file
- Restore brings back videos, likes, history, tags, collections and settings

**Data budget**
- Tell it how much data you want to spend, how long each video should be and at what quality
- It works out how many fit — and trims the length instead of quietly going over
- Shows how many of your own videos fit in the same budget

**Setup and settings**
- The setup wizard is optional: **Skip** is always in the header, and Back on the first step leaves
  it too
- Every wizard choice lives in Settings — design, mode, colour, profile, import mode, linked
  folders, playback, gestures, feed and privacy
- Reopen the wizard any time from *Settings → Setup wizard* to see the whole flow again
- An add button sits on screen in every design: a floating button in nine of them, the centre plus
  in TikTok style and a circle in the Nothing dock
- Profile name is saved when you leave the field, not on every keystroke

## Designs

Ten complete interfaces, picked from a two-column card grid with live mini previews in Settings or
the setup wizard:

| Design | Character |
| --- | --- |
| **Material 3** | Google's system — dynamic color, tonal cards, bottom navigation, floating add button |
| **Material 3 Expressive** | Bolder shapes, emphasized type, floating toolbar, wavy progress, round add button |
| **TikTok style** | Black stage, text tabs with a centre plus, underlined tabs, caption over the video |
| **Instagram style** | Icon-only bar with active dots, Reels title with dropdown, hairline grids |
| **Fluent 2** | Microsoft's system — tonal tab bar with pill indicator, bordered cards, list browsing |
| **Geist** | Developer minimal — monochrome, hairline borders, monospace labels and data |
| **Carbon** | IBM's system — dark header tabs, square corners, mono labels, clear data hierarchy |
| **Cupertino** | Calm and rounded — floating pill tab bar, circular add button |
| **Noir** | Deep charcoal, grayscale, hairline details, icon-only bar with active dot |
| **Nothing** | Pure black and white, dot-matrix type, dotted background, round dock with add circle |

Each design has its own navigation shell, shapes, typography, colour roles and feed treatment.
Switching keeps your feed position and library state. The feed action rail and seek bar lift out of
the way of the add button, and the library and settings lists leave room at the bottom for it.

## Install

Download `reelbox-6.N.apk` from [Releases](../../releases/latest). Requires Android 10 (API 29) or newer.

## Build

GitHub Actions builds and publishes on every push to `main`. Forks need to run `sh setup-key.sh`
once to create their own signing key.

```sh
gradle -p android testDebugUnitTest   # unit tests
gradle -p android assembleDebug       # debug APK
```

Requires JDK 17, Android SDK platform 37.1 and Gradle 9.6.0.

## AI

Optional and **off until you download the model** (about 154 MB) in *Settings → Smart features*.

It uses OpenAI CLIP ViT-B/32 (MIT licence) via the int8 ONNX export by Xenova, run with ONNX
Runtime. Analysis happens entirely on the phone — nothing is uploaded, and you can delete the model
at any time without losing your tags.

Suggestions are weighted by your feedback, stored on-device as counts per tag:

- **Right** adds the tag to the video and gives the label a small boost
- **Wrong** denies the label on that video and gives it a penalty
- **Never** denies it everywhere, removes it from existing videos and blocks future suggestions
- Three Wrongs retire a label without blocking it for good

*Manage tags* shows the totals and can reset the learned weights.

## Architecture

```
android/app/src/main/java/app/reelbox/
  MainActivity.kt   entry point, theming, lock screen, import and backup sheets
  Feed.kt           vertical pager, player, gestures, overlays
  Library.kt        search, filters, sorting, selection
  Settings.kt       settings rows and dialogs
  Shell.kt          navigation shells, add button, mini previews and design picker
  Design.kt         the ten design presets and colour roles
  Data.kt           store, video model, import, scan, ranking, backup
  Budget.kt         data-budget arithmetic (pure, unit tested)
  Learn.kt          AI feedback weights for tag suggestions (pure, unit tested)
  Smart.kt          on-device CLIP indexing and smart search
  Tags.kt           tag editing, renaming, merging
  Polish.kt         launch splash and thumbnail skeleton
  Guard.kt          crash and stalled-start reporting, reset look
  ProblemActivity.kt plain-Android problem screen, in its own process
  Fun.kt            empty-state lines and the search easter egg
  Wizard.kt         first-run setup
  Update.kt         GitHub Releases update check
  KeepAlive.kt      background playback service
```

## When something goes wrong

The app never leaves you on a black screen. An uncaught error or a start that never reaches its first
frame opens a plain **problem screen** instead, with the details, a *Copy details* button, *Restart*
and *Reset look and start*. The look reset clears only the theme, mode, text size and lock settings —
videos, likes, tags and collections are untouched. If the phone killed the app before that screen
could appear, the next launch offers the same report.

The models behind smart tags now load a couple of seconds after the first frame, so a large AI model
can no longer fight the interface for memory or CPU while the app is starting.

## Privacy

No accounts. No tracking. No telemetry. Videos are read in place from your phone and leave it only
when you explicitly share them. The app contacts GitHub solely to check for updates.

## Credits

**a2z (Vnerxy)** · [github.com/a2z05](https://github.com/a2z05)
