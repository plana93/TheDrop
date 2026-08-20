---
name: design-thedrop-brutalist-ui
description: Design, implement, or review TheDrop Android UI using its editorial neo-brutalist visual system and progressive-disclosure interaction model. Use for Compose/XML screens, editor hierarchy, Drop Curve controls, filter panels, motion, typography, colors, onboarding, export queue, or visual QA; do not use for backend-only or codec-only changes.
---

# Design TheDrop Android UI

1. Read `docs/02_ESPERIENZA_ED_EFFETTI.md`. For brand-impacting work also read `docs/01_VISIONE_PRODOTTO.md`.
2. Inspect the current screen and theme before choosing Compose or XML. Migrate incrementally unless the task explicitly owns a full screen.
3. Establish hierarchy in this order: media/canvas, transport, Drop Curve, filter stack, export/queue.
4. Show preset and energy controls first. Put per-filter parameters and technical controls behind progressive disclosure.
5. Use visible grids, borders, indexes, mono data labels, hard offset shadows, dominant typography, and at most two signal colors per scene.
6. Avoid generic Material presentation, cosmetic gradients, pervasive glow, soft card stacks, random decoration, and animation that competes with preview FPS.
7. Keep one dominant action per state and label unfamiliar controls. Treat tutorials as reinforcement, not as a substitute for readable UI.
8. Verify empty, loading, playing, paused, exporting, failed, cancelled, and no-pose states.
9. Check small/large phone widths, system insets, source aspect ratios, touch targets, contrast, and reduced-motion-safe final states.

Use `references/android-visual-checklist.md` during implementation or review.
