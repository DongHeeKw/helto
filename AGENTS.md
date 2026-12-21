# Repository Guidelines

Read the [agent handoff](doc/development/agent-handoff.md) for current weaknesses, code ownership suggestions and validation evidence.

## Project Scope and Structure

HELTO aims to turn sports footage into evidence-based statistics, replay, and optional coaching, starting with basketball. Read the [decision history](doc/vision/conversation.md), [architecture](doc/architecture/software-architecture.md), [capture ADR](doc/architecture/ADR-0001-native-mobile-capture.md), and [validation roadmap](doc/test/validation.md) before implementation.

M0 contains design documents in `doc/` and [visual assets](image/README.md) in `image/`. Planned modules include native clients in `app/android/` and `app/ios/`, shared rules in `core/`, schemas in `contracts/`, model adapters in `ai/`, and services in `backend/`. Start with a local-first modular monolith.

## Native Capture and Data Contracts

- Define [contracts](doc/database/contracts.md) first. For M1, build Android preview and recording with Kotlin, Compose, and CameraX. Add gallery import and fake inference adapters. Share timestamped observation contracts with iOS (Swift/AVFoundation).
- Keep buffers native. Record originals independently of inference and overlays. Drop stale analysis frames first. For [post-game fusion](doc/architecture/capture-fusion.md), keep views separate unless synchronized, calibrated, and overlapping.
- Version observations, events, statistics, and simulations. Recompute [statistics](doc/algorithm/metrics.md) deterministically from verified event revisions. Never edit totals directly. Missing evidence means `UNKNOWN`, never zero. Return null with a reason for undefined metrics. Label [simulated replay](doc/algorithm/replay.md) separately from observed footage.
- Use only authorized footage with participant consent. Keep media private by default. Never commit private media or secrets. Forbid facial identification, body-based judgments, and public youth rankings.

## Testing and Validation

Use the Gradle wrapper for Kotlin unit tests, Android builds and lint. See the [Android guide](app/android/README.md). Write a failing test, implement, then refactor. Name tests by behavior, e.g. `recordingSurvivesInferenceFailure`. Cover permissions, lifecycle interruptions, and contract parity. Split golden videos by match, team, and venue. Report coverage and rejections. Reliable 60-minute recording and ≥95% supported-shot precision and recall are proposed targets.

## Documentation and Style

Match nearby indentation, kebab-case filenames, and `snake_case` fields. Follow [HELTO branding](doc/brand/brand.md) and [accessible mobile flows](doc/ui-ux/mobile.md). Verify [market assumptions](doc/business/market.md), [competitor comparisons](doc/business/competitors.md), and [vision research](doc/research/vision.md) before citing them as findings.

When archiving design conversations, follow the [architecture](doc/architecture/mobile-architecture-original.md) and [brand](doc/brand/heros-vs-helto-original.md) records. Preserve detailed wording, rationale, examples, comparison tables, numeric targets, alternatives, and diagrams in separate `*-original.md` files. Link them from the summary index. Preserve original assets byte-for-byte. Restore unexportable tables and diagrams using Markdown, Mermaid, or SVG. Label reconstructions, disclose gaps, mark partial archives, and verify new files on `main`.

## Commits and Pull Requests

Review files with `git status --short` and check whitespace with `git diff --check HEAD`. Preview diagrams and check links. Use imperative subjects like `docs: clarify recording targets`. Describe rationale, related issues, checks performed, and limitations.
