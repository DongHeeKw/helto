# Private player review

## People and tracks v1

On request, scan only the open source. Sample the original every 200 ms from
up to two seconds before the requested playback offset through 1.2 s after.
Keep the requested slot and actual decoded offset (PTS relative to the source
origin, in ms) separate. The anchor must match its slot within 100 ms.
Use display-oriented, normalized image coordinates with origin at top left.
Boxes carry left, top, right, bottom and detector score. The estimated floor
point is the bottom center. No face features, identity or team inference.

A track number identifies a continuous sequence of estimated person boxes
within this scan only. Stop association across missing slots, large timing
gaps, changed views and ambiguous matches. Never fill missing observations.
Drop the thumbnails, boxes, track numbers and floor marks when review closes.
The capture v1 wire format stays unchanged.

## Attribution and shooting rank v1

[Shot journal v2](shot-review.md) adds nullable integer `player_number` to
each revision. It is a reviewer-confirmed alias 1–99 within this clip, never
an automatically reused track number. An unassigned shot counts only in the
clip total. The editor may link a selected track at the anchor, correct the
alias, or clear it. The track itself is transient. Saving the shot requires
explicit confirmation even after a selection. v1 has no assignments and
upgrades atomically on the next edit.

Recompute a private shooting table from latest verified revisions. Show
attributed attempts / all reviewed attempts. Include assigned free throws
in points and TS%, exclude them from eFG%. Order by unrounded eFG% among
players with at least five verified field goal attempts. Require at least
two eligible players. Use competition ranks (1, 1, 3) and order ties by
alias. Withhold rank with a reason otherwise. Five is a provisional display
rule, not a statistical guarantee. No overall ability or win impact estimate.

## Spacing simulation v1

Only on request for a fixed view. The reviewer identifies a rectangular
playing area by its four corners in perimeter order, starting at the far
left and proceeding to the far right. Project feet to a flat plane with a
homography. Exclude points outside the rectangle. Reject degenerate marks
and require the selected player plus at least one other visible participant.
Manual floor marks at the anchor can supplement missed detections. Never
use observations after the anchor to choose a route.

Compare short straight moves from the anchor. Keep other marked players
stationary, avoid crossing them and look for more distance from the closest
one at the destination. Show the time, assumptions and simulated path apart
from observed samples. Decline if no supported option improves spacing.
This is a synthetic drill, with no ball, opponent response or outcome model.
It never edits video, observations, shot history or rankings.
