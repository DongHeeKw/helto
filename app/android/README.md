# HELTO Android capture

Open the repository root in Android Studio or use JDK 17, Android SDK Platform 35
and Build Tools 35.0.0. Set `ANDROID_HOME` or use the IDE's local SDK configuration.
Run these commands from the repository root.

```sh
./gradlew :core:test :app:android:assembleDebug :app:android:lintDebug
./gradlew :app:android:installDebug
```

Use Android 8.0 (API 26) or newer. Launch HELTO and confirm that you have permission
to use the video and consent from all participants before each capture or import.

- **Open camera** requests camera permission. Choose **Start recording** and
  **Stop and save**. The rear camera records silent video. CameraX tries FHD,
  HD and SD and can fall back to recording without analysis.
- **Import from gallery** opens the system picker without camera permission.
  HELTO copies the selected file unchanged and decodes the first frame with
  MediaCodec. A failure to decode rejects the import and removes the partial copy.
  The gallery original is untouched.
- **Private videos** opens the saved original for playback, shot review or deletion.
  Deletion includes the app's copy, sample log and shot history. There is no upload
  or automatic expiry.

## Review shots on the original

Drag the slider near a shot. Step backward or forward by **5 s** to find the play
or **0.1 s** to refine the time. Stepping pauses the video. The displayed time
is a playback offset. The decoder may display a nearby frame.

Choose **+ Log shot**, select the attempt type and result, then choose
**Confirm shot**. Tap a time in the list to seek back to that moment.
**Edit** lets you correct or remove the shot. To change its time, remove it
and log it at the new position.

The summary covers only shots you confirmed in this video. **Show efficiency**
opens effective field goal percentage and estimated true shooting percentage.
Both can exceed 100% because they give extra weight to made threes. An em dash
means the required attempts are missing. Corrections and removals rebuild the
summary from the [local history](../../contracts/shot-review.md).

The [review example](../../doc/test/shot-review.png) uses an original synthetic
drill from the Android gallery. The reviewer supplied the shot type and outcome.

## Find a ball arc

In **Review**, choose **Scan** in the [Ball arcs panel](../../doc/test/ball-arcs.png).
The displayed window covers up to ten seconds around the playhead. Tap a
suggested peak to pause there and [inspect the estimated path](../../doc/test/peak-review.png).
The lime ring marks the middle sample. The four white circles show the
estimated ball positions about 200 ms and 400 ms on either side of the peak.
The straight lines between them are visual guides. Tap **Hide estimated path**
to compare with the original. Playing or stepping away hides the path.
**Stop** cancels the scan. **Clear** dismisses suggestions so you can move to
another segment. Scanning and seeking leave the shot history unchanged.

### Adjust the detector for a different ball or lighting

Orange is the default. Pause where you can see the whole ball and choose
**Sample ball color**. Tap a colorful patch away from seams and reflections
in the displayed frame. Choose **Use color**, then **Scan**. **Reset** restores
orange. Color changes clear previous suggestions. The selected color stays in
memory only for the current review. A gray or white ball may have too little
color to distinguish it from its surroundings.

Version 0.6 screens the native video chroma planes and reuses a small color mask.
A strong match can include weaker edges due to motion blur. The detector
compares up to six regions in each of five consecutive samples. It accounts for
actual presentation times when computing speed and acceleration, and skips
ambiguous or overly crowded windows. Manual review is still essential. A pass
may look like a shot. Camera shake, occlusions, background objects of a similar
color or a ball spanning fewer than four sample pixels can prevent detection.

Run `node tools/train-flight.mjs` from the repository root to regenerate the
[v3 weights](../../core/src/main/kotlin/dev/helto/core/FlightWeights.kt).
The [trainer](../../tools/train-flight.mjs) generates 220,000 synthetic tracks
with timing variation, pixel rounding, blurred shapes and distractors. It reads
no footage. Real-game accuracy and phone latency are unmeasured. The
[earlier results](../../doc/test/validation.md#orange-ball-arc-experiment)
apply only to v1.

### Find motion when the top of a shot is outside the frame

In 0.8 choose **Mark rim** in **Ball arcs**. Use a clear, fixed view. Tap the
center of the hoop, adjust the line to span the rim and choose **Use rim**.
**Scan** looks forward up to ten seconds from the marked frame for downward
motion through three bands around the mark. Mark the hoop before the shot.
If a large change affects much of the image, the app stops using the old
mark. Tap **View changed** to inspect the new angle and **Move rim** to
start a new scan. A gradual pan can still escape detection.
Select a **Motion** time and inspect the original. Use **Move rim** to change
the mark or **Ball arcs** to return to color tracking.

**Continuous four-frame windows** shows how many groups of four consecutive
samples the scan could examine. A gap or scene change can interrupt a group.
When the scan has gaps, tap a range under **Check interrupted sections**
to pause at its start. The range includes context on both sides of the gap.
Complete coverage cannot guarantee ball visibility or identify a successful shot.

The local [motion detector](../../core/src/main/kotlin/dev/helto/core/RimMotion.kt)
samples brightness at 100 ms intervals, subtracts recent movement in each
band and looks for a crossing in order. It cannot tell a ball from a hand,
a moving net or another object. A pan or zoom can invalidate the mark.
A suggested time does not add a shot, classify a result or award points.

## Experimental live point tracking

In preview or during recording, tap a distinct detail such as a corner of a
court marking. **Track center** selects the middle of the preview without a
precise tap. A lime marker follows the selected detail. Tap another detail to
replace it or choose **Clear point**. If the marker disappears, select a point
again. A plain surface, repeated patterns, fast movement or occlusion can
prevent a reliable match.

The tracker compares a fixed 15 × 15 patch of the native brightness plane
within 16 analysis pixels of the previous match. Its thresholds are experimental.
It cannot recognize a player or confirm identity. Inspect the result visually.
The marker is drawn only over the preview. Tracking ends when the camera closes
or analysis pauses, and the app saves neither the patch nor its path.

## Recording behavior

CameraX owns the preview and video streams. A separate `KEEP_ONLY_LATEST` analyzer
releases each image in a `finally` block. It samples up to 5 times per second,
pauses under severe thermal pressure on API 29+, and disables itself on inference
or sidecar failure. The [contract](../../contracts/README.md) records timestamps
and unknown visibility. No players, events or scores are inferred.

The app stages each source in `noBackupFilesDir/clips` and excludes app data
from cloud backup and device transfer. The preview, recorder and gallery import
subtract a 64 MiB reserve from available storage. The limit is a snapshot and
cannot prevent other apps from using space during a recording. HELTO computes
SHA-256 before publishing the private directory.
The manifest records the count of analysis frames skipped by the sampler.
CameraX-internal drops and gaps in the recorded video are unmeasured.

Leaving the camera screen or backgrounding the app stops capture. Activity
recreation, including rotation, can interrupt recording. On restart, incomplete
imports are discarded and nonempty interrupted camera files are marked for review.
An interrupted file may be unplayable. The app cannot repair a damaged container.

## Validation

Use a dedicated Android emulator with no personal media. Connected tests install
and uninstall the app. Run `./gradlew :app:android:connectedDebugAndroidTest`
to check consent, system icon contrast, cancellation, unreadable imports and the
storage limit. For recording tests, set the back camera to **Emulated** with
no webcam and enable the tests explicitly.

```sh
./gradlew :app:android:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.syntheticCamera=true
```

The recording tests cover normal stop, silent video, playback controls, deletion
confirmation and background interruption. The interrupted clip goes through the
gallery importer using a local test URI. The test compares the two SHA-256 hashes
and checks camera and decoder timestamps. Exercise the actual permission dialog
and system picker separately. The [validation roadmap](../../doc/test/validation.md)
still requires physical-device recording, disk pressure, thermal, battery and
quality measurements.
