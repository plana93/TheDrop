---
name: verify-android-export
description: Diagnose and verify TheDrop Android photo/video exports with structural, timing, decoding, audio, fidelity, MediaStore, background, and cancellation checks. Use when an export is implemented, changed, slow, corrupt, zero-duration, missing frames/audio, visually divergent, device-specific, or needs an automated anti-regression pipeline; do not use for UI-only work.
---

# Verify Android export

1. Read `docs/03_STATO_TECNICO_E_ROADMAP.md` and `references/export-contract.md`.
2. Capture the project snapshot, input metadata, expected output contract, device/API, exporter version, logs, and produced file.
3. Reproduce with the smallest deterministic fixture before testing large user media.
4. Validate in layers:
   - worker state, progress and cancellation;
   - temporary file lifecycle and MediaStore publication;
   - container and track discovery;
   - duration and monotonically increasing sample timestamps;
   - actual decoding of first, middle and last representative frames;
   - dimensions, rotation, aspect ratio and audio policy;
   - filter order, seed, Drop Curve timing and preview/export semantics.
5. Classify the failure as input/URI, timeline, inference, render, encode, mux, publication, lifecycle, resource pressure, or device fallback.
6. Add a regression test at the lowest layer that catches the failure. Do not accept file size or metadata duration as sufficient evidence.
7. Report exact evidence, remaining device risk, and cleanup behavior.

Use `ffprobe` in CI when available as an independent check, while keeping on-device instrumentation based on Android media APIs.
