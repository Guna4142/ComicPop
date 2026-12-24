#!/bin/sh
# Creates the android/ and ios/ folders and adds the settings the app needs.
set -e
cd "$(dirname "$0")"
flutter create --org com.comicpop --project-name comicpop --platforms=android,ios .

python3 - <<'PY'
import plistlib, re
plist = 'ios/Runner/Info.plist'
with open(plist, 'rb') as f:
    info = plistlib.load(f)
info['CFBundleDisplayName'] = 'ComicPop'
info['NSCameraUsageDescription'] = 'Take a picture to turn into a puzzle.'
info['NSPhotoLibraryUsageDescription'] = 'Choose a photo to turn into a puzzle.'
with open(plist, 'wb') as f:
    plistlib.dump(info, f)

# The file picker needs iOS 14 or newer
project = 'ios/Runner.xcodeproj/project.pbxproj'
text = open(project).read()
text = re.sub(r'IPHONEOS_DEPLOYMENT_TARGET = ([0-9.]+);',
              lambda m: 'IPHONEOS_DEPLOYMENT_TARGET = %s;' % max(float(m[1]), 14.0), text)
open(project, 'w').write(text)

manifest = 'android/app/src/main/AndroidManifest.xml'
text = open(manifest).read().replace('android:label="comicpop"', 'android:label="ComicPop"')
open(manifest, 'w').write(text)
PY

flutter pub get
echo "Done. Next: flutter test, then see README.md"
