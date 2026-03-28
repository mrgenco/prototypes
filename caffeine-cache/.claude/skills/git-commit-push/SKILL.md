---
name: git-commit-push
description: >
  Automates git commit and push workflows for personal projects. Use this skill whenever
  the user wants to commit changes, push to a remote repo, stage files, write commit messages,
  or perform any git versioning action. Triggers on phrases like "commit my changes",
  "push this to git", "save to repo", "commit and push", or when the user finishes a coding
  session and wants to version their work. Also trigger when the user says things like
  "I'm done with this feature" or "save my progress" in a coding context.
---

# Git Commit & Push Skill

Inspect, stage, commit, and push project changes to a remote Git repository based on the
existing `git config` in the project directory. Prioritize safety: never silently stage
sensitive files, never force-push, never amend published commits.

---

## Workflow Overview

### Step 1 — Identify the Project Root

```bash
git -C <project_path> rev-parse --show-toplevel
```

If no path is given, use the current working directory. If it is not a Git repo, stop and
tell the user clearly.

### Step 2 — Inspect State (Before Touching Anything)

Run all of these to build full context:

```bash
git status                    # staged, unstaged, untracked files
git diff                      # full unstaged diff (semantic understanding)
git diff --cached             # already-staged changes, if any
git log --oneline -5          # recent commit history for style matching
```

Look for:
- Which files changed and how (new, modified, deleted)
- **Sensitive files** in the working tree or staged area: `.env`, `*.pem`, `*.key`,
  `*secret*`, `*credential*`, `*password*`, `*.p12`, `id_rsa`, `id_ed25519`, etc.
- Whether pre-staged changes already exist that should be preserved separately
- Commit message conventions (imperative? lowercase? ticket prefix? emoji?)

### Step 3 — Flag Sensitive Files Before Staging

Before running any `git add`, check whether any file about to be staged looks sensitive:

```bash
git status --porcelain | awk '{print $2}'  # list all changed/untracked files
```

If any file name matches patterns like `.env`, `*.key`, `*secret*`, `*credentials*`, etc.:
- **Stop and warn the user explicitly.** Name the file(s).
- Ask whether to exclude them or add them to `.gitignore`.
- Only proceed after the user confirms intent.

Never silently stage files that could contain secrets.

### Step 4 — Stage the Changes

If the user specified files, stage only those:

```bash
git add <file-or-dir> [...]
```

If the user said "everything" or "all changes" and you've confirmed no sensitive files:

```bash
git add -A
```

Prefer specific paths when possible — `git add -A` is a last resort, not a default.

Confirm what's actually staged:

```bash
git diff --cached --stat
```

### Step 5 — Confirm Before Proceeding (If Pushing to main/master)

Detect the current branch:

```bash
git branch --show-current
```

If the branch is `main` or `master`, briefly confirm with the user before committing:
> "About to commit and push to `main`. Confirm?"

For feature branches, proceed without confirmation.

### Step 6 — Craft the Commit Message

Derive the commit message from the actual diff context (from Step 2). Do **not** use
generic messages like "update files" or "misc changes".

**Commit message rules:**
- First line: 50 chars max, imperative mood ("Add", "Fix", "Refactor" — not "Added")
- Match the style of the last 5 commits if a clear convention exists
- If multiple logical changes exist, use a short body (blank line after subject, then bullets)
- If a ticket/issue number is visible in branch name or recent commits, include it

**Examples:**
```
Add bulk-fetch pattern to eliminate N+1 in getList

Fix cache key collision for multi-tenant role lookups

Refactor CaffeineCacheManager config into named beans
```

### Step 7 — Commit

Commit using the repo's existing `git config` author (name + email). Do NOT add a
`Co-Authored-By` trailer — the commit author is the user, not Claude.

```bash
git commit -m "$(cat <<'EOF'
<subject line>

[optional body]
EOF
)"
```

**If the commit fails due to a pre-commit hook:**
- The commit did NOT happen — do not attempt `--amend`
- Read the hook's error output carefully
- Fix the underlying issue (lint error, format check, test failure)
- Re-stage if needed, then create a NEW commit
- Do not bypass hooks with `--no-verify` unless the user explicitly asks

### Step 8 — Determine Remote & Branch

```bash
git remote -v               # which remotes exist
git branch --show-current   # active branch
```

Push to `origin` and the current branch unless the user specifies otherwise.

### Step 9 — Push

```bash
git push origin <current-branch>
```

If the branch has no upstream tracking yet:

```bash
git push --set-upstream origin <current-branch>
```

---

## Output to the User

After a successful push, summarize concisely:

```
✅ Committed and pushed to origin/<branch>

Commit: <short SHA> — "<commit subject>"
Files changed: <N> | Insertions: +<N> | Deletions: -<N>
```

If anything fails, explain what happened and what the user should do next. Do not silently
swallow errors.

---

## Edge Cases

| Situation | Behavior |
|---|---|
| Nothing to commit | Inform the user; do not run `git commit` |
| Untracked files only | Stage and commit them; note they were previously untracked |
| Sensitive files detected | Stop, name the files, ask user to confirm or exclude |
| Push rejected (non-fast-forward) | Report the rejection; ask whether to pull+rebase first |
| Pre-commit hook fails | Fix the issue; create a NEW commit — never `--amend` |
| Detached HEAD | Warn the user; do not push without explicit confirmation |
| No remote configured | Tell the user; do not attempt push |
| Pushing to main/master | Confirm with user before proceeding |
| `.gitignore` missing entries | Suggest additions; never modify `.gitignore` silently |

---

## Hard Rules

- Never force-push (`--force` / `-f`) unless the user explicitly asks.
- Never amend a commit that has already been pushed.
- Never skip hooks (`--no-verify`) unless the user explicitly requests it.
- Never modify `git config` settings without being asked.
- Never stage sensitive-looking files without explicit user confirmation.
- In a monorepo, stage only the files the user described unless they say "everything".
