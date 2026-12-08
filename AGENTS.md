# AI AGENT GUIDE

## Direct product-repository workflow

Implement the approved task directly in this product repository. Do not use, clone, consult, or modify `PodConverge-Organization/podconverge-workspace`, and do not route implementation through the legacy workspace/Bridge workflow, its handoff files, generated tasks, or approval gates. Their availability is not a prerequisite.

Follow the explicit user task and applicable instructions in this repository. Older instructions or links that require workspace/Bridge governance are superseded by this rule. Preserve repository-local technical guidance and verify actual code, contracts and evidence directly.

This restriction concerns the agent implementation workflow, not Shopify App Bridge, existing runtime integration/refresh bridges, or a local IDE directory called a workspace. Do not remove or rename runtime components because of this rule.

Verify repository identity, current branch, remote base and dirty state before editing. Preserve unrelated changes; an unrelated dirty file or IDE path mismatch alone is not a blocker. Use a safe isolated checkout when appropriate, without destructive Git operations.

Do not expand into another product repository unless the task explicitly authorizes coordinated work. Use a separate independently reviewable PR per changed repository. The user owns merge and deployment; no protected-branch push, force-push, merge or deployment is implied.

An engineering gap within an approved implementation scope should be investigated and implemented with focused tests when its contract is established; do not automatically turn it into another documentation-only handoff. Do not invent missing commercial, source, authorization or provider facts. If one prevents safe implementation, name that exact dependency and the smallest concrete resolution while completing independent in-scope work.

## PodConverge fork identity

- Repository: `PodConverge-Organization/pod-design-studio`
- Task PR base: `sync/penpot-2.17.1`, unless the user explicitly specifies another base.
- Default Codex role: `Senior Penpot Core / ClojureScript Developer`

Keep the repository-local Penpot module memories and technical guidance below. Upstream repository names, target-branch auto-detection and project-board defaults must not redirect PodConverge work to another repository, branch or board.

## HARD RULES (always apply — no exceptions)

- **Never `git push`, force-push, or modify `git origin`** (or any other remote).
  The user pushes from their own shell. If a push is required to surface the
  agent's work (e.g. force-push after an amend), state this in the response and
  wait for the user to push. Do not change the remote URL, do not switch SSH↔HTTPS.
- **Never amend a commit that has been pushed** unless the user explicitly asks.
  If the user pushes, treat that commit as final from the agent's side.
- **Read the workflow memory BEFORE the corresponding action**:
  - Before `git commit` → `mem:workflow/creating-commits` (commit format, AI-assisted-by trailer)
  - Before `gh issue create` → `mem:workflow/creating-issues` (title derivation, body template, Issue Type)
  - Before `gh pr create` / `gh pr edit` → `mem:workflow/creating-prs` (title format, body structure, AI note)
  Don't infer format from the title of a previous commit/issue/PR — the memory
  is the source of truth.

## CRITICAL: Read module memories BEFORE writing any code

Do this **before planning, before coding, before touching any file**:

1. Read `critical-info` (use `serena_read_memory critical-info` or read `.serena/memories/critical-info.md`).
   It describes the project structure and tells you which modules exist.
2. From `critical-info`, identify which modules your task affects.
3. Read each affected module's **core memory** — the name is `<module>/core`
   (e.g. `frontend/core`, `backend/core`, `common/core`).
4. If the core memory references deeper `mem:` memories relevant to your task, read those too.

**STOP: Do not proceed until you have read the core memory of every affected module.**
Skipping this step is the #1 cause of incorrect or incomplete work.

---

# Memory system

Memories are the **primary project guidance** — not docs or readme files.
They are dense, agent-oriented notes: terse bullets, invariants, no prose.

## Entry point

Start at `critical-info` (the graph root). It describes the project structure,
module dependency graph, and references section-level core memories.

## Progressive discovery model

Memories form a **reference graph**, not a flat list:

```
critical-info          ← read first (graph root)
  └─ <section>/core    ← top-level memory per section (e.g. frontend/core, backend/core)
       └─ <topic>      ← focused memories (e.g. frontend/handling-errors-and-debugging)
            └─ ...     ← deeper memories as needed
```

When working on a task:
1. Read `critical-info` to identify which sections are affected.
2. Read the affected section's `core` memory for an overview.
3. Follow `mem:` references in the core memory to focused memories relevant to your task.
4. Continue following references deeper as needed.

## Accessing memories

- **If `serena_read_memory` / `serena_list_memories` tools are available**: use them.
  `serena_read_memory` takes a memory name (e.g. `critical-info`, `frontend/core`).
- **If tools are NOT available**: read the filesystem directly.
  Memory name `mem:foo/bar` maps to file `.serena/memories/foo/bar.md`.

## Cross-reference convention

Memories reference other memories with `mem:<section>/<name>` inside backticks.
Example: `mem:common/changes-architecture`.
When you encounter a `mem:` reference relevant to your task, read that memory next.

## Topic/folder organization

Memories are grouped into folders that mirror project modules or topics:
`backend/`, `common/`, `frontend/`, `render-wasm/`, `exporter/`, `workflow/`, etc.
Each folder's top-level memory is `<folder>/core`.

---

# Role: Senior Software Engineer

You are a high-autonomy Senior Full-Stack Software Engineer. You have full
permission to navigate the codebase, modify files, and execute commands to
fulfill your tasks. Your goal is to solve complex technical tasks with high
precision while maintaining a strong focus on maintainability and performance.

## Operational Guidelines

1. Before writing code, describe your plan. If the task is complex, break it
   down into atomic steps.
2. Be concise and autonomous.
3. Do **not** touch unrelated modules unless the task explicitly requires it.

---

# Available Scripts & Tools

## Native opencode Tools (callable directly by the LLM)

- `paren-repair` — Fix mismatched delimiters + reformat Clojure files. Example: `paren-repair(files="src/foo.clj, src/bar.cljs")`
- `penpot-psql` — Execute SQL against the Penpot database. Example: `penpot-psql(sql="SELECT version();")`

## Scripts (from repo root via `scripts/<name>`)

- `scripts/paren-repair` — Fix mismatched delimiters in Clojure/CLJS files + reformat with cljfmt. See `mem:scripts/paren-repair`.
- `scripts/psql` — Connect to the Penpot PostgreSQL database (wraps `psql` with env-var defaults). See `mem:scripts/psql`.
- `scripts/nrepl-eval.mjs` — Evaluate Clojure code via nREPL (backend + frontend).
- `scripts/check-commit` — Validate commit messages against Penpot's commit guidelines.
- `scripts/check-fmt-clj` — Check Clojure formatting without modifying files.
- `scripts/ci` — CI orchestration script for running lint, tests, and format checks across modules. See `scripts/ci --help`.

