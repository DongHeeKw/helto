# Capture samples v1

Each line of a private `samples.jsonl` file is one [capture sample](capture.schema.json).
The paired observation inherits the frame's session, source and timestamp. Its
`evidence_frame_id` must equal `frame.frame_id`. Kotlin and Swift check this
relationship and crop bounds in addition to the schema constraints.

| Input | Clock | Meaning |
| --- | --- | --- |
| [Camera](fixtures/camera.json) | `capture_monotonic_ns` | Native camera timestamp. No asserted mapping to an encoded video frame or another device. |
| [Gallery](fixtures/gallery.json) | `media_pts_us` | Presentation time of the first decoded output frame, in the original media timeline. |

Every field must be present, including fields whose value is null. Both sample
readers reject extra fields. Use signed 64-bit integers for time and preserve
their precision during parsing. At least one clock is required. Monotonic time
must be nonnegative. An unavailable clock is null. Zero is a valid timestamp.
UUIDs are local identifiers. A source belongs to one session. No cross-device
alignment is implied.

Frame dimensions and the half-open crop rectangle use unrotated buffer pixels.
Apply the clockwise rotation before display mirroring. Optional intrinsics are
`[fx, fy, cx, cy, skew]` in pixels. Raw buffers never enter a sample.
The M1 `fake-v1` adapter measures pipeline activity only. Visibility is
`UNKNOWN` and track, geometry, confidence and uncertainty stay null.
Introducing detections requires a new contract version.

## Manual shot review

Android stores [confirmed shots and corrections](shot-review.md) separately from
capture samples. Each entry uses a playback offset in milliseconds. Shot totals
cover the reviewed attempts in one clip. A missing sample or an unreviewed
period supplies no evidence of attempts, misses or points. The Swift package
currently covers capture samples only.

## Live point tracking experiment

The Android preview accepts a tap on a visible detail or a selection at the
center. One selection lasts at most one camera session. Its coordinates, luma
template and results stay in memory. The preview never writes a track or
changes a v1 sample, the recording or the gallery copy.

The tracker consumes the current Y plane with its row stride, pixel stride,
half-open crop and camera timestamp. A pixel index `(x, y)` refers to the center
`(x + 0.5, y + 0.5)` of the unrotated buffer pixel. CameraX maps both the
preview and analysis image to a common sensor space. Taps outside the displayed
image or without enough surrounding pixels cannot seed a track.

The initial selection is pending. A matched point is a local image estimate
only. An ambiguous match, missing detail, invalid transform or long gap makes
the position unknown. The preview removes the marker until a fresh selection.
The user can clear or replace a selection at any time.

## Parity checks

Run from the repository root with Python 3 and `jsonschema>=4`, JDK 17 and Swift 5.9+.

```sh
python3 -m unittest discover contracts
./gradlew :core:test
swift test --package-path app/ios
```

The same fixtures are validated by JSON Schema, round-tripped in Kotlin, and
decoded by the Swift package. The package includes no iOS camera implementation.
