# ComicPop

Turn a photo into a comic puzzle and send it to a friend as an encrypted file. Works offline.

## Get the APK from GitHub
1. Create a new repository on GitHub.
2. Upload everything in this folder, including the hidden `.github` folder.
   With git:

       git init
       git add .
       git commit -m "First version"
       git branch -M main
       git remote add origin https://github.com/YOUR_NAME/YOUR_REPO.git
       git push -u origin main

   Unzip first; do not upload the zip itself. If you upload in the browser, check that
   `.github/workflows/build-apk.yml` is there. If it is missing, use **Add file > Create new file**,
   type that full path as the name and paste the file's contents.
3. Open the **Actions** tab and wait for **Build APK** to finish.
4. Open that run, download **ComicPop-apk** under Artifacts and unzip it.
5. Copy `app-debug.apk` to your phone and install it (allow "Install unknown apps").

This is a test (debug) build. Before installing a newer build, uninstall the old one,
because each GitHub build is signed with a different temporary key.
It cannot be uploaded to Google Play; that needs a signed release build.

Needs Android 9 or newer.

## Test checklist
- [ ] Upload a photo and take a picture
- [ ] Compare Comic and Original
- [ ] Solve a 3x3 and see the message
- [ ] Send a puzzle on WhatsApp, then import it on another phone
- [ ] Repeat with a password, and try a wrong one
- [ ] Press Back on each screen
