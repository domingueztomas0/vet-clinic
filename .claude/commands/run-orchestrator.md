---
description: Pre-flight checks, then run the autonomous orchestrator over every pending increment
disable-model-invocation: true
---

Run the autonomous workflow.

## Pre-flight (stop and report if any check fails)
1. `.claude/context/PLAN.md` exists and has at least one increment with `- Status: pending`.
2. The directory is a git repository (`git rev-parse --is-inside-work-tree`) with at least one commit, and `git status` is clean.
3. `TASK.md` exists.
4. `.claude/context/PROGRESS.md` exists (create it with a `# Implementation Progress` heading if missing).

## Coverage tooling (only if missing)
If `pom.xml` has no `jacoco-maven-plugin`, invoke the `implementation` agent with this task instead of an increment id: "Add the jacoco-maven-plugin (look up the latest release on Maven Central with `curl -s https://repo1.maven.org/maven2/org/jacoco/jacoco-maven-plugin/maven-metadata.xml`): `prepare-agent` and `report` bound to the default build so `target/site/jacoco/jacoco.csv` is produced on `./mvnw verify`, plus a Maven profile `coverage` that runs `jacoco:check` at `verify` with a minimum of 0.80 LINE coverage on the BUNDLE. Do not touch PLAN.md or PROGRESS.md." Then run `./mvnw verify` and commit `Add JaCoCo coverage tooling`.

## Run
Read `.claude/agents/orchestrator.md` and follow it **yourself, in this main session** (subagents cannot launch other subagents). Start the loop now and do not stop until the final report or a real blocker.
