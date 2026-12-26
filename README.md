# LifeHelper

A private Android app for daily reflection and relationship skills, with a Windows version
that has every feature too.

Each day it offers a short check-in, one prompt drawn from well-researched approaches
(Gottman, EFT, CBT, ACT, DBT skills, NVC and others), a short reflection back, and a small
practice. Over time it builds an editable profile and a "connection web" of the people,
needs and stressors that come up, and uses that to choose better prompts.

The Me tab's Profiles section builds personality lenses (Myers-Briggs style, Big Five,
attachment for each kind of relationship, conflict, love languages, handling feelings,
self-compassion, values, sensory sensitivity, communication, DISC and learning preferences) from clues in daily answers and check-ins.
Each spectrum shows how sure the app is, what it is based on, and how it has changed.
DISC, communication and conflict can also read differently with a partner, family, friends or at
work: each group gets its own dot once it has a couple of answers of its own.

The profiles also work together (`core/Connections.kt`): topics that several of them look at are
compared, disagreements can be settled with a tap, and an answer leaves a light, labelled clue in
related profiles (this can be switched off). The connection web is built from journal answers,
check-ins, quick questions and worry ratings, and marks what changed in the last month.

On the PC, LifeHelper can also read the person's own journal notes (a folder of Markdown notes, as
Obsidian keeps them) and suggest links for the web: who a note is about, the themes and the tone
(`core/JournalNotes.kt`, with Ollama refining the rules when it's on). Nothing is added until the
person says so, notes are never changed, and only the added links are saved, never the note text.

The worry map (Practices) rates how much each risk worries you apart from how likely and how bad
it would be, then shows where worry runs ahead of the risk and where a big risk gets little thought.
One rating, or a question about a gap, comes each day in Today's questions, and old ratings come back
every couple of months so the map shows change.

- Platform: Android (Kotlin, Jetpack Compose), built for a foldable phone, and Windows (Compose
  Multiplatform, the same screens in a desktop window).
- AI: on-device Gemini Nano through Google's ML Kit GenAI APIs on the phone, and Ollama running on
  the PC itself (localhost only) on Windows, with rule-based fallbacks on both.
- Privacy: everything stays on the device, encrypted (Android Keystore on the phone, the Windows
  account's own data protection on the PC). No accounts, no analytics.
- Sync (optional, off by default): keeps the phone and a PC version in step through the person's
  own Dropbox app folder. Each device writes one file, locked with a sync passphrase before it
  leaves the device; `core/Sync.kt` merges them record by record.

This is a reflection tool, not therapy or a crisis service.

## Building

1. Install Android Studio (JDK 17 or newer is bundled).
2. Open this folder in Android Studio and let Gradle sync.
3. Turn on developer options and USB or wireless debugging on the phone.
4. Select the phone and press Run.

GitHub Actions builds both on every change: the phone APK and the PC app (`-windows.zip`) go on
the same release. The PC app needs no installer: extract the zip to any folder, on any drive, and
run `LifeHelper.exe`. For the PC version locally: `./gradlew :desktop:run`, or
`./gradlew :desktop:createDistributable` on Windows for the app folder. On the PC, data lives in
`%APPDATA%\LifeHelper` (set `LIFEHELPER_HOME` to use another folder). The PC version has a tray
icon, check-in reminders from the tray (off until turned on, since the phone has its own), an
option to start with Windows, and an optional PIN lock.

The PC version updates itself. Soon after starting and every six hours (if allowed), it asks
GitHub for the list of releases; nothing about the user is sent. While a newer build is waiting, a
"New build N" button sits beside the tabs and in the tray menu, and Me > Settings > Updates shows
which build runs and since when, what's new in each build since (the first line of each release's
notes, which CI takes from the merged pull request's title), and one button, Update and restart.
Nothing installs without that click. Updating:

1. Looks again, so the SHA-256 comes straight from GitHub, and downloads the zip into an emptied
   `%TEMP%\LifeHelper-update`, checking the SHA-256 on the way. A mismatch is deleted.
2. Saves, and copies the data files to `backups\before-build-N` (the newest three are kept). If
   saving fails, it stops and says so.
3. Unpacks the zip into `.update` inside its own folder, closes after a last sync, and a small
   PowerShell script waits for it to exit, swaps `app`, `runtime` and `LifeHelper.exe` for the new
   ones (putting them back if anything is still in use) and opens it again, which then says
   "This is now build N."

No Windows Installer is involved, so there are no restarts or admin prompts, and it works wherever
the folder is. If any step fails, nothing changes, and the reason and a link to the releases page
are shown. CI checks all of this on Windows against a stand-in for GitHub (`LIFEHELPER_UPDATES_URL`,
which only accepts `http://127.0.0.1:<port>`). Data in `%APPDATA%\LifeHelper` is never touched by
updating.

## Layout

- `core/` plain Kotlin: data model, prompt library format, matching and safety logic, with unit tests.
- `shared/` the screens, theme and app data, in Compose Multiplatform, for the phone and the PC.
  What differs by device (calls, sharing, files, reminders, widgets, the on-device model) comes in
  through `ui/Platform.kt`. `desktopTest` draws every tab on the JVM; the pictures land in
  `shared/build/screens`.
- `app/` the Android app: start-up, app lock, widgets, reminders, Gemini Nano and the phone-only cards.
- `desktop/` the Windows app: window, storage sealed with Windows' data protection (DPAPI), Ollama,
  file dialogs for backups, and the PC's own cards. Its tests run on Windows in CI.
