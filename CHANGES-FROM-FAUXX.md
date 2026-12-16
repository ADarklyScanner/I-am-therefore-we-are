# Changes from Fauxx

I am therefore we are is a fork of [Fauxx](https://github.com/digital-grease/fauxx) v0.10.0
(commit 3eaad30), under the same AGPL-3.0 license. Fauxx's code and history are kept; its
Kotlin package (`com.fauxx`) is unchanged so upstream fixes merge cleanly.

## Renamed
- App name, application id (`app.iamthereforeweare`), version (0.1.0), store titles and links.
- Fauxx's README is kept at `docs/FAUXX-README.md`.
- Release, labeling and link-check workflows removed; `ci.yml` builds a debug APK.

## Added (package `com.fauxx.we`)
- **We tab** with four parts:
  - **Group mode.** Members who type the same group phrase push the same weekly themes,
    worked out on each phone from the phrase alone (no server, nothing sent). Each phone takes
    its own 2 or 3 of the week's 4 themes, its own 15 to 30% share of its noise, and its own start
    time up to 72 hours into the week. Sensitive categories (health, legal, money, politics,
    dating, parenting and similar) are never group themes. The mix is applied last in
    `TargetingEngine`.
  - **Setup checklist,** including Global Privacy Control, with installed apps ticked automatically.
  - **Scoreboard** comparing each platform's first and latest imported ad profile.
  - **Opt-out letters** by where the member lives (20 US states, EU/EEA, UK, Canada, Quebec,
    Brazil, or a plain request elsewhere), with each law's deadline and a drafted complaint to its
    regulator once a deadline passes. The member sends letters and files complaints themselves.
    Data: `app/src/main/assets/privacy_laws.json`; table: `docs/PRIVACY-LAWS.md`.
