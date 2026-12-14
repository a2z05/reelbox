# Reelbox

An offline short-video feed made from the videos on your own phone.

**[Open and install](https://YOUR-APP.vercel.app)** (replace with your Vercel address)

## Publish (private repo)
    gh auth login
    sh push.sh
Then on vercel.com: Add New > Project > import `reelbox` > Deploy.
Every later `git push` redeploys. In the app, tap Settings > Update app.

## Use
- Add: pick videos with the file picker. Web apps cannot scan the gallery themselves.
- Source labels come from metadata and file names. They are a best guess; tap the label to fix it.
- Share pack / Save pack / Back up: one `.reel` file. Open it with Add on another phone.
- Ranking runs on the phone, online or offline.

The repo is private, but the deployed site is reachable by anyone with the link. Your videos are never uploaded.
