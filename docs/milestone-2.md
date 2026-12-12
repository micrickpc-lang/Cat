# Milestone 2 release and verification

Cat `0.2.0` uses the pinned GeckoView `162.0.20261204170453`. The installable `app-arm64-v8a-release-test.apk` is a non-debuggable release build signed with the local Android development key. The x86-64 build uses the same release configuration. Both APK signatures and 16 KiB ZIP alignment were verified.

## Browser and rendering behavior

- The top strip scrolls independently and keeps the selected tab in view. Tabs have stable identities, page titles, favicons, close controls, and a pinned New tab button. The rounded address bar has Back, Forward, Reload and Stop. The app follows Android’s light and dark setting and draws chrome edge to edge around the safe insets. [Android Compose insets](https://developer.android.com/develop/ui/compose/system/setup-e2e)
- A single GeckoView SurfaceView attaches to the selected GeckoSession. Previously opened tabs keep their documents and navigation state. GeckoView marks detached sessions inactive, and selection, insertion, and removal use interruptible Compose animations. Gecko can still discard a content process under memory pressure. Closing or recreating the activity discards all tabs. Sites cannot create browser windows. [GeckoSession visibility and lifetime](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoSession.html) · [GeckoView display attachment](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoView.html)
- Glass chrome combines a tinted underlay, curved highlights, and focus- and press-driven reflections. Android 13 and later can use one bounded AGSL blur/refraction pass on the chrome underlay. Android 12 can use a blur effect, and older or resource-constrained configurations use the native drawn treatment. Gecko web pixels stay on their SurfaceView. The effect requires no web screenshots or continuous animation. [Android AGSL](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl) · [Android SurfaceView](https://developer.android.com/reference/android/view/SurfaceView)
- After a successful load in the selected tab, Cat may request `/favicon.ico` from that page’s HTTPS origin. The Gecko request is anonymous and private, with redirects and caching disabled. Icons are decoded outside the UI thread, bounded in size, and held in memory. Sites with missing, redirected, or unsupported icons get a native globe. Cat does not consult third-party favicon services or fetch arbitrary icon URLs declared by pages. [Gecko fetch flags](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoWebExecutor.html)

## Privacy verification

The [controlled EFF comparison](eff-comparison.md) produced full blocking for both simulated tracker categories in all four runs across Milestones 1 and 1.5. The fingerprint remained nearly unique. Cat retains the existing browser policy in `0.2.0`, without EFF-specific behavior. Debug and release builds and lint passed. Six JVM tests passed, including URL policy and favicon-origin checks. The expanded emulator audit passed the live policy, Fission PID/UID, tracker classifier, private versus regular storage, first-party and cross-site partitioning, activity restart, and tab-lifecycle checks.

The release APK rejected typed HTTP, an HTTPS downgrade redirect, and an expired certificate. Release smoke tests also covered Back, Forward, Reload, Stop, and startup in light and dark modes. The emulator audit opened two private tabs at the same origin, verified distinct data, and checked a JavaScript marker on both tabs after switching through the native tab strip. Closing one tab removed its quota-managed origins and left the other tab's data intact. The closed tab’s one test cookie remained in Gecko’s in-memory private jar while another private tab was open. A replacement tab could not read it. Closing the last old tab removed the retired contexts’ cookies and quota origins. GeckoView’s targeted clear call omits `privateBrowsingId` when selecting the cookie jar. A later Mozilla engine update or API change is needed for immediate reclamation of those private cookies without clearing live tabs. [GeckoView context cleanup](https://github.com/mozilla-firefox/firefox/blob/FIREFOX_162_0_RELEASE/mobile/shared/modules/geckoview/GeckoViewStorageController.sys.mjs) · [Gecko cookie storage selection](https://github.com/mozilla-firefox/firefox/blob/FIREFOX_162_0_RELEASE/netwerk/cookie/CookieService.cpp)

## Release performance measurements

Measured on the Android 15 x86-64 emulator with the non-debuggable release APK, platform animations enabled, and 1080 × 2400 resolution. Before each `gfxinfo` sample the app had two loaded IANA example pages. The switch workload alternated between them 24 times. The strip workload opened four additional tabs and scrolled six times. The table uses Android’s current jank counter and frame-duration percentiles. These are app-window measurements. They do not give independent Gecko compositor timings. [Android jank detection](https://developer.android.com/studio/profile/jank-detection) · [Android render metrics](https://developer.android.com/topic/performance/vitals/render)

| Renderer and revision | Workload | Frames | Janky | p50 | p95 |
| --- | --- | ---: | ---: | ---: | ---: |
| SwiftShader, 60 Hz, initial | 24 switches | 107 | 52.3% | 44 ms | 69 ms |
| SwiftShader, 60 Hz, initial | Four opens and six scrolls | 179 | 46.9% | 44 ms | 65 ms |
| SwiftShader, 60 Hz, final | 24 switches | 96 | 62.5% | 48 ms | 81 ms |
| SwiftShader, 60 Hz, final | Four opens and six scrolls | 157 | 52.9% | 46 ms | 65 ms |
| Host GPU, 60 Hz, final | 24 switches | 116 | 15.5% | 20 ms | 36 ms |
| Host GPU, 60 Hz, final | Four opens and six scrolls | 222 | 4.1% | 18 ms | 26 ms |

The final renderer samples the native chrome gradient directly, avoiding an extra offscreen pass on Android 13 and later. It also leaves viewport activation to GeckoView and scopes loading-state recomposition. The SwiftShader sample did not demonstrate a frame-time improvement. Host rendering used an NVIDIA GeForce GTX 1660 SUPER. The emulator reported 60 Hz even when started with a 120 Hz request. Final main-process PSS after the strip workload was about 170 MiB under SwiftShader and 174 MiB with host graphics, excluding Gecko child processes. The measured p95 values exceeded the 16.7 ms budget. Physical 60, 90, and 120 Hz testing remains open. [Practical Compose performance measurement](https://developer.android.com/codelabs/jetpack-compose-performance)

## Physical GrapheneOS procedure

1. Connect the unlocked phone, authorize USB debugging for the workstation, and verify the serial. Install the signed ARM64 release from the same development signer used for earlier Cat builds. Allow Cat network access in the test profile.

   ```powershell
   $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
   $adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
   & $adb devices -l
   $serial = 'replace-with-adb-serial'
   & $adb -s $serial install -r '.\app\build\outputs\apk\release\app-arm64-v8a-release-test.apk'
   & $adb -s $serial shell am start -n dev.cat.browser/.MainActivity
   ```

2. Follow the [privacy audit setup](privacy-audit.md#reproduce-the-android-checks) with the ARM64 audit APK. Run `python .\tools\privacy_audit.py --serial $serial`. This uses a separate package for the Gecko debugger and regular control. Exercise the normal app with a valid HTTPS page, a typed HTTP URL, a redirect to HTTP, and a known invalid certificate.
3. Check light and dark modes, gesture insets, keyboard entry, and the tab strip in portrait and landscape. Open two pages and alternate between them, then open and close several additional tabs. Check the URL, page content, and navigation buttons after switching.
4. Repeat the release workload at each refresh rate the phone actually supports. Leave animations enabled. Reset `adb shell dumpsys gfxinfo dev.cat.browser reset` before each workload and collect `adb shell dumpsys gfxinfo dev.cat.browser framestats` afterward. Capture a Perfetto FrameTimeline trace to separate the app’s chrome, Gecko SurfaceView, and compositor work. Compare repeated runs at similar device temperature and power settings. [Android frame timing and release profiling](https://developer.android.com/topic/performance/vitals/render) · [GrapheneOS usage guide](https://grapheneos.org/usage)
