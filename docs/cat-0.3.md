# Cat Browser 0.3.0

Cat uses Jetpack Compose and GeckoView `162.0.20261204170453`. The app opens a local new-tab page, keeps the tab strip at the top, and preserves live Gecko documents when selecting another tab, switching themes, or opening Settings. A long press opens tab actions. A confirmed **Close all tabs** ends the private session and opens one blank tab.

Verification ran on 13 December 2026 on a Windows host and an Android 15 x86-64 emulator.

## Install

The ARM64 and x86-64 release test APKs in `app/build/outputs/apk/release` are signed with the local Android development key. Release manifests are non-debuggable and exclude the audit activity and instrumentation. The app supports Android API 28 and later. Both APKs passed signature and 16 KiB ZIP alignment checks. Their packaged native libraries use 16 KiB ELF load segment alignment. [Android app signing](https://developer.android.com/studio/publish/app-signing) · [Android page sizes](https://developer.android.com/guide/practices/page-sizes)

| Target | APK | SHA-256 |
| --- | --- | --- |
| Pixel or other ARM64 device | `app-arm64-v8a-release-test.apk` (223 MiB) | `54cc486af1b5ef1378eb13e92a60ac052283d65514efe94cd007f3d4d29c62c3` |
| x86-64 Android emulator | `app-x86_64-release-test.apk` (242 MiB) | `745351b1f8975eea978a96a6430ca4a5765c8488d40d48b6b3dbec2c6c274e58` |

Use the [Windows build instructions](../README.md#build-and-run-on-windows) to create debug, release, and audit APKs.

## Screenshots

The audit APK renders the production Compose components with fixed synthetic titles, addresses, and preferences. Its showcase activity opens no Gecko runtime. Capturing these examples leaves Android's screenshot and app preview protection in place on the browsing window. [Android secure windows](https://developer.android.com/security/fraud-prevention/activities#flag_secure)

| Light | Dark | Landscape |
| --- | --- | --- |
| [Light new tab](screenshots/new-tab-light.png) | [Dark new tab](screenshots/new-tab-dark.png) | [Multiple tabs](screenshots/tabs-landscape.png) |
| [Search engine settings](screenshots/search-engines.png) | [Privacy and security settings](screenshots/privacy-settings.png) | [Browser menu](screenshots/browser-menu.png) |

Regenerate the screenshots by installing the audit APK and running `python tools/capture_showcase.py --serial <emulator-serial>` from the repository root.

## Privacy verification

Debug, release, and audit APK assembly passed. All 11 JVM tests passed, including URL versus query parsing, HTTPS enforcement, engine selection and custom template validation. Lint passed for all three variants with warnings. The device instrumentation checks Android window protections and reopens its test-only DataStore to verify that preferences survive reopening and custom engines can be edited, removed, and reset.

| Area | Behavior and verification |
| --- | --- |
| Strict tracker blocking and fingerprinting | The device audit reads 22 live Gecko preferences, confirms the strict content list, and checks classification of Mozilla's synthetic tracker. It checks GPC, Mozilla Android CPU and touch buckets, and the absence of the WebRTC, web push, and Notification APIs. The earlier paired EFF comparison found both simulated tracker classes blocked and fingerprinting nearly unique. [EFF comparison](eff-comparison.md) · [Mozilla tracking lists](https://firefox-source-docs.mozilla.org/toolkit/components/antitracking/anti-tracking/tracking-lists/index.html) |
| Fission and transport | The audit observes cross-site documents in separate content processes with separate Android isolated UIDs. Cat retains HTTPS-Only and Gecko certificate validation. The native lock requires Gecko to report a secure connection with no certificate exception or loaded mixed content and matches the current origin. [GeckoView connection state](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoSession.ProgressDelegate.SecurityInformation.html) |
| Cookies and site storage | The device audit exercises cookie, localStorage and IndexedDB isolation across top-level partitions, simultaneous private tabs, and a regular control. Closing one tab clears its quota-managed storage. Retired private cookies can remain in Gecko memory until the last private tab closes. A fresh tab uses a new context and cannot read them during that interval. Closing the final tab removes the retired cookies and quota-managed data. [Mozilla storage context API](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/GeckoSessionSettings.Builder.html) · [Privacy audit](privacy-audit.md) |
| Clear browsing data | The confirmed action closes private tabs and calls Gecko's global clear API for cookies, DOM storage, caches, authentication sessions, and site permissions. The device audit verified removal of live and retired private site data and of cookies, localStorage, and IndexedDB in a seeded regular control. It observed a fresh private tab afterward. The cache, authentication, and permission flags were exercised through Gecko's API with those data types outside the direct probes. The action covers the Gecko profile. [GeckoView storage API](https://mozilla.github.io/geckoview/javadoc/mozilla-central/org/mozilla/geckoview/StorageController.html) |
| Searches and sharing | Google is the default. Cat supports DuckDuckGo, Brave Search, Startpage, Bing, Yahoo, Yandex, and custom HTTPS templates. The provider receives a query only when you submit it. Providers can associate searches with cookies, accounts, or network information. Cat encodes queries as one URL parameter value and adds no attribution parameters. The selected provider, custom definitions, theme, and glass quality are the only DataStore settings. Query and address drafts live in memory. Native text fields request that Android keyboards avoid personalized learning. Copy marks the URL sensitive for Android's clipboard preview. Share passes it to Android's chooser on request. [Mozilla search configuration](https://searchfox.org/firefox-main/source/services/settings/dumps/main/search-config-v2.json) · [DuckDuckGo search parameters](https://duckduckgo.com/duckduckgo-help-pages/settings/params) · [Brave Search help](https://search.brave.com/help/index) · [Startpage search strings](https://support.startpage.com/hc/en-us/articles/4520913488148-Search-strings) · [Yandex search URLs](https://yandex.com/support/mainpage/en/browsers-settings/yandex-searches) · [Android keyboard options](https://developer.android.com/reference/android/view/inputmethod/EditorInfo#IME_FLAG_NO_PERSONALIZED_LEARNING) · [Sensitive clipboard data](https://developer.android.com/privacy-and-security/risks/secure-clipboard-handling) |
| Persistence, permissions, and background services | App backups, screenshots, autofill, content capture, site grants, and private tab restoration stay disabled. Cat adds no analytics, ads, or remote configuration dependencies. Gecko's existing Safe Browsing, blocklist-update, and certificate mechanisms still operate. Android's keyboard and any selected share destination are separate apps. [Android security and engine audit](privacy-audit.md) · [Android DataStore](https://developer.android.com/jetpack/androidx/releases/datastore) |

## Rendering and performance

Cat deflects and filters an app-owned gradient with a cached three-sample AGSL shader on Android 13 and later. Android 12 supports a small RenderEffect blur. Older or constrained devices use drawn highlights with a smaller effect budget. The settings toggle selects that lightweight finish on demand. Rounded outlines, spring-driven highlights, and tab press deformation share the same palette. System contrast and motion settings inform the visual treatment. GeckoView's SurfaceView is outside the optical layer. [Android AGSL guide](https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl) · [Android predictive back](https://developer.android.com/guide/navigation/custom-back/predictive-back-gesture)

The signed x86-64 release was profiled on Android 15 with host graphics on an NVIDIA GeForce GTX 1660 SUPER, one 60 Hz display mode, and system animations enabled. The two workloads were 24 switches between two loaded HTTPS pages and four new tabs followed by six tab-strip swipes. Each row is one sample from Android's `gfxinfo`. [Android graphics diagnostics](https://developer.android.com/tools/dumpsys)

| Finish | Workload | Frames | Janky | p50 | p95 |
| --- | --- | ---: | ---: | ---: | ---: |
| Optical | Tab switches | 168 | 23.2% | 29 ms | 65 ms |
| Optical | Tab opens and swipes | 222 | 8.1% | 19 ms | 42 ms |
| Lightweight | Tab switches | 123 | 33.3% | 32 ms | 117 ms |
| Lightweight | Tab opens and swipes | 172 | 37.2% | 34 ms | 81 ms |

One cold launch reached Android's first activity draw in 786 ms. The main process used about 177 MiB PSS after the optical strip workload and 178 MiB after the lightweight run. All p95 samples exceeded the 16.7 ms frame budget. The lightweight finish removes shader and blur work. These single runs showed higher frame times in that configuration. Repeat the workload on hardware to separate emulator variance and Gecko surface switching from native chrome drawing. [Android rendering performance](https://developer.android.com/topic/performance/vitals/render)

In the signed release, portrait and landscape layouts retained open pages, and Settings was reachable in both orientations. **Follow system** responded to Android's theme change with the same window and loaded tab. The branded new tab opened with no active Android network. A DuckDuckGo selection routed a submitted new-tab search and survived a process restart alongside the selected theme. A custom engine added in Settings received an encoded query, and removing that engine restored Google. A valid HTTPS site showed the verified lock, an explicit HTTP address was rejected, and an expired certificate produced a secure connection error.

## Physical GrapheneOS procedure

1. On a test user profile, authorize USB debugging while the device is unlocked. Verify the device serial with `adb devices -l`. Install the ARM64 release from the local development signer and allow Cat network access in that profile. [GrapheneOS usage guide](https://grapheneos.org/usage)
2. Launch `dev.cat.browser/.MainActivity`. Check that a known HTTPS site shows a verified lock. Enter an explicit HTTP address, follow a redirect to HTTP, and open a known expired certificate. Expect HTTP rejection or HTTPS upgrade and a hard failure for the expired certificate.
3. Open two pages, change Android's system appearance with Cat set to **Follow system**, and rotate through portrait and landscape. Confirm the two pages remain available. Try the tab long-press menu, the system back gesture, keyboard entry, TalkBack, larger font sizes, and reduced motion.
4. Install `app-arm64-v8a-privacyAudit.apk` and the audit instrumentation APK in the same profile. Run `python tools/privacy_audit.py --serial <device-serial>`. Verify partitioning, Fission, and tab and session cleanup through the audited Gecko runtime. Repeat BrowserLeaks and EFF from clean private sessions on the same connection. Record qualitative results and omit raw IP addresses or fingerprints. [Audit setup](privacy-audit.md#reproduce-the-android-checks) · [BrowserLeaks](https://browserleaks.com/) · [EFF Cover Your Tracks](https://coveryourtracks.eff.org/)
5. Test the signed release with system animations enabled. Reset `adb shell dumpsys gfxinfo dev.cat.browser reset`, alternate 24 times between two fully loaded pages, and collect `adb shell dumpsys gfxinfo dev.cat.browser framestats`. Repeat for four new tabs and six tab-strip swipes. Record device refresh rate, temperature, and rendering mode. Capture Android FrameTimeline with Perfetto to measure the native window and Gecko compositor independently. [Android frame timing](https://developer.android.com/topic/performance/vitals/render) · [Android dumpsys](https://developer.android.com/tools/dumpsys)

## Limits

Tab reordering and new-tab shortcuts were optional and omitted. Cat blocks links that request new windows, so sites that depend on those windows can break. Trackers can evade lists and sites can observe the public IP address or correlate sign-ins and fingerprints. Physical GrapheneOS behavior, real 90 Hz and 120 Hz rendering, and full accessibility service behavior require device testing.
