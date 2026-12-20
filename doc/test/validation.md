# Go/No-Go and TDD
Proposed gates, not achieved:
- 5 independent paying pilot teams.
- 60-minute reliable original capture across representative devices; stress model crash/offline/storage/thermal/permission.
- Supported shot event precision AND recall >=95%; made/miss and attribution >=95%; report rejected footage/coverage and held-out venues.
- Median review <=5 min/game vs measured baseline (previous 60min hypothetical); p95.
- Target processing <=$1/game and positive contribution at real price.
- >=70% pilot teams repeat after 4 weeks; report sample size.
- Fusion improves coverage/identity vs best single camera; sync and reprojection measured.
- Coach blinded expert agreement and learning experiment vs video-only; no claim of improvement before proof.
- No critical privacy/security/store findings.
TDD red/green/refactor; golden fixtures separate by match/team/venue; contract parity Android/iOS, model regression HOTA/IDF1, TP/FP/FN, risk–coverage, confidence calibration; latency p50/p95, thermal/battery, dropped frames, corruption, cost. Test metric invariants and unknown, revision idempotency, time/crop/mirror, no-overlap fusion, unauthorized access and deletion.
Roadmap M0 docs -> M1 Android camera/gallery with fake adapters -> M2 desktop bake-off & native track/AR -> M3 evidence events/statistics -> M4 replay coach -> M5 paid pilot -> M6 offline Fusion -> M7 iOS parity -> M8 Studio/Twin/live fusion if justified. No artificial delivery promises.

## M1 prototype checks

| Scope | Evidence | Remaining work |
| --- | --- | --- |
| [Capture contract](../../contracts/README.md) | Schema, Kotlin and Swift tests use the same camera and gallery fixtures. They cover timestamp precision, missing fields and unknown observations. | Compare device timestamps and decoded frames with AVFoundation on iOS. |
| [Android capture](../../app/android/README.md#validation) | Short synthetic recordings on an Android 15 emulator covered normal stop, background interruption, silent video, playback controls and deletion. The interrupted original decoded through gallery import with a matching SHA-256 hash. | Measure sustained capture on physical devices, including interruptions under disk and thermal pressure. |
| Permissions and rejection | Manually denied camera access, opened the system picker and cancelled. The app returned home without camera permission. An unreadable test input left no private copy. | Exercise permission revocation and gallery providers across supported Android versions. |
| [Manual shot review](../../contracts/shot-review.md) | On December 20, 2026, the Android 15 system picker imported one nine-second synthetic drill. The private copy matched the source SHA-256. A reviewer recorded a made two at 1,933 ms, reopened the clip and added a missed two at 4,929 ms. [Replay](shot-review.png) showed two points, 1/2 FG and no data for 3PT or FT. | Verify seek behavior across codecs and long games. Measure review time with authorized footage. |

The fake adapter records timing and leaves visibility `UNKNOWN`. No match footage
was evaluated. Shot accuracy, coverage and rejection rates remain unmeasured.

## Orange ball arc experiment

The optional Android scan decodes the selected segment once with MediaCodec.
It samples at 200 ms intervals, converts a small display-oriented grid from
YUV to RGB and looks for an isolated orange component. Five consecutive
positions form a candidate. The [runtime](../../core/src/main/kotlin/dev/helto/core/ArcFinder.kt)
checks motion and curvature and scores the candidate with logistic regression.
Its threshold is 0.90. That score has no calibrated interpretation for game footage.

Run `python3 tools/train-arc-model.py --check` to reproduce the [weights](../../core/src/main/kotlin/dev/helto/core/ArcWeights.kt).
The [trainer](../../tools/train-arc-model.py) generates 4,000 tracks with seed 213.
On 1,600 more tracks generated with seed 901, the classifier alone accepted
583 of 600 curved flights and rejected 17. It rejected all 1,000 generated
negatives. Both sets use the same generator. These numbers exclude video
decoding, color extraction, motion gates and deduplication. They cannot
establish real-world shot accuracy.

On December 20, 2026, Android 15 returned repeated thumbnails at different
seek targets in a nine-second synthetic WebM. The first scan found no peaks.
After switching to sequential decoding, the [replay panel](ball-arcs.png)
showed 1.2, 4.2 and 7.2 seconds. Selecting 1.2 seconds preserved the two
manual revisions at 1,933 and 4,929 ms. The drill was used for debugging,
so it is a regression fixture. No participants or real games were involved.

The opt-in test uses only the byte-checked synthetic video from the local
preview bundle. With the app and test APK installed on a dedicated emulator,
run these commands from the extracted preview directory.

```sh
adb shell -T "run-as dev.helto sh -c 'cat > cache/synthetic-drill.webm'" < synthetic-drill.webm
adb shell am instrument -w -e syntheticDrill true -e class dev.helto.ArcScanTest dev.helto.test/androidx.test.runner.AndroidJUnitRunner
```

For the complete device suite, select a dedicated virtual device with the
rear camera set to **Emulated** and both the synthetic drill and test APK
installed. On Android 15 the following run passed all 13 checks. The 24
Kotlin core tests, three Python fixture checks and four Swift tests also
passed. Earlier concurrent emulator runs exceeded the live tracking deadline
and a test assumed a camera recording would last less than five seconds.
The replay test now uses the measured duration and checks each seek.

```sh
adb shell am instrument -w -e syntheticCamera true -e syntheticDrill true dev.helto.test/androidx.test.runner.AndroidJUnitRunner
```
