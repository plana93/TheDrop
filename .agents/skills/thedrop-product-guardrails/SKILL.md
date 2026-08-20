---
name: thedrop-product-guardrails
description: Keep TheDrop product proposals, requirements, PRDs, features, and scope decisions aligned with its canonical import-first audiovisual editor vision. Use for feature planning, roadmap changes, MVP decisions, product copy, prioritization, or reviewing whether an idea belongs in TheDrop; do not use for purely mechanical Android fixes.
---

# TheDrop product guardrails

1. Read `docs/01_VISIONE_PRODOTTO.md` and the relevant open decisions in `docs/04_DOMANDE_PER_MIGLIORARE_L_IDEA.md`.
2. Classify each requested change as MVP, post-MVP creative depth, research, or out of scope.
3. Check the change against the product invariants:
   - import-first creation tool, not social network;
   - Drop Curve as defining interaction;
   - on-device processing;
   - preview fluidity and export fidelity;
   - source-respecting output, optional audio and watermark;
   - immediate presets with progressive disclosure.
4. Identify any founder decision required. Do not silently turn an open question into a requirement.
5. Produce a compact feature contract: user outcome, entry point, happy path, states/errors, acceptance criteria, telemetry-free validation, and explicit non-goals.
6. Update the canonical documents only when the user has made a durable decision.

For a repeatable review format, read `references/feature-review.md`.
