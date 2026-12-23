# Track continuity v2

Extends the [private player review contract](player-review.md). Treat a
mutual nearest match as necessary. When two observations of the same
track are available, check the proposed match against the displacement
per millisecond of those observations. If a different nearby person is
a better or ambiguous match under that motion, or the extrapolation
disagrees sharply with the observation, issue a fresh scan number.

Use the actual decoded timeline. Never extrapolate through a missing slot,
weak detection, camera change or timing break. Never display a prediction,
create a new observation, infer identity or carry a number between scans.
A new number after a crossing indicates uncertainty. No shot or assist
attribution follows from association.

## Evidence and follow-up

The crossing case failed under `mutual-match-v1`. In `mutual-motion-v2`,
both conflicting tracks restart while a third track continues. A separate
sequence covers unequal frame intervals and a missing slot. On 2026-12-24,
`./gradlew :core:test :app:android:assembleDebug --offline --max-workers=2`
passed all 50 core tests and built the debug APK.

These are controlled box sequences. A sudden turn or stop can also split a
valid track. On [authorized games](../doc/test/game-footage.md), compare
number swaps and unnecessary splits per annotated crossing with v1. Include
camera pans, abrupt stops and defenders changing direction. Report the
number of rejected associations alongside the number of stable tracks.
