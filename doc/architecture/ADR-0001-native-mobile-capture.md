# ADR-0001 — Native-first mobile capture

- Status: Accepted as initial design direction; subject to device benchmarks
- Date: 2026-12-13
- Product: HELTO — Be the protagonist.

## Context
HELTO turns ordinary sports video into observable game data, optional replay coaching, and personal progress. The mobile application is the primary product, not a web application. Camera access is through public operating-system APIs, not root access or control of the system camera app. Android and iOS are both target platforms.

## Decision
- Start with Android: Kotlin, Jetpack Compose, CameraX (Preview, VideoCapture, ImageAnalysis), Camera2 only when measured requirements demand lower-level control.
- Keep iOS a first-class architecture target: Swift, SwiftUI, AVFoundation, Core ML/Metal as appropriate.
- Keep frame handling and capture lifecycle native. Do not pass raw frames through a JavaScript/Dart UI bridge. A cross-platform UI or shared business layer may be evaluated after the capture spike; do not introduce it prematurely.
- Separate camera capture, media decoding, inference, observation, overlay rendering and recording. Use capability negotiation, not a fixed promise of 4K/60 fps plus inference on every handset.
- Begin with Python/PyTorch experiments on desktop/server and export only proven models to an appropriate mobile runtime (LiteRT, Core ML or ONNX Runtime); benchmark operator support and accuracy. Do not require C++ until a shared compute hot path warrants it.
- Support both stored videos and live camera sessions through a shared observation contract. Web is optional for administrative or read-only use, never the required capture client.

## Data flow
Native camera or file decoder -> timestamped frame source -> quality gate -> detector/tracker -> observations -> native overlay renderer.
Original recording branches independently to local storage -> resumable upload -> offline analysis -> reviewed event log -> deterministic statistics and replay timeline.
Coach reads verified observations and evidence clips; simulated alternatives are explicitly marked, never substituted for observed events.

## Frame and observation contract
Frame metadata: session_id, source_id, frame_id, capture_monotonic_ns, media_pts_us, dimensions, rotation, crop, mirror, intrinsics when available, calibration_id, pixel format. Frame buffers stay process-local; define explicit ownership, release and backpressure.
Observation metadata: schema_version, source_id, track_id (session scoped), timestamp, geometry, confidence, model_version, coordinate_space, evidence reference, visibility and uncertainty. Track identity is not user identity until confirmed. Missing evidence means UNKNOWN, not zero or a fabricated event.

## Multiple devices
Each participant explicitly joins a consented session and records locally. Shared session IDs do not imply synchronized clocks. Estimate inter-device clock offset and drift from synchronization signals and overlapping observable events; preserve timing uncertainty. Calibrate each camera into a common court coordinate system, account for distortion, and fuse only compatible overlapping observations. Without adequate overlap or calibration, keep separate views. Start with post-game fusion; real-time fusion is a separate milestone. CameraX concurrent cameras and AVCaptureMultiCamSession concern cameras on a single device, not networked camera synchronization.

## Reliability and privacy
Recording takes priority over inference. Use a bounded latest-frame queue; track dropped analysis frames separately from recording gaps. Monitor temperature, battery, memory, storage, throughput and thermal degradation; stop or reduce analysis safely. Do not promise background capture across OS versions. Camera permissions, participant consent, private-by-default videos, retention/deletion and access controls are required. Do not perform facial identification; user selects a track and may correct it. No unconsented third-party video ingestion.

## Milestones and acceptance
1. Android capture spike: preview + record + timestamped analysis; gallery import; permissions and lifecycle tests.
2. Live overlay: touch-to-select track, coordinate transform tests, uncertainty/occlusion state, record without overlay baked into original.
3. Replay: seek by media PTS, deterministic evidence-linked events, user-requested coaching, explicit observed vs simulated labels.
4. Multi-device post-game fusion: same-session pairing, clock offset/drift, calibration, overlap tests, graceful failure.
5. iOS parity: implement the same contracts, compare frame timing, recording integrity, model output and UI behavior on physical devices.
6. Measure 60-minute capture stability, sustained frame rate, overlay latency p50/p95, battery drain, thermal throttling, recording gaps and review time. Targets must be measured on low/mid/high-tier devices before release; no universal performance promises.

## Rejected alternatives
- Browser-first capture: technically feasible through getUserMedia but insufficient predictable control for the long-term capture requirements.
- Android-only architecture: conflicts with the iOS/Android distribution goal.
- Full raw frame transfer over cross-platform UI bridges: avoid unnecessary copying.
- Dedicated custom hardware at launch: contradicts software-only validation.
- Complex distributed backend before recording and analysis reliability are proven.

## References
- https://developer.android.com/media/camera/camerax/analyze
- https://developer.android.com/media/camera/camerax/architecture
- https://developer.android.com/media/camera/camera2/capture-sessions-requests
- https://developer.apple.com/documentation/avfoundation/avcapturevideodataoutput
- https://developer.apple.com/documentation/avfoundation/avcapturemulticamsession
- https://developer.apple.com/documentation/arkit/arframe
- https://developer.mozilla.org/en-US/docs/Web/API/MediaDevices/getUserMedia

This ADR is a design record, not a claim that any mobile application, model, or benchmark has already been implemented.
