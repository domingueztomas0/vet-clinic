---
name: generate-changelog
description: Generates or updates CHANGELOG.md from the git history and .claude/context/PROGRESS.md after the orchestrator finishes all increments.
---

# Generate changelog

1. Read `git log --oneline` and `.claude/context/PROGRESS.md`.
2. Write `CHANGELOG.md` in "Keep a Changelog" style with one release section `## [0.1.0] - <today>` and the subsections **Added**, **Changed**, **Fixed** and **Security**.
3. Group by feature, not by commit: authentication and roles, owners and pets, catalog, search, appointments and state machine, line items and payments, audit log, history.
4. Each bullet is one plain sentence about user-visible behavior, referencing increment ids in parentheses, for example `- Appointment lifecycle with guarded transitions and audited rollbacks (INC-10, INC-11).`
5. Add a short **Known limitations** section from the PROGRESS.md notes.
6. Only describe what PROGRESS.md and the commits show; never invent features.
