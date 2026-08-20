# TheDrop

**TheDrop** is an Android app for audiovisual creation at the intersection of urban culture, music, and on-device AI. It treats a photo or video not as something you just look at, but as something you touch, layer, and perform — pose-driven effects, hand-drawn energy curves, and recorded motion, all processed on-device.

> Turn a moment into a drop.

---

## What it does

- **Layer-based editor** — stack multiple layers, each with its own ordered filter chain. The same filter type can be added more than once, each instance fully independent (its own parameters, its own animation curve, its own on-canvas position).
- **Drop Curve** — a hand-drawn energy-over-time curve drives how intensely every filter behaves across the clip, both a master curve and one per filter instance, evaluated identically in preview and in export.
- **On-device pose detection, ROI-scoped** — a TFLite MoveNet model detects human pose without any network call. Filters that need pose can be restricted to a region of the frame (full frame / left / right / custom rect); the model analyzes *inside* that region rather than the whole frame, so two instances of the same filter with different regions can track two different people independently.
- **Recorded motion** — drag a filter across the canvas while recording and it replays that exact performance during playback and export, driven by the same presentation-timestamp clock as everything else.
- **A growing filter library** — pose-driven effects (animated skeleton, glow dots, urban boxes), classic color grading (black & white, duotone, posterize, color balance), generative distortion (wave, pixelate, glitch, noise, scanlines), and animatable text overlays — all built on one shared filter architecture (instance → parameters → curve → layer → optional recorded motion), not a pile of one-off effects.
- **Undo/redo**, an editor-wide project model, and a live-updating parameter preview that renders against the project's own current frame.
- **A home screen that reacts to touch** — idle ambient drift, and a real water-ripple deformation (AGSL `RuntimeShader` on Android 13+, with a graceful fallback below that) that follows your finger and dissipates.

Everything renders and exports fully on-device — no cloud processing, no account.

## Status

Actively in development. The engine — layers, per-instance filters, the Drop Curve, ROI-scoped pose detection, undo/redo — is built and covered by an extensive on-device test suite. Export currently goes through a `MediaRecorder`-based pipeline; a migration to Media3 Transformer (for guaranteed preview/export parity on every filter, not just the ones already ported) is tracked but not yet the default path.

For the full technical state, the architecture, and the roadmap — including what's explicitly *not* built yet and why — see [`docs/03_STATO_TECNICO_E_ROADMAP.md`](docs/03_STATO_TECNICO_E_ROADMAP.md) (Italian; it's the project's own running engineering log, kept current rather than aspirational).

## Tech stack

- **Kotlin**, minSdk 24 / target & compile SDK 34
- **Jetpack Compose** for the home screen, classic Android Views + Canvas for the editor
- **TensorFlow Lite** (MoveNet Lightning, single-pose) for on-device pose detection
- **AGSL (`RuntimeShader`)** for the home screen's water-ripple effect, gated to Android 13+
- **CameraX** / `MediaRecorder` for capture and export; a **Media3 Transformer** migration is in progress
- Gradle 8.7, AGP 8.6.0

## Building

```bash
git clone https://github.com/plana93/TheDrop.git
cd TheDrop
./gradlew assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`. Open the project in Android Studio for the usual edit/run/debug loop, or drive Gradle directly:

```bash
# Unit tests (JVM)
./gradlew testDebugUnitTest

# Instrumented tests (needs a connected device or emulator)
./gradlew connectedDebugAndroidTest
```

## Project layout

```
app/src/main/java/com/programminghut/pose_detection/
├── effects/     # AdaptiveFilter and every filter implementation, FilterManager, RecordedMotion
├── project/     # EditProject (the immutable snapshot model), EditorUndoStack
├── timeline/    # DropCurve
├── ui/          # Custom views: filter params panel, curve editor, live preview
└── adapters/    # RecyclerView adapters for the filter library and active stack

docs/            # Engineering log and roadmap (docs/03 is the primary one)
```

The Kotlin package (`com.programminghut.pose_detection`) still reflects the project this was forked from; the Android `applicationId` is already `com.thedrop.urbancamera`. Renaming the package is a deliberate, not-yet-made decision (it touches every file), not an oversight.

## Built with AI-assisted iteration

TheDrop's editor architecture — the layer system, per-instance filters, ROI-scoped pose detection, the whole filter library — was built through an extended collaborative process with Claude Code, verified at every step against a real device: compile, unit tests, instrumented tests, clean-launch checks. The `.claude/`, `.agents/`, and `.codex/` directories hold the project-specific agent configuration used along the way.

## Author

**plana93** — [github.com/plana93](https://github.com/plana93)
