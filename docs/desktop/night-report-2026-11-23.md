# Desktop night report, 23 November 2026

Run by Claude under the owner's executive control (granted 01:05 until 08:00), alongside phone night
(`artifacts/device/night-2026-11-22`). Plan: [night-plan-2026-11-23.md](night-plan-2026-11-23.md). Base `88b3416a`.

## Start

- Started 01:10 (+05:30).
- Baseline: `parity-register.py --coverage-only` reports 43 unfinished rows (290 Android files, none missing). `drift-report.py`: 0 drifted of 363 watched pairs.
- Phone night's Gradle-heavy `kyant-bench` runs 02:25–03:20; heavy desktop builds stay out of that window.

## Stages

| Stage | Commit | Result |
| --- | --- | --- |
| 0 Preflight | (this commit) | Baselines recorded |
