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

## Coding standards

Read `CODING_STANDARDS.md` before writing Kotlin code or docs, and when reviewing.

## Running the tests

- While working: `./gradlew testDebugUnitTest -PnewestAndroidOnly --tests '*CollectionsTest'`, with the class you need. It
  runs on one Android version instead of two, in about half the time. CI runs the full suite on both.
- In a sandbox, run the same command with `scripts/gradle-in-sandbox` in place of `./gradlew`, one at a time. Plain
  `./gradlew` fails there: "could not resolve", or "timeout waiting to lock journal cache".

## The conversion

Read `docs/agents/conversion.md` before changing how an image becomes a coloring page, or when asked to compare pages.
