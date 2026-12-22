# HELTO agent handoff

Updated 2026-12-23 · Android 0.8 · Baseline commit `631c738`

**The highest risk is confusing a helpful replay cue with a verified shot.**
Keep recording independent of inference. Only the human review flow may add
or correct events. A missing observation, a rejected interval and a shot
without a confirmed outcome must remain distinguishable.

## What the evidence supports

- The original orange-ball scan missed a close-up where the apex was outside
  the image. A reviewer marked the rim for the new detector. It suggested
  2.720 s on that clip and 6.600 s on a second clip. The first clip informed
  development. The second was the only independent check. Both show a ball
  going through an otherwise clear hoop. There were no misses or defenders.
  See the [observations and sources](../test/validation.md#2026-12-21--android-07--guided-rim-motion).
- The [flight model](../../tools/train-flight.mjs) learned from synthetic
  trajectories. The [rim detector](../../core/src/main/kotlin/dev/helto/core/RimMotion.kt)
  measures changes in brightness. Neither establishes player identity, shot
  type, points or game-level accuracy. An arm or a moving net can trigger a cue.
- The Android emulator covered short recordings. Physical-device endurance,
  thermal behavior, battery use, accuracy in games and review time remain
  open. The [proposed targets](../test/validation.md) include 60-minute capture
  and 95% supported-shot precision and recall. These are goals.

## Work other agents can pick up

Take an ID in your branch or PR and name the files you will edit. The roles
below are suggestions. No agent is currently assigned by this document.
Start H1 and H2 independently. Use H2 evidence to decide whether H3 improves
the product. H4 can proceed independently with access to a phone.

| ID and role | Weakness and starting point | Evidence to return |
| --- | --- | --- |
| H1 · Replay | The UI now reports continuity and lets reviewers revisit interrupted sections. Large scene changes now invalidate the mark and have a dedicated seek target. Small pans may escape the detector. Start with the [review contract](../../contracts/shot-review.md), then the rim detector and [decoder](../../app/android/src/main/kotlin/dev/helto/ArcDecoder.kt). | Measure missed changes and unnecessary stops on cuts, dissolves, fast pans and crowd movement. Exercise rotation, cuts, seek and cancellation. Show that cues never edit the journal. |
| H2 · Evaluation | Two isolated makes and a [controlled edit](../test/validation.md#2026-12-23--h1--change-of-view) cannot reveal false positives or misses. No NBA footage is cleared for this project. Own the [validation log](../test/validation.md) and a local, consent-cleared evaluation manifest. | Label makes, misses, passes, occlusion, net-only movement and camera motion. Split by match, team and venue before tuning. Record ground truth, timestamp tolerance, accepted and rejected intervals, duplicate cues, false positives and missed events. Report coverage separately from precision and recall. |
| H3 · Vision | The orange tracker needs five observations. The motion detector needs a marked, stable rim. Start with [ArcFinder](../../core/src/main/kotlin/dev/helto/core/ArcFinder.kt) and the trainer. | Compare a candidate against the same frozen H2 split. Break down results by camera angle, ball color and occlusion. Report compute time and abstentions. Keep thresholds versioned and retain the manual fallback. |
| H4 · Android capture | A short emulator capture says little about a whole game. Own [CaptureController](../../app/android/src/main/kotlin/dev/helto/CaptureController.kt) and [camera lifecycle](../../app/android/src/main/kotlin/dev/helto/Camera.kt). | On a physical phone, record device, OS, duration, thermal state, storage and interruption. Verify the original plays after inference failure and record rejected or lost time. |
| H5 · Review and stats | Reviewers still enter shot type and outcome. Automatic scoring and attribution are unsupported. Own [ShotReview](../../core/src/main/kotlin/dev/helto/core/ShotReview.kt) and the [review screen](../../app/android/src/main/kotlin/dev/helto/ShotReviewScreen.kt). | Measure time and corrections for the same clips with and without cues. Verify edits, deletion, duplicate submissions, unknowns and replay-only taps. Never write totals directly. |

## Reproduce and hand off

From the repository root, use JDK 17 and Android SDK 35.

```sh
./gradlew :core:test --tests '*RimMotionTest' --tests '*ArcFinderTest'
./gradlew :app:android:assembleDebug
```

Follow the [replay steps](../../app/android/README.md#find-motion-when-the-top-of-a-shot-is-outside-the-frame).
A result should identify the task ID, base commit, model and device, change,
commands and outcomes, sample counts, exclusions, unresolved risk and the next
owner. Put measurements in the validation log. Share only consent-cleared,
de-identified summaries in Git. Keep footage, private manifests and credentials
out of commits. Coordinate edits to the shared review contract before changing
the UI or decoder. The [Aina handoff](https://github.com/DongHeeKw/Aina/blob/main/docs/delivery/agent-handoff.md)
uses the same reporting pattern with separate data and release gates.
