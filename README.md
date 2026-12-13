# Vxfive

Android app (package `vxfive.iox`): search YouTube, send downloads to GitHub Actions.

## Setup
1. Upload this project to a GitHub repo (branch `main`). The "Build APK" action builds the app; get the APK from the run's Artifacts.
2. Create a GitHub token (fine-grained: Actions read/write on this repo).
3. In the app, tap Settings and enter the repo (owner/name) and token.
4. Tap a video - "Download via GitHub". Get the file from the run's Artifacts (kept 7 days).

## Note
Use only for your own videos or Creative Commons content. Downloading other videos breaks YouTube's Terms of Service, and YouTube may block GitHub's servers.
