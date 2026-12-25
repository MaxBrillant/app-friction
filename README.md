# Friction

Archives chosen apps after you leave them a set number of times (1–5 per app), using
Android's native app archiving. Reopening one means re-downloading it from its store.
Each app's setting can be changed once a day. Android 15+, no dependencies.

Android asks for confirmation before any normal app archives another, so Friction's
accessibility service presses Archive on the confirmations Friction itself triggers. It never
touches anything else.

## Build and install

```sh
JAVA_HOME=~/tools/jdk-25.0.4+7 ./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Then open Friction and allow it in Accessibility settings.
