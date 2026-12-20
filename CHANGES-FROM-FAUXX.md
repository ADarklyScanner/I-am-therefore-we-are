# Changes from Fauxx

I am therefore we are is a fork of [Fauxx](https://github.com/digital-grease/fauxx) v0.10.0
(commit 3eaad30), under the same AGPL-3.0 license. Fauxx's code and history are kept; its
Kotlin package (`com.fauxx`) is unchanged so upstream fixes merge cleanly.

## Renamed
- App name, application id (`app.iamthereforeweare`), version (0.1.0), store titles and links.
- Fauxx's README is kept at `docs/FAUXX-README.md`.
- Release, labeling and link-check workflows removed; `ci.yml` builds a debug APK.

## Look
- Crowd Favorites colors in `ui/theme/Theme.kt`: Abyssal Teal background, Deep Teal and
  Ultramarine fills, Crimson and Gold accents, Ivory text. Light mode flips to an Ivory
  background with teal text. Dark mode uses lighter tints of teal, ultramarine and crimson
  wherever those colors are read as text, and `ThemeContrastTest` keeps every text pairing
  at 4.5:1 or better.

## Added (package `com.fauxx.we`)
- **We tab** with these parts:
  - **Group mode.** Members who type the same group phrase push the same weekly themes,
    worked out on each phone from the phrase alone (no server, nothing sent). Each phone takes
    its own 2 or 3 of the week's 4 themes, its own 15 to 30% share of its noise, and its own start
    time up to 72 hours into the week. Sensitive categories (health, legal, money, politics,
    dating, parenting and similar) are never group themes. The mix is applied last in
    `TargetingEngine`.
  - **Rare themes and a public calendar.** Two of each week's four themes come from a short
    list of rare ones, and every phone's slice includes both. "Join the public calendar" joins a
    fixed public phrase, so everyone using it pushes the same themes.
  - **Link cleaner** (`we/links`): rules in the ClearURLs format, the app's own in
    `assets/link_rules.json`, plus the full ClearURLs list if the member downloads it (checked
    against its published SHA-256). `CleanLinkActivity` adds "Clean link" to the share sheet and
    the text-selection menu.
  - **Setup checklist,** including Global Privacy Control, with installed apps ticked automatically, plus an AI
    training checkup and smart TV (ACR) steps.
  - **App scan** (`we/apps`): reads the class names in each launcher app's dex files for a short
    list of SDK packages. Launcher apps are visible through a `<queries>` intent filter, so no
    QUERY_ALL_PACKAGES permission.
  - **Files kept on you** (`we/shadow`): the CFPB's list of specialty consumer reporting
    companies in `assets/reporting_companies.json`, with a yearly "ask again" date per company.
  - **Company lookup** for letters: `assets/companies.json`, built from Datenanfragen (CC0) by
    `scripts/companies_from_datenanfragen.py`, plus California's data broker registry CSV when the
    member downloads it.
  - **Scoreboard** comparing each platform's first and latest imported ad profile.
  - **Opt-out letters** by where the member lives (20 US states, EU/EEA, UK, Canada, Quebec,
    Brazil, or a plain request elsewhere), with each law's deadline and a drafted complaint to its
    regulator once a deadline passes. The member sends letters and files complaints themselves.
    Data: `app/src/main/assets/privacy_laws.json`; table: `docs/PRIVACY-LAWS.md`.  - **Noise check** (`we/noise`): five checks on the last 7 days of the action log, done on the phone.
  - **Same Cart price test** (`we/cart`): a weekly shared grocery list from the group phrase, and one-line price codes to compare.
  - **Who feeds Meta** (`we/meta`): reads the off-Meta activity file from a Facebook download zip or JSON and keeps company names and event counts.
  - **Settlement matcher** (`we/settlements`, `assets/settlements.json`): a checked list of open privacy settlements, matched by installed app, state and Android use.
  - **Warn, then complain** (`we/gpc`): GPC notices and, after 30 days, complaint drafts for the 12 states that require honoring GPC.
  - **Count me in when enough join** (`we/pledge`): campaigns and pledges as signed Nostr events (kinds 7390, 7391, 7392, and NIP-09 deletions for take-backs), sent to 10 relays by default and counted on each phone. BIP-340 Schnorr signing in `Schnorr.kt`, checked against the official test vectors. A throwaway key per campaign. Optional one-per-member tokens with RSA blind signatures (`BlindToken.kt`). Templates for boycotts, bank switch day, rent strikes and debt strikes, with legal notes. Codes can be passed by hand with no relay. A WorkManager check every 6 hours reminds when the number is reached, on the start day and 3 days after. `RelayClient.kt` is the one reviewed exception in `OkHttpOrphanGuardTest`.

