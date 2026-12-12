# SW Architecture v0.1
Native-first, modular monolith, contract-driven, model-agnostic, local-first.
```mermaid
flowchart TD
 A[Android CameraX] --> F[Native Frame Source]
 I[iOS AVFoundation] --> F
 G[Gallery Decoder] --> F
 F --> P[Preview]
 F --> R[Original Recording]
 F --> Q[Quality Gate]
 Q --> D[Detector Tracker Adapters]
 D --> O[Observations]
 O --> L[Native AR Overlay]
 R --> U[Optional Resumable Upload]
 U --> W[Offline Analysis]
 W --> O
 O --> M[Calibration and Fusion]
 M --> E[Candidate Events]
 O --> E
 E --> V[Verified Event Revisions]
 V --> S[Stats and Rating]
 V --> T[Evidence Timeline]
 T --> C[Replay Coach]
 T --> H[POTG Studio]
 S --> N[Personal Twin]
 C --> N
```
| Module | Responsibility |
|---|---|
| app/android | Kotlin, Compose, CameraX, Camera2 optional, native buffers, renderer |
| app/ios | Swift, SwiftUI, AVFoundation, Core ML, Metal |
| core | pure geometry,time,tracking,calibration,fusion,rules,statistics |
| ai | Python/PyTorch model experiments, adapters, vision, reasoning, simulation |
| backend | session, consent, media, job, evidence, event, coach API |
| contracts | frame, observation, event, world_state schema and fixtures |
| benchmark/dataset/test | held-out labels, capture, accuracy, cost, device tests |
Native frame path avoids JS/Dart bridge. LiteRT/Core ML/ONNX candidates, C++ only measured hotspots. ARCore/ARKit optional for spatial anchoring; 2D overlay does not require AR SDK. SQLite/local files first; FastAPI/Postgres/object store only when needed. No premature Kafka/Kubernetes. Web optional noncapture interface.
Interfaces: FrameSource.start/stop/frames; QualityGate.assess; Perception.detect; Tracker.select/update; Fusion.associate; EventEngine.infer; Review.revise; Stats.project; Coach.answer; Studio.render. Version/time/space/evidence/uncertainty explicit. Frame buffers process-local with ownership. Latest-frame bounded analysis queue; recording independent, separate frame drop counts. Rotation/crop/mirror/aspect transform reversible.
Capture state IDLE -> PERMISSION -> CONFIGURED -> RECORDING -> FINALIZING -> SAVED or RECOVERABLE_ERROR. Handle permission, thermal, disk-full, network, app interruptions, orphan recovery. Reduce AI before recording. No background guarantee. Goal recording 30fps (60 optional), analysis 5–15fps detection, tracking 15–30fps, render up to60; measure physical devices.
Offline worker idempotent by input hash+model+config; bounded retries, cancellation, atomic publication, PENDING/RUNNING/REVIEW_REQUIRED/COMPLETE/REJECTED/FAILED/CANCELLED. Versioned projections from verified event revisions. CI unit/contracts/integration, GPU benchmark separate, device parity, signed uploads, scoped auth, quotas, logging, rollback.
Target folders app/android, app/ios, core/{geometry,time,tracking,calibration,fusion,rules,statistics,simulation}, ai/{vision,perception,reasoning,world_model,coach,evaluation}, backend/{api,session,media,player,event,worker}, contracts, benchmark, dataset, test. Proposed, not implemented.
