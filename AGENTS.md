## Agent skills

### Issue tracker

Issues and specs live in GitHub Issues for `rastislavpapp/paper-rescue`, managed with the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

The five default labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## Rules for the app

- **Fewest permissions:** each new Android permission needs the owner's explicit approval first, including one that a
  dependency adds. Asking is welcome: say what it is for and what the app would lose without it.
- **No tracking:** no analytics, usage statistics, crash reporting or other analysis of behavior, including inside
  dependencies.
- **Quiet:** the app speaks only when the user acts. No notifications for any reason, and no ads, logins, onboarding or
  rating prompts.
- **On the phone:** all processing and storage is local. Images leave only when the user prints or shares them.
- **Open source throughout:** F-Droid requires it of every dependency.
- **No AI-generated content**, in any activity. See `docs/adr/0001-no-generative-ai.md`.

## Documenting code

Start the doc of an entry point with what it does for its caller, in words from `GLOSSARY.md`. Then the result, then the
idea behind it. Explain each idea before relying on it. Write for someone who opens this file first. Helpers and constants
can stay at one line.

## Running the tests

- While working: `./gradlew testDebugUnitTest -PnewestAndroidOnly --tests '*CollectionsTest'`, with the class you need. It
  runs on one Android version instead of two, in about half the time. CI runs the full suite on both.
- The tests inside the module `coloringpage` need no Android: `./gradlew :coloringpage:test`.
- In a sandbox, run the same command with `scripts/gradle-in-sandbox` in place of `./gradlew`, one at a time. Plain
  `./gradlew` fails there: "could not resolve", or "timeout waiting to lock journal cache".

## Checking the conversion

The conversion is the module `coloringpage`: plain Kotlin, which must not use Android. Only `ColoringPageConverter` and
`ColoringPageConverterFactory` are public. Start at `PencilFilterConverter`, the implementation, in the package
`pencilfilter`. The package `raster` has the general tools for pixels that it uses. The app calls it through
`toColoringPage`, and `ColoringPageTest` in the app tests both. After changing what the conversion does, run
`scripts/compare-pages` instead of viewing whole pages: images are what fills the context. A change that only reshapes
code (splitting a line, renaming, moving a function) does not need it; reordering steps or touching arithmetic does.

1. Read the printed report. Nothing changed: done. To compare two rules, use its `average` line: a good rule takes much
   from the background and little from the figures. Boxes for new test images go in `.test-data/figures.txt`.
2. View `.test-data/changes/sheet-1.png` only. For one detail, view that image's file in `.test-data/changes/overlay/`.
3. Many spots, or before approving: give the sheets to the `page-change-reviewer` agent, then view only what it calls worse or unclear.
4. The user judges the full pages in `.test-data/changes/index.html`. Run `scripts/compare-pages --approve` only when they say so.

Do not build other comparison pictures. To study a large outside codebase, use a subagent that returns a summary.
