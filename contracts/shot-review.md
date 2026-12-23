# Private shot review v2

Each published clip may contain one atomically replaced `shot-review.json` sidecar. Its
`schema_version` is 2. The envelope binds `session_id`, `source_id` and the
original's `sha256` to the manifest. `revisions` is an ordered array. Deleting a clip
removes all versions. A damaged or mismatched file must fail closed.

| Revision field | Meaning |
| --- | --- |
| event_id | Local UUID, stable across corrections |
| revision | Positive integer, contiguous from 1 per event |
| position_ms | Nonnegative playback offset in the original, in milliseconds. This is a seek target, not a decoded frame PTS or a camera clock. |
| kind | TWO, THREE or FREE_THROW, selected by the reviewer |
| made | Boolean, explicitly confirmed |
| player_number | Optional clip-local player alias 1–99, null when unassigned |
| status | VERIFIED or RETRACTED |
| reason | ADDED, CORRECTED or REMOVED by the local reviewer |

A new verified event starts at revision 1. Correcting or retracting requires the
current revision and preserves the evidence offset. A duplicate write with the same
event ID, revision and content does nothing. Differing stale edits are rejected.
One active shot per exact offset. Read unassigned v1 journals and upgrade on write.
See [private player review](player-review.md) for attribution and ranking rules.

## Reviewed statistics v2

The projection folds the latest verified events only, excluding retractions.
Report the count and scope of reviewed shots. Coverage of the whole game is
UNKNOWN. Points sum made attempts by value. FG% uses two- and three-point attempts.
3P% and FT% use their respective attempts. A missing denominator gives null with
a reason. No reviewed attempts means unknown points, including after the last
retraction. There is no stored score to edit.

Version 2 adds two [shooting metrics](../doc/algorithm/metrics.md) to the v1
statistics. Both journal versions use the same clip totals. Sum attempts, makes and points
before dividing. Retain the numerator and denominator, round only for display
and allow percentages above 100.

| Metric | Numerator | Denominator | Undefined when |
| --- | --- | --- | --- |
| Effective field goal (eFG%) | Field goals made + 0.5 × threes made | Field goals attempted | No reviewed field goal attempts |
| True shooting (TS%) | Reviewed points | 2 × (field goals attempted + 0.44 × free throws attempted) | No reviewed shots |

Multiply each ratio by 100. TS% is an estimate using a fixed free throw weight.
Free throws alone can define TS% while eFG% remains unknown.

## Replay suggestions v1

An optional local scan samples up to ten seconds of a saved original, every 200 ms.
The input is a bounded display-oriented RGB frame and its requested playback
offset. A missing, ambiguous or unreadable observation is unknown. A segment
must contain five equally spaced observations of a single orange object.
The output is an in-memory list of suggested arc peaks, each with a playback
offset in milliseconds, five normalized image positions and the model version.
The offset is a seek target. Decoding can return a nearby frame. Positions are
relative to the top left of the sampled image, with x rightward and y downward.

Neither the pixels nor the model output enter the capture log or shot journal.
A suggested arc can be a pass or a different object. It has no associated shot
type, outcome or points. Selecting a suggestion only moves playback. Adding a
verified event still requires the full shot confirmation flow.

### Displaying a suggestion

The replay UI uses the sampled image aspect ratio to project the five observed
points onto the centered, aspect-fitted original. A change of sampled dimensions
breaks the track. The path is explicitly labeled as estimated and can be hidden.
It appears only on a paused suggested peak. Playing, moving away, clearing
the scan, or leaving review removes it. Neither the recording nor shot history
includes a path. Lines joining the samples are visual guides.

### Flight selection v2

`orange-arc-v2` keeps up to four separate orange regions per sample. Five
consecutive samples must support one distinct moving path. A missing sample,
a fifth qualifying region or a change of dimensions resets the window.
The local model compares motion, apparent diameter and shape consistency.
If two competing paths have similar scores the peak stays unknown.
Scores rank review candidates only and carry no shot or outcome probability.
The output fields, retention rules and manual confirmation remain unchanged.

### Flight selection v3

`ball-arc-v3` distinguishes the requested 200 ms sample grid from the actual
frame timestamps. The middle decoded frame supplies the seek time. The five
observations must be consecutive on the requested grid and adjacent decoded
frames must be 100–300 ms apart. Normalize velocity and acceleration by
the actual intervals. Never fill a missed observation. RGB callers can still
supply their own frame timestamps. Native YUV input uses a disposable,
display-oriented mask with background, weak and strong color matches.

Orange is the default. A reviewer may sample a colored ball from one paused
frame for this review. Keep only the chosen color in memory until cleared or
review ends. No frame, color or model score is written to the journal.
At most six candidate regions enter each step. Discard crowded windows that
exceed the search budget or lack a clearly better trajectory. The output
remains a seek suggestion requiring human review.

### Guided rim motion v1

For a stationary camera the reviewer can mark the center of the rim in a
paused clip. A scan samples the same area every 100 ms on the original video,
compares brightness to the previous sample, removes recent background activity
per band and searches for motion
above, across and below the mark in that order. Use the real presentation
timestamp of the center observation. Reset on a gap, geometry change or
widespread scene change. A rim motion hint is separate from an arc hint.
It carries no ball identification, make/miss, point value or player data.
No interpolation or journal writes. Discard the small reference grid after
the scan and clear the marker and suggestions on leaving review.

### Rim scan coverage v1

One crossing needs a reference plus three adjacent brightness comparisons.
For N requested 100 ms sample slots, there are max(0, N − 3) overlapping
four-frame windows. Count a window as usable only if all four slots were
decoded in order without a timing break or rejected scene change. A missing
slot cannot be bridged even when the decoded timestamps look close together.
Include undecoded leading and trailing slots in the denominator. With zero
possible windows the ratio is undefined because the segment is too short.

Show partial or absent coverage separately from a complete scan with no
motion cue. This describes input continuity only. It does not measure
visibility, accuracy or the number of shots. Keep the counts in memory.

For manual review, group overlapping unusable windows into ranges from
the first requested sample through the last requested sample in the group.
These bounds include context on either side of a gap. A tap seeks to the
start of the range and remains separate from verified events. Use absolute
playback offsets, including for a scan that starts partway through a clip.

### Changes of view

A rim mark belongs to the view where it was made. Scan forward from that
frame for up to ten seconds. Compare a sparse 16 × 12 full-frame luminance
grid across samples, including the first frame after a time gap. A large,
spatially distributed change invalidates the mark for the rest of this scan.
Keep earlier cues. Surface the first changed frame as a separate seek target
and require a new mark to scan that view. Lost windows after the change
remain in the coverage denominator. A change is not proof of a broadcast
cut. Fast pans or occlusions can also invalidate the view. Local activity at
the rim alone still resets the crossing detector without ending the scan.

Once a view change invalidates a mark, the decoder may end this rim scan
immediately. Retain the original requested duration in the report. Never
treat the unscanned remainder as evidence. Release the current image and
codec buffers normally. Arc scans keep their independent stopping rules.
