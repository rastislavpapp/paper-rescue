## Agent skills

### Issue tracker

Issues and specs live in GitHub Issues for `rastislavpapp/paper-rescue`, managed with the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

The five default labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## Checking the conversion

After changing anything in `coloringpage/`, run `scripts/compare-pages` instead of viewing whole pages: images are what
fills the context.

1. Read the printed report. Nothing changed: done.
2. View `.test-data/changes/sheet-1.png` only. For one detail, view that image's file in `.test-data/changes/overlay/`.
3. Many spots, or before approving: give the sheets to the `page-change-reviewer` agent, then view only what it calls worse or unclear.
4. The user judges the full pages in `.test-data/changes/index.html`. Run `scripts/compare-pages --approve` only when they say so.

Do not build other comparison pictures. To study a large outside codebase, use a subagent that returns a summary.
