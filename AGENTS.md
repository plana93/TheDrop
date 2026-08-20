# TheDrop repository instructions

## Canonical context

- Read `docs/01_VISIONE_PRODOTTO.md` before product or feature decisions.
- Read `docs/02_ESPERIENZA_ED_EFFETTI.md` before UI, interaction, animation, or design work.
- Read `docs/03_STATO_TECNICO_E_ROADMAP.md` before architecture, media, ML, or dependency work.
- Read `docs/04_UX_PSICOLOGIA_COGNITIVA` before UI/interaction decisions that are ambiguous or gesture-related — it is the applied cognitive-psychology/UX-law reference (Fitts, Hick, Miller, direct manipulation, gesture discoverability) that `docs/02` decisions get checked against.
- The product name is **TheDrop**. Do not use Detrop, The Drop, Urban Camera, or pose_detection as the user-facing brand.

## Product invariants

- TheDrop is an import-first on-device audiovisual editor, not a social network.
- The defining interaction is a time envelope (Drop Curve) that modulates filter energy/speed.
- Keep preview timing and export timing semantically identical; preview may lower quality for fluidity.
- Preserve source aspect ratio and orientation unless the user explicitly changes them.
- Export runs in the background, is observable and cancellable, and publishes only validated output.
- Keep source audio optional and the watermark optional.
- Use progressive disclosure: immediate presets first, deep per-filter controls second.

## Engineering agreements

- Prefer maintained Android/Jetpack libraries over custom codecs, muxers, schedulers, databases, image loaders, or ML wrappers.
- For media editing, evaluate Media3 before writing `MediaCodec`, `MediaMuxer`, EGL, or `MediaRecorder` infrastructure.
- For persistent background export use WorkManager or document why platform constraints require a direct foreground service.
- Do not add a dependency without a concrete caller, license review, compatibility check, and focused test.
- Keep creative state in an immutable project model. Do not introduce new global mutable filter state.
- Evaluate animation and modulation from presentation timestamps, not frame counters or wall-clock sleeps.
- Keep all inference and media processing on-device unless the founder changes this requirement.
- Preserve unrelated work in this currently dirty repository.

## Validation

- Run the narrowest relevant Gradle tests after Kotlin or resource changes.
- For export changes, validate container, tracks, duration, monotonic PTS, sample frame decoding, dimensions/orientation, and audio policy.
- A non-empty MP4 or readable metadata duration alone is not a passing export test.
- Test cancellation and ensure failed or cancelled output is not published to MediaStore.

## Agent routing

- Delegate product-scope audits to `product_guardian`.
- Delegate Android architecture and library migration to `android_media_architect`.
- Delegate neo-brutalist UI work to `visual_design_engineer`.
- Delegate export regression analysis to `export_qa`.
- Delegate dependency/API research to `android_dependency_researcher`.
- Prefer parallel agents for independent read-only analysis; keep overlapping code edits sequential.

## Code review rules

- Flag preview/export behavior drift, frame-count-based timing, unbounded bitmap accumulation, work on the main thread, leaked media handles, and publication of unvalidated output.
- Flag generic Material styling that ignores the TheDrop visual system when the change is product-facing.
- Flag scope that turns TheDrop into a feed, social graph, or cloud-dependent editor.
