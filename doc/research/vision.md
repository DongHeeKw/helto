# Research
Requested paper: https://link.springer.com/article/10.1007/s10462-025-11344-1 — survey on sports pose estimation and tracking. Key themes from prior discussion: occlusion, variable lighting, high-speed motion, tracking consistency, edge performance and representative datasets. Read original before citing exact authors, figures or findings. No figures rehosted.
General-purpose bake-off:
- SAM 3/3.1 promptable mask and track: https://github.com/facebookresearch/sam3
- CoTracker3 arbitrary points: https://github.com/facebookresearch/co-tracker ; TAPNext https://tap-next.github.io/
- RF-DETR detection https://github.com/roboflow/rf-detr ; ByteTrack https://github.com/ifzhang/ByteTrack ; BoT-SORT; RTMPose
- OpenCV calibration; FFmpeg/PyAV decode/PTS; PyTorch research; ONNX/LiteRT/Core ML deployment; CVAT/TrackEval https://github.com/JonathonLuiten/TrackEval
- Gemini video understanding https://docs.cloud.google.com/gemini/platform/models/capabilities/video-understanding ; compare other VLMs; sampling/hallucinations/latency
- Cosmos https://research.nvidia.com/labs/cosmos-lab/ ; Genie https://deepmind.google/models/genie/ ; exploratory world models, not verified sports simulator
- Native 3D or Three.js optional visual replay, speech agent
Sports leads: Data-Driven Ghosting https://la.disneyresearch.com/publication/data-driven-ghosting/ ; TacticAI https://www.nature.com/articles/s41467-024-45965-x ; EPV Cervone et al. 2016; EAV; NBA Hawk-Eye optical multi-camera. Prior claims about newest release versions and NBA equipment require current verification. No mandatory custom training. Benchmark small ball, identity drift, latency, accuracy, rights and cost before selecting. Model and weights license separate. Rights-cleared consented footage; public YouTube is not automatic training permission. Split by game/team/venue; label uncertainty; compare HOTA/IDF1 and events. 
