# ComicPop (Flutter)

One source for iPhone and Android.

## Run on your iPhone (free, from a Mac)
1. Install **Xcode** from the Mac App Store and open it once.
2. Install **Flutter**: https://docs.flutter.dev/get-started (version 3.38.1 or newer).
   Run `flutter doctor` and follow what it asks (it may ask for CocoaPods).
3. Unzip this project. In Terminal:

       cd path/to/comicpop_flutter
       sh setup.sh
       flutter test
       open ios/Runner.xcworkspace

4. In Xcode: **Settings > Accounts**, add your Apple ID. Then select **Runner >
   Signing & Capabilities** and choose your **Personal Team**. If it says the bundle
   identifier is not available, change it to something unique.
5. Connect the iPhone with a cable and tap **Trust**. On the iPhone turn on
   **Settings > Privacy & Security > Developer Mode**.
6. In Terminal: `flutter run --release`
7. If iPhone blocks the app: **Settings > General > VPN & Device Management**, trust your ID.

With a free Apple ID the app stops opening after 7 days. Run step 6 again.

## Android APK
    flutter build apk --debug
The file is `build/app/outputs/flutter-apk/app-debug.apk`.
Or push this folder to GitHub and download it from the **Actions** tab.

## Importing a puzzle
Use **Import friend's puzzle**. On iPhone, first save the file from WhatsApp:
open it, tap Share, then **Save to Files**.
