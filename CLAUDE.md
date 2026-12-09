# Rules for working in this repository

- Never put personal information in this repository: no real names, places, relationships,
  journal text or other details about the app's user. That covers code, sample data, tests,
  comments, commit messages, commit authors and pull request text.
- Sample people and entries use neutral placeholders such as "Partner", "Friend A", "Parent".
- Commits use the author `LifeHelper <lifehelper@users.noreply.github.com>`.
- Keep `core/` free of Android dependencies so its tests run on any JVM.
- Every user-facing feature must work without the on-device model (rule-based fallback).
- The app must never send entry content off the device unless an explicit opt-in setting is on.
