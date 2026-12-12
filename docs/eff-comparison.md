# EFF tracker-blocking comparison

Milestone 1 (`8a3fce8`) and Milestone 1.5 (`b89fa6a`) were built from separate checkouts with their application IDs changed only to allow side-by-side installation. Both used the same GeckoView `162.0.20261204170453`, Android 15 x86-64 emulator, network, debug build configuration, EFF landing page, and test options. Each run started in a fresh private session. The first run of each build also started with a fresh app profile.

| Run order | Build | Simulated tracking ads | Simulated invisible trackers | Fingerprint |
| --- | --- | --- | --- | --- |
| 1 | Milestone 1 | Blocked | Blocked | Nearly unique |
| 2 | Milestone 1.5 | Blocked | Blocked | Nearly unique |
| 3 | Milestone 1.5 | Blocked | Blocked | Nearly unique |
| 4 | Milestone 1 | Blocked | Blocked | Nearly unique |

The paired run did not reproduce the earlier partial result. EFF reports partial protection when the simulated resources can load and their tracking cookies are restricted. That score does not isolate a code regression. The comparison controls the device and network, while the remote fixture, list freshness and EFF comparison population can vary. The two commits use the same Gecko strict tracker configuration. Milestone 1.5 changes storage-access heuristics and session isolation in addition to unrelated background settings. Cat keeps those changes and makes no benchmark-specific exceptions. The separate on-device suite checks Gecko’s loaded test tracker and actual third-party storage behavior. [EFF test methodology](https://coveryourtracks.eff.org/about) · [Mozilla tracking lists](https://firefox-source-docs.mozilla.org/toolkit/components/antitracking/anti-tracking/tracking-lists/index.html)
