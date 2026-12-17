---
description: Implement one increment of context/PLAN.md with the implementation agent
argument-hint: <increment number>
disable-model-invocation: true
---

Implement increment number: $ARGUMENTS

Follow these steps in order:

1. Validate the argument. If it is empty or not a number, stop and tell the user: "Usage: /implement-increment <number>".
2. Normalize it to an increment id with two digits: `1` becomes `INC-01`, `12` becomes `INC-12`.
3. Read `context/PLAN.md` and find that increment's section. If it does not exist, stop and say so.
4. Check that its status is `pending`. If it is `completed` (or anything else), stop and tell the user its current status.
5. Read its `Depends on` line. Every increment listed there must have `Status: completed`. If any is not completed, stop and list which ones are missing.
6. Delegate to the `implementation` subagent, passing the increment id. Do not implement anything yourself.
7. When the agent finishes, show its report and remind the user to review `git diff` and the test results before running the next increment.
