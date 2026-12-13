# Cat Browser

Cat is an Android browser with native Compose tabs and GeckoView `162.0.20261204170453`. Each private tab has its own site storage. Enter an HTTPS address, hostname, or search query. Cat opens a local new-tab page and uses Google for searches by default. You can select another provider, add a custom HTTPS search template, change the theme, and clear site data in **Browser menu → Settings**. Sites can still see your public IP address, correlate sign-ins, and collect fingerprinting signals.

[Cat 0.4.0 verification, screenshots, and GrapheneOS procedure](docs/cat-0.4.md) · [Cat 0.3.0](docs/cat-0.3.md) · [Privacy audit](docs/privacy-audit.md) · [EFF comparison](docs/eff-comparison.md)

In **Settings → Appearance**, choose a browser theme, a separate website color preference, and English or Russian for the interface. In **Settings → Performance**, switch between Liquid Glass and solid surfaces. The new-tab shortcuts are local and optional. Press and hold a shortcut to remove it.

## Build and run on Windows

Use JDK 17, Android SDK Platform 37.2, and Android SDK Platform-Tools. The build targets API 36 and packages ARM64 for GrapheneOS devices and x86-64 for emulators. The minimum Android version is API 28.

```powershell
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
.\gradlew.bat :app:assembleDebug :app:test :app:lintDebug

$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
& $adb devices -l
& $adb -d install -r .\app\build\outputs\apk\debug\app-arm64-v8a-debug.apk
& $adb -d shell am start -n dev.cat.browser/.MainActivity
```

Use `-s <serial>` in place of `-d` if more than one device is connected. For an x86-64 emulator, install `app-x86_64-debug.apk` from the same directory. On GrapheneOS, authorize USB debugging while the phone is unlocked and allow Cat network access for the browsing checks. [GrapheneOS usage guide](https://grapheneos.org/usage)

The local release test APKs use the development signing key. Build fresh unsigned release APKs with `.\gradlew.bat :app:assembleRelease` and use your release signing key for distribution. Keep the signer consistent for in-place upgrades. [Android app signing](https://developer.android.com/studio/publish/app-signing)

Run the device privacy suite with the two audit APKs installed on the same test device. The audit package is separate from the installable browser and runs the test-only Gecko debugger.

```powershell
.\gradlew.bat :app:assemblePrivacyAudit :app:assemblePrivacyAuditAndroidTest :app:test :app:lintRelease :app:lintPrivacyAudit
& $adb -s emulator-5580 install -r .\app\build\outputs\apk\privacyAudit\app-x86_64-privacyAudit.apk
& $adb -s emulator-5580 install -r .\app\build\outputs\apk\androidTest\privacyAudit\app-privacyAudit-androidTest.apk
python .\tools\privacy_audit.py --serial emulator-5580
```

## Privacy and security defaults

| Area | Policy and tradeoff |
| --- | --- |
| Web process isolation | Gecko Fission starts with the isolate-everything strategy and Android isolated content services. Cross-site content can use more processes and RAM. |
| Tracking and cookies | Strict Gecko tracker lists, social and email tracker blocking, recognized tracking query parameter stripping, and bounce-tracker protection. Gecko partitions other third-party storage by top-level site. Cat disables automatic Storage Access API grants and the enabled opener and navigation heuristics. Tracking lists have gaps. Embedded sign-in and payment flows may break. |
| Transport | The address bar rejects explicit HTTP, and Gecko applies HTTPS-Only to web requests. The bundled preferences disable Gecko's HTTP probe used to detect unreachable HTTPS sites. Gecko's Local Network Access checks and denied site permissions also cover ordinary web requests to loopback, which Gecko's HTTPS upgrader exempts. Native error messages provide no HTTP or TLS certificate override. HTTP-only sites, some LAN services and captive portal sign-in may be unavailable. |
| DNS and fingerprinting | Gecko uses Android's resolver and respects the device's network and Private DNS configuration. Global Privacy Control and Gecko's private-mode fingerprinting protection are enabled. Disabling WebRTC prevents peer-connection discovery and breaks browser-based calls that depend on WebRTC. |
| Storage and permissions | Each tab uses a fresh private storage context. Closing a tab clears its quota-managed storage. Gecko reclaims any remaining cookies from that tab after the last private tab closes. Cat stores no app-level history, address drafts, downloads, or restored sessions. Android backups, app-window screenshots, content capture, and autofill are disabled. Site permission requests are denied. Gecko retains an app-private profile, classification lists, and operational files. |
| Browser services | Gecko Safe Browsing stays enabled with real-time lookups disabled. Gecko can contact network services for blocklist updates and certificate validation. Cat opts out of engine health and usage uploads and disables web push, notifications and the network region lookup. |
| Searches and sharing | Search providers receive submitted queries and may collect information under their own privacy policies. Cat stores provider configuration and appearance preferences locally in DataStore. Copy marks the URL sensitive for Android's clipboard preview. Share passes the URL to Android's share sheet on request. |

Sources for the engine controls include [GeckoView runtime settings](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoRuntimeSettings.html), [GeckoView content blocking](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/ContentBlocking.Settings.html), and the [pinned Gecko security preferences](https://github.com/mozilla-firefox/firefox/blob/FIREFOX_162_0_RELEASE/modules/libpref/init/StaticPrefList.yaml). Review the packaged preferences and rerun the device checks when updating GeckoView.

## Device verification

1. Load a known HTTPS site and follow two links. Check that the address follows the page and Back returns to the previous page. Try an explicit `http://` address, an HTTPS link that redirects to HTTP, and a site with an invalid certificate. Expect HTTP to be rejected or upgraded to HTTPS, and certificate failures to stop the load. For transport assurance, check an instrumented endpoint or packet capture for cleartext web requests.
2. Set a first-party test cookie or local storage value using a test page you control. Confirm it is available during the session. Close and reopen Cat, check for a blank address bar, and revisit the page to confirm the value is gone. Check permissions with a page that asks for camera, microphone or location.
3. Use a page with a cross-site HTTPS iframe to check that Gecko assigns the two sites different content processes. Inspect the Gecko process assignments in an instrumented debug build. Android `ps` can show isolated child UIDs, but cannot associate a tab or iframe with a site.
4. On BrowserLeaks, run WebRTC, Do Not Track, DNS, Canvas and WebGL checks. Expect WebRTC to be unavailable and GPC enabled. DNS should match the device or VPN configuration. Record remaining fingerprinting surfaces and omit IP addresses and raw fingerprints from shared results. [BrowserLeaks](https://browserleaks.com/)
5. On EFF Cover Your Tracks, tap **Test Your Browser** and record the tracking-ad, invisible-tracker and fingerprinting results against the same device's baseline browser. Results are specific to the environment, test cohort and blocklists. [EFF Cover Your Tracks](https://coveryourtracks.eff.org/) · [Test methodology](https://coveryourtracks.eff.org/about)

### Milestone 1 results on 12 December 2026

- The Windows build, four URL-policy unit tests and Android lint passed. Both debug APKs passed the 16 KiB ZIP alignment check.
- The Android 15 x86-64 emulator rendered HTTPS pages and rejected a typed HTTP URL, an HTTPS-to-HTTP redirect, and a site with an expired certificate. Starting a fresh activity after clearing the task showed a blank address bar. Android reported Gecko content processes with isolated UIDs.
- BrowserLeaks reported `RTCPeerConnection` and `RTCDataChannel` unavailable. It detected `Sec-GPC: 1` and `navigator.globalPrivacyControl` set to `true`. [BrowserLeaks](https://browserleaks.com/)
- EFF reported that the tested tracking ads and invisible trackers were blocked. It rated the fingerprint unique or nearly unique across the emulator runs. [EFF Cover Your Tracks](https://coveryourtracks.eff.org/)
- The first milestone left GrapheneOS hardware and the per-site process and storage tests open. The [Milestone 1.5 report](docs/privacy-audit.md) records the follow-up emulator verification.

## Later milestones

3. Add Rust through JNI for privacy settings and data handling. Review the data model, JNI ownership and failure behavior before creating persistent stores.
