# Capture quality & multi-camera
FIBA court approx 28×15m, ball diameter ~0.24m. Equal-depth projected pixels ≈ horizontal pixels×object width/covered width. At 28m FHD ball 16.5px, 4K 32.9px, 8K 65.8px; input resized to 640px ~5.5px. Perspective, compression, blur, light, distortion and occlusion worsen detail. ROI/tiling can help, but unseen events remain unknown.
| Mode | Benefit | Failure |
|---|---|---|
| narrow fixed | detail | outside frame |
| ultrawide | coverage | low usable pixels/distortion |
| two half courts | detail | sync and ID boundary |
| gimbal | follows action | off-ball absent |
| multiple fixed | redundancy | setup/cost |
Quality gate per interval/feature: court/rim coverage, usable ball/player pixels, sharpness, lighting/noise, frame gaps, occlusion, calibration residual, ID continuity. SUPPORTED/PARTIAL/UNSUPPORTED + reason + uncertainty + interval. Learn thresholds from labelled footage; risk-coverage and rejection reporting. Warn before/during/after. Preserve original regardless. Never treat missing as zero. [Capture schematic](../../image/architecture/capture.svg).
Fusion: explicit consented session join. Separate local recordings. global_t=a*local_pts+b with offset/drift and residual; shared observable signals, reject incompatible sources. Lens calibration, court homography for floor points, not airborne ball. Dynamic camera time-varying calibration. 3D triangulate only synchronized calibrated overlapping views, quantify uncertainty. Cross-camera gated association time/location/appearance plus confirmed identity; unresolved separate. Preserve source observations. Offline first, live later. Real camera angle switch/crop vs explicitly synthetic novel view. No assumption DJI SDK or multi-device sync from single-device API.
