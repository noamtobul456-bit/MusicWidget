# Music Widget

An Android home-screen widget that shows what's playing (Prism, YouTube Music, Spotify, anything that
shows a media notification).

- **Background:** the current song's cover art, blurred and darkened. Changes the moment the song changes.
- **Small (like 2x2 or 1x2):** song name, artist, play/pause.
- **Big (4x2 and up):** adds previous/next and synced lyrics (previous line dim, current line big and bold,
  next line dim). Lyrics come from LRCLIB (free, no account).
- **Tap the widget:** opens the app that's playing (Prism for Prism, Spotify for Spotify, ...).
- **Nothing playing:** a frosted-glass "Nothing playing" card.

## Build the APK with GitHub

1. Create a new **private** repo on GitHub.
2. Upload everything in this folder, including the hidden `.github` folder (easiest with `git`:
   `git init && git add . && git commit -m init && git branch -M main && git remote add origin <your-repo-url> && git push -u origin main`).
   If you upload through the website and `.github` doesn't come along, create the file
   `.github/workflows/build.yml` on GitHub (Add file > Create new file) and paste in the contents of
   `build-workflow.yml` from this folder.
3. Open the repo's **Actions** tab. The "Build APK" run starts on its own (or press **Run workflow**).
4. When it's green, open the run and download the **MusicWidget-APK** artifact (a zip containing `app-debug.apk`).
5. Copy the APK to your phone and install it.

## First run on the phone

1. Open **Music Widget** once. Turn on notification access with the button.
2. If the toggle is greyed out: App info > ⋮ menu > **Allow restricted settings**, then try again
   (Android blocks this for sideloaded apps until you allow it).
3. Long-press the home screen > Widgets > Music Widget. Drag it out, play something.

## If the build fails

Open the failed run, copy the red error lines, and send them back. It's usually a one-line fix.
