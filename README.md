# I am therefore we are

An Android app that makes your personal data worth less to the companies that buy and sell it, alone and together with other people.

It is a fork of [Fauxx](https://github.com/digital-grease/fauxx) by digital-grease, which does the decoy work: believable searches, page visits, tracker cookies, a consistent fake device identity, DNS noise and Play Store browsing, all on the phone with nothing sent to a server. This fork adds:

- **We tab:** group mode, a setup checklist, a proof scoreboard and Nevada opt-out letters.
- **Group mode:** join a group with a shared phrase. Every phone turns the phrase and the week into the same short list of themes, then takes its own slice of them, at its own pace, starting at its own time. Group themes never take more than 30% of the phone's decoys and come only from a built-in list of non-sensitive interests. Nothing is sent anywhere to join.
- **Setup checklist:** the browser add-ons and apps that can't live inside this app (Firefox with CanvasBlocker, JShelter or AdNauseam, IronFox, Shelter) and Global Privacy Control, with a test link.
- **Proof scoreboard:** compares your first and latest imported Google and Facebook ad profiles, so you can see whether the noise moved them.
- **Nevada opt-out letters:** writes do-not-sell requests under NRS 603A.345 and 603A.346, tracks the 60-day answer deadline (90 if the company extends), and drafts an Attorney General complaint when it's missed. You send every letter and complaint yourself.

What it never does: click ads, buy things, like posts, sign in to your accounts, or search sensitive topics such as health, pregnancy, debt, dating or religion.

## Install

There is no Play Store version, and there won't be: Play bans this kind of app. Any copy on Play is fake.

Debug builds are made by GitHub Actions on every change. Download the APK from the **Latest debug build** release, or from the latest run under Actions.

## License and credit

AGPL-3.0, the same as Fauxx. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Fauxx's own README is kept at [docs/FAUXX-README.md](docs/FAUXX-README.md). If this app helps you, consider supporting [Fauxx's author](https://www.buymeacoffee.com/digitalgrease).
