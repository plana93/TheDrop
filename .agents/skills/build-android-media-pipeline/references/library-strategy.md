# Library strategy

| Need | Default candidate | Guardrail |
| --- | --- | --- |
| Playback | Media3 ExoPlayer / CompositionPlayer | Replace retriever loops; use player timestamps. |
| Editing/export | Media3 Transformer + Effect + Composition | Prove a missing capability before custom codec/muxer work. |
| Background export | WorkManager CoroutineWorker | Use foreground info, progress, unique work and cooperative cancel. |
| Queue/project persistence | Room | Store state and paths, not large frames or bitmaps. |
| Pose/image/video/live | MediaPipe Tasks Vision | Wrap behind a project interface; benchmark before replacing current TFLite. |
| Thumbnails | Coil Compose | Keep full-resolution media outside the UI loader. |
| Async state | Coroutines + Flow | Do not use sleeps or unmanaged handler loops for pipeline orchestration. |
| Beat analysis later | TarsosDSP or evaluated equivalent | Spike accuracy, latency, Android compatibility and license first. |

Before adoption, verify current official release notes, min/compile SDK, AGP/Kotlin compatibility, license, transitive dependencies, APK cost, hardware fallbacks, and cancellation semantics.

Do not adopt abandoned FFmpeg Android wrappers merely to avoid learning Media3. A maintained FFmpeg distribution is acceptable only after documenting why Media3 cannot meet a concrete requirement and auditing licensing/codecs.
