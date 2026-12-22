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

## 2026-12-21 · Android 0.7 · Guided rim motion

Two public close-ups, with no people in the frame, were imported through the
gallery on the HELTO_Review Android emulator. Both files used their original AVC
video stream with audio removed. No footage is included in this repository.
See the [Pexels license](https://www.pexels.com/license/). The operator marked
the rim on the first frame. The detector sampled three bands around the mark.
Tapping a suggestion paused the original at the times below. No shot events
were recorded.

| Source | Input and interval | Observation |
| --- | --- | --- |
| [olia danilevich, outdoor hoop](https://www.pexels.com/video/low-angle-shot-of-a-basketball-hoop-4964838/) | 720 × 1280, 25 fps, 0–7.24 s | The 0.6 orange arc scan returned no suggestion. After development on this clip, 0.7 guided review suggested 2.720 s. The ball was in the hoop. |
| [Philippe Gerber, slow motion](https://www.pexels.com/video/basketball-falling-through-a-hoop-in-slow-motion-12787247/) | 1280 × 720, 60 fps, 0–10 s of an 11.334 s clip | On the same 0.7 build the marked center region yielded one suggestion at 6.600 s. The ball was in the net. |

The first clip helped tune the detector, so only the second was independent
of development. Each scan returned one review point. Neither clip contains
a miss, a player, a contested shot or a complete possession. A standing
camera with the hoop clearly visible is required. Tumbling objects, hands,
the net and abrupt camera movement can all trigger activity. These examples
establish no precision, recall, latency or full-game coverage estimate.
Neither a downward crossing nor an arc identifies a successful shot.

The initial red run lacked `RimMotion`. A second red case reproduced a failure
under gradual lighting change and net movement. Comparing consecutive frames
with separate background estimates for each band fixed that case. From the
repository root, `./gradlew :core:test --tests '*RimMotionTest' :app:android:assembleDebug --offline`
passed all four focused checks and assembled the debug APK.

## 2026-12-22 · H1 · Rim coverage and competing arcs

The first full core run exposed a v1 assertion that rejected a second
object without horizontal travel. Under the current contract it cannot
compete with an eligible flight. Separate cases now require acceptance
with that distractor and rejection for two mirrored, equally plausible arcs.

The coverage checks initially failed to compile because the report and
requested timestamps were missing. From the repository root,
`./gradlew :core:test :app:android:assembleDebug --offline` passed all 35
core tests and built the Android debug app. The new cases cover quiet footage,
a truncated tail, a missing requested slot even when actual frame times are
close, and recovery after a cut. A usable window is a measure of continuity.
It cannot establish visibility or shot recognition accuracy.

### Jump to interrupted sections

Two additional tests initially failed to compile without the start offset
and review ranges. Repeating the same command passed all 37 core tests and
built the debug APK. The tests cover merging overlapping windows, keeping
separate gaps at the beginning and end, and preserving a nonzero offset.

On the Android 15 emulator the second real close-up above returned 97/97
continuous windows and a cue at 6.600 s. For a separate timing check, a
four-second synthetic MP4 jumped from a frame at 1.250 s to one at 2.100 s.
After marking the rim, the scan reported 26/37 continuous windows and one
review range from 1.0 to 2.3 s. Tapping that range paused the original at
1.000 s. No event was logged. The range includes context around the gap.
This checks timing and navigation only.

## 2026-12-23 · H1 · Change of view

Android 0.8 compares consecutive 16 × 12 luma grids covering the frame.
After removing the average brightness shift, a difference of at least 32
levels in 96 or more cells, including at least 18 in each of three or more
quadrants, invalidates the mark. These are initial engineering thresholds.
Rim motion alone cannot establish a camera cut.

Three tests initially failed to compile without the scene input and change
timestamp. From the repository root,
`./gradlew :core:test :app:android:assembleDebug --offline` built the APK
and passed 40 core tests. Cases cover local movement, exposure changes,
earlier cues, a new angle after missing time and suppression of later cues.

For a controlled edit on the Android 15 emulator, the two real close-ups
credited above were joined locally. The first 7.5 seconds of the slow-motion
view were followed by the center crop of the outdoor view. The result was
640 × 360, 30 fps without audio. The rim was marked at the start. The first
ten seconds yielded one earlier motion cue at 6.600 s, 72/97 continuous
windows and a view change at 7.500 s. Selecting the change paused the
original at 7.500 s on the second angle. No shot was logged. This single
known edit reuses the same source footage and adds no independent game.

See the [real-game review plan](game-footage.md). No NBA broadcast was processed. The [NBA.com terms](https://www.nba.com/termsofuse)
restrict commercial reuse without written permission. No appropriate license
or participant consent was available. For a real game, obtain both before
import, keep the video local, and separate edits, replays and live possessions
in the reference annotations. Measure false stops and missed cuts alongside
unreviewable time, missed shots and duplicate cues. Evaluate edited broadcast
footage separately from fixed-camera recordings.

### End decoding when the view changes

A regression test initially failed to compile without the decoder stop
signal. The same Gradle command then passed 41 core tests and built the APK.
For a change at 400 ms, the scanner needs no further frames and reports
one usable window out of the 97 originally requested. The Android decoder
closes the current image and releases the output buffer before leaving its
loop. Repeating the edited clip on Android 15 preserved the 6.6 s cue,
7.5 s change and 72/97 coverage. No end-to-end speedup was measured.
