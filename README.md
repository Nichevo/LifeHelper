# LifeHelper

A private Android app for daily reflection and relationship skills.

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

- Platform: Android (Kotlin, Jetpack Compose), built for a foldable phone.
- AI: on-device Gemini Nano through Google's ML Kit GenAI APIs, with rule-based fallbacks.
- Privacy: everything stays on the phone, encrypted. No accounts, no analytics.

This is a reflection tool, not therapy or a crisis service.

## Building

1. Install Android Studio (JDK 17 or newer is bundled).
2. Open this folder in Android Studio and let Gradle sync.
3. Turn on developer options and USB or wireless debugging on the phone.
4. Select the phone and press Run.

## Layout

- `core/` plain Kotlin: data model, prompt library format, matching and safety logic, with unit tests.
- `app/` the Android app: screens, theme, app lock.
