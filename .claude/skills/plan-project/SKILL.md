---
name: plan-project
description: Creates or regenerates .claude/context/PLAN.md from TASK.md by delegating to the planner agent. Use when the user asks to plan the project.
---

# Plan project

Follow these steps in order:

1. Check that `TASK.md` exists at the repository root.
   - If it does not exist, stop and tell the user: "TASK.md not found. Write the requirements first." Do not create a plan.
   - If it exists but is empty or has no acceptance criteria section, stop and tell the user what is missing.
2. Delegate the planning to the `planner` subagent. Tell it to read `TASK.md`, inspect the repository and write the plan to `.claude/context/PLAN.md`. Do not write the plan yourself.
3. When the planner finishes, confirm that `.claude/context/PLAN.md` was created and show the user the planner's summary: number of increments, assumptions, and unmapped requirements.
