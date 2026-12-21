---
name: private-sync
description: "Manual only: run when the operator explicitly invokes it; never invoke on your own. Commit, rebase and push the private overlay in private/."
disable-model-invocation: true
---

# Private overlay sync

Run only on explicit operator invocation, never automatically after edits, at handoff
or before worktree removal.

`private/` is a separate Git repository. Task files (`docs/tasks/`) are committed to its
default branch by this skill. Changes to its `AGENTS.md`, other rules or configuration go
through a pull request in that repository and are never committed here.

Commits already on the local default branch are correct: push them with yours and do not
ask about them. Ask only about uncommitted paths.

1. `git -C private fetch`; report behind/ahead, the current branch and
   `git -C private status --short`. If the current branch is not the default branch, stop
   and ask.
2. Classify each uncommitted path: **task** (under `docs/tasks/`), **rule** (`AGENTS.md`,
   other rules, scripts, configuration) or **unclear**.
3. Commit task paths by explicit path (`git -C private add -- PATH...`, never `-A`).
   Subject: the substance; body: affected tasks and public PRs.
4. List rule and unclear paths and ask once; leave them uncommitted.
5. If `git -C private status --porcelain --untracked-files=all` is empty, run
   `git -C private -c rebase.autoStash=false pull --rebase --no-autostash`, then
   `git -C private push`. Otherwise push only if the remaining paths do not block the
   rebase, and report them. On rebase conflict, abort and ask; on push rejection, stop
   and ask. Never `--force` or rewrite pushed history; never stash, move or discard paths.
6. Report what was pushed and what was left uncommitted.

Before removing a worktree that contains `private/`, have the operator invoke this skill:
`git worktree remove` deletes it silently, including unpushed commits.
