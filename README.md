# I am therefore we are

An Android app that makes your personal data worth less to the companies that buy and sell it, alone and together with other people.

It is a fork of [Fauxx](https://github.com/digital-grease/fauxx) by digital-grease, which does the decoy work: believable searches, page visits, tracker cookies, a consistent fake device identity, DNS noise and Play Store browsing, all on the phone with nothing sent to a server. This fork adds:

- **We tab:** group mode, a link cleaner, a setup checklist, a proof scoreboard and opt-out letters.
- **Group mode:** join a group with a shared phrase. Every phone turns the phrase and the week into the same short list of themes, then takes its own slice of them, at its own pace, starting at its own time. Group themes never take more than 30% of the phone's decoys and come only from a built-in list of non-sensitive interests. Nothing is sent anywhere to join.
- **Public calendar:** one shared group anyone can join with a tap, so groups add up instead of pulling apart. Every week has two rare themes (farming, crafts, history, academic, science, outdoors), which a small group can actually move.
- **Link cleaner:** removes tracking tags (utm, fbclid, gclid, si and many more) and unwraps redirect links. Works from the share sheet, the text-selection menu, or a paste box on the We tab. Uses the app's own rules, or the full [ClearURLs](https://docs.clearurls.xyz/) list if you download it in the app.
- **Setup checklist:** the browser add-ons and apps that can't live inside this app (Firefox with CanvasBlocker, JShelter or AdNauseam, IronFox, Shelter) and Global Privacy Control, with a test link. Also an AI training checkup (ChatGPT, Claude, Gemini, LinkedIn, Snapchat, X, Gmail, Gboard and more) and the steps to turn off what smart TVs record (Samsung, LG, Vizio, Sony, Roku TVs).
- **Apps with tracking code:** scans the apps on your launcher for ad and data code known to pass on location or driving data (InMobi, BidMachine, Verve, Arity, Meta app events). It reads the code only and sends nothing.
- **Files kept on you:** the 64 US specialty reporting companies on the [CFPB's list](https://www.consumerfinance.gov/consumer-tools/credit-reports-and-scores/consumer-reporting-companies/companies-list/) (tenant, job, bank, insurance, medical, check, gambling and more), plus the three credit bureaus. Each card shows where to mail the company and whether that address was confirmed on its own site. It writes printable letters under the Fair Credit Reporting Act: a free copy of your file (yearly, after you're turned down, while job seeking, on public assistance, or after fraud) and a dispute of items you say are wrong, with a 30-day clock. Your details stay on the phone, the Social Security number is left blank to write by hand, and you mail every letter yourself. Addresses and sources are in [docs/SCREENING-COMPANIES.md](docs/SCREENING-COMPANIES.md).
- **Does my noise look real?** checks the last week of decoys for what lets trackers filter noise out: activity at night, a steady timer, topic-hopping, word-for-word repeats and an even spread over every topic. Each check says how to fix it.
- **Same Cart price test:** everyone in a group (or on the public calendar) gets the same 8 grocery items each week, enters the prices their store's app shows, and swaps a one-line code. People at the same store who see different prices are being priced by person. No server; codes go however the group already talks.
- **Who feeds Meta:** reads your Facebook data download on the phone and lists the companies that sent Meta data about what you did off Facebook, keeping only the names and counts.
- **Settlements you may be owed:** privacy settlements open now (GoodRx, Spokeo, Upgrade, Colibri, Google's Android cellular data case), matched on the phone against your apps and where you live. Expired ones drop off. You file on the official site; the app never does.
- **Sites ignoring Global Privacy Control:** flag a site, send it a polite notice, and if nothing changes in 30 days the complaint to your state is ready. For the 12 states whose laws make sites honor GPC.
- **Proof scoreboard:** compares your first and latest imported Google and Facebook ad profiles, so you can see whether the noise moved them.
- **Opt-out letters:** pick where you live and it writes a delete and do-not-sell request under your law: 20 US states, the EU/EEA, the UK, Canada, Quebec and Brazil, or a plain request anywhere else. It tracks the answer deadline and drafts a complaint to the right regulator when it's missed. A company lookup fills in contacts from [Datenanfragen](https://github.com/datenanfragen/data) (CC0) and, if you download it, California's data broker registry. You send every letter and complaint yourself. The laws, deadlines and sources are in [docs/PRIVACY-LAWS.md](docs/PRIVACY-LAWS.md).

- **Count me in when enough join:** pledge to a group action that starts only once a set number have joined, so nobody goes first alone. Templates for a boycott, a bank switch day, and, with their risks spelled out, rent and debt strikes. Pledges are signed with a throwaway key per campaign and sent to several independent [Nostr](https://github.com/nostr-protocol/nostr) relays, and every phone does its own count. Groups that know each other can hand out one-per-member tokens, so the count can't be padded. Reminders come when the number is reached, on the start day and a few days after. Codes can also be passed by hand. Details in [ROADMAP.md](ROADMAP.md).

What it never does: click ads, buy things, like posts, sign in to your accounts, or search sensitive topics such as health, pregnancy, debt, dating or religion.

## Install

There is no Play Store version, and there won't be: Play bans this kind of app. Any copy on Play is fake.

Debug builds are made by GitHub Actions on every change. Download the APK from the **Latest debug build** release, or from the latest run under Actions.

## License and credit

AGPL-3.0, the same as Fauxx. See [LICENSE](LICENSE) and [NOTICE](NOTICE). Fauxx's own README is kept at [docs/FAUXX-README.md](docs/FAUXX-README.md). If this app helps you, consider supporting [Fauxx's author](https://www.buymeacoffee.com/digitalgrease).
