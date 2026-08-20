---
name: build-android-media-pipeline
description: Build or refactor TheDrop's Android import, playback, timestamp-based filter modulation, pose processing, audio policy, background job, and media export pipeline. Use for Media3, ExoPlayer, Transformer, WorkManager, Room, MediaPipe, URI handling, timeline evaluation, preview/export parity, performance, or replacing custom MediaRecorder/EGL code; do not use for product positioning or visual-only changes.
---

# Build the Android media pipeline

1. Read `docs/03_STATO_TECNICO_E_ROADMAP.md` and `references/library-strategy.md`.
2. Trace the current source URI, project state, playback clock, filter state, inference, rendering, encoder, and MediaStore paths before editing.
3. Introduce an immutable `EditProject` seam before replacing subsystems. Preview and export must consume the same project snapshot.
4. Evaluate modulation by presentation timestamp. Keep control points normalized and interpolation deterministic; never use `Thread.sleep`, frame counters, or wall time as creative time.
5. Prefer Media3 playback/Transformer and custom GL effects over manual frame extraction and accumulated bitmap lists.
6. Persist URI permission and job inputs before background execution. Use a temporary output and publish atomically only after validation.
7. Use WorkManager unique work, foreground progress, cooperative cancellation, and deterministic cleanup for export jobs.
8. Add one dependency at a time only with a caller, compatibility/license check, fixture, and focused test.
9. Preserve source dimensions/orientation and explicit audio policy. Record any device fallback in the result.
10. Run export verification through `$verify-android-export` before declaring completion.

Prefer incremental vertical slices: one fixture, one filter, preview, export, validation, then expand.
