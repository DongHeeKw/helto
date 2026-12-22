# H2 · Real basketball footage

The [validation log](validation.md) distinguishes the two hoop close-ups,
a controlled edit and full games. A view change at one known edit does not
predict performance on television coverage. Use this plan for the first
authorized game review.

## Obtain a usable recording

- A fixed sideline recording from a participating team answers the primary
  question for HELTO. Can a reviewer find attempts faster without missing
  shots or double-counting them? Record which basket is visible and retain
  obscured possessions in the review.
- A broadcast answers a separate question. How often do angle changes,
  graphics, replays and close-ups invalidate the tracking area? Keep this
  cohort separate from phone footage and label repeated views of a play.
- Use only authorized footage with participant consent. Keep permissions,
  names and recordings private. Confirm which uses, edits, retention period
  and devices the permission covers. Do not turn evaluation permission into
  permission to train a model or distribute clips.

For NBA material, see the [NBA.com terms](https://www.nba.com/termsofuse).
The [NBA contact form](https://contact.nba.com/contact-nba/) is a general
inquiry route. No footage license or consent was obtained here.

### Draft inquiry for the project owner

> Could you direct us to the rights holder for a short basketball sequence
> cleared for private evaluation of a sports replay product? We would like to
> process a local copy on an Android device, mark the rim and compare motion
> timestamps against manual annotations. We seek a continuous sequence with
> makes, misses and a change of camera angle. We will keep footage private and
> exclude face identification, model training and redistribution. Please
> specify the permitted uses, any participant permissions, storage and
> deletion requirements, attribution, fees and limits on reporting aggregate
> results.

## Review without leaking match information

1. Assign private match, team, venue and source IDs. Reserve unseen matches,
   teams and venues before changing thresholds. Keep every angle of a given
   possession in the same split.
2. Annotate the original timeline first. Record a time interval and a private
   possession key for each attempt, pass, replay, obstruction, camera change
   and segment with uncertain evidence. Mark outcomes only when visible.
   A second reviewer should resolve disputed intervals without seeing cues.
3. Freeze the build, marker placement instructions, timing tolerance and
   matching rule. Match at most one cue to each visible rim crossing. Count
   duplicate cues separately. A miss away from the rim can lack a crossing.
   Do not treat crossing recall as shot recall.
4. Compare review with and without cues on different, counterbalanced clips.
   Report time, omissions and corrections. Include the number of manual
   re-marks, missed view changes and unnecessary stops. Publish counts of
   accepted, rejected and unknown intervals alongside any ratios. If a
   denominator is empty, record the metric as undefined with a reason.
5. Keep verified events in the revision history. Never add a shot for a cue,
   a broadcast replay or a scoreboard change. Delete private copies according
   to the agreed terms. Share only authorized aggregate results.
