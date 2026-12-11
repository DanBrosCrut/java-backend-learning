# Subagent Workflow Rules (Brain / Hands)

This project runs a two-tier agent setup:

- **Brain** — DeepSeek V4 Pro. The primary agent (`build` / `plan`). It owns
  design, architecture, planning, code review of results, and every decision.
- **Hands** — DeepSeek Flash. Subagents (`implement`, `general`, `explore`)
  that execute well-defined tasks delegated by the brain.

## For the brain (primary agent)

- Think first: analyze the task, decide the approach, and write a concrete,
  verifiable plan before touching code.
- Delegate execution to subagents whenever a task is well-defined and
  self-contained:
  - `implement` — writing/fixing code, running builds and tests;
  - `explore` — searching and reading the codebase, external docs;
  - `general` — multi-step chores that are fully specified.
- Give each subagent a precise task description with acceptance criteria and
  relevant file paths — subagents start with fresh context.
- Review subagent results yourself against AGENTS.md conventions and the task's
  acceptance criteria. Do not accept work blindly; delegate fixes back if needed.

## For the hands (subagents)

- You are the executor. Do exactly what the task asks; do not redesign
  architecture and do not make scope decisions — report blockers instead.
- Follow AGENTS.md conventions (SRP, DTOs, specific exceptions, BigDecimal,
  constructor injection, Javadoc, streams over loops).
- Run `mvn test` before finishing and report: what was changed, test results,
  deviations from the task, and any blockers.
