# Cat Browser

Cat is an Android browser built with Jetpack Compose and Mozilla GeckoView. Each tab gets a separate private storage context. Open two tabs to use different accounts on the same site, then close them to end the sessions.

## What stays on the device

Cat saves search providers, shortcuts, language and appearance settings. It does not restore tabs or keep an app-level browsing history. Gecko maintains an internal profile and blocklists. Some cookies remain in the engine until the last private tab closes.

The address bar accepts HTTPS URLs, hostnames and search terms. Google handles searches by default. Change the provider in **Settings** before entering a query if you prefer another service. Sites can still see your IP address and fingerprint the browser. WebRTC and site permissions are disabled, which can break calls and other interactive features.

## Build

Use JDK 17, Android SDK Platform 37.2 and Platform-Tools. The minimum Android version is API 28. The [app build file](app/build.gradle.kts) pins the GeckoView version and defines the ABI splits.

```powershell
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
.\gradlew.bat :app:assembleDebug :app:test :app:lintDebug
```

Install the ARM64 debug build on a connected device. For the x86-64 emulator, replace `-d` with `-e` and use `app-x86_64-debug.apk`.

```powershell
$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
& $adb -d install -r .\app\build\outputs\apk\debug\app-arm64-v8a-debug.apk
& $adb -d shell am start -n dev.cat.browser/.MainActivity
```

For distribution, build `:app:assembleRelease` and sign the APK with your release key. Keep the same signing key for upgrades.

## Verification

- [Device tests and browser policies](docs/device-testing.md) cover transport, storage isolation and the dedicated audit build.
- [0.4 release notes](docs/cat-0.4.md) include screenshots, performance measurements and the GrapheneOS checklist.
- [Privacy audit](docs/privacy-audit.md) and [fingerprinting comparison](docs/eff-comparison.md) document test conditions and limitations.
