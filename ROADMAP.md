# Roadmap

Planned features that are not built yet. The full plan is in the project's plan doc; this file tracks what is next for the code.

## Count me in when enough join (planned, not built)

Members pledge to a group action that starts only once a set number have joined, so nobody goes first alone. The idea comes from [Koordinator2000](https://github.com/koo5/koordinator2000).

### How a pledge works

1. Someone starts a campaign from a template: the action, the target (a company or a bank), the start day, the number needed and a last day to reach it.
2. A member taps **Count me in**. The app makes a key for this campaign only and posts the pledge.
3. Every member's app counts the pledges it can see. If the count reaches the number by the last day, every phone shows **Go** on the start day. If not, the campaign ends and nobody acts.
4. Anyone can take back a pledge until the number is reached.

### Counting with no central server

- Pledges are signed events posted to several independent [Nostr](https://github.com/nostr-protocol/nostr) relays. Anyone can run a relay and the app writes to many at once, so no single server holds the count.
- A [2024 measurement study](https://arxiv.org/html/2402.05709v2) found 712 relays with data and about 20% of relays down for long stretches, so the app writes each pledge to at least 8 relays and reads from every one it can reach.
- Each phone does its own count. Losing a relay lowers the count a little but can't stop a campaign.
- A small group can skip relays and pass codes to each other, as Same Cart does.

### Staying anonymous until the number is reached

- Each pledge is signed with a throwaway key made for that one campaign, so pledges can't be linked to each other or to a person's other campaigns.
- A pledge holds no name, phone number or account. Relays still see the phone's internet address, so sending through Tor is an option.
- Nobody reveals anything after the number is reached. The action itself is what counts.

### Fake pledges

Anyone can make many keys, so an open count can be padded.

- **One token per member:** a group organizer gives each member one blind-signed token per campaign. The organizer can check a token is real but can't tell whose it is. Fits groups that know each other.
- **Vouching:** a pledge counts only when an existing member vouches for it.
- **Soft counts:** public campaigns show the count as an estimate and each person sets their own number to act at. Fits the public calendar.

### Actions and legal limits

| Action | Legal footing | In the app |
| --- | --- | --- |
| Consumer boycott | Protected speech: [NAACP v. Claiborne Hardware](https://firstamendment.mtsu.edu/article/naacp-v-claiborne-hardware-co/), 458 U.S. 886 (1982), for nonviolent boycotts; a person is liable only for their own unlawful acts. | Template, with a no-violence rule on every campaign. |
| Bank switch day | Legal; each person's own money. | Template, with a reminder to check pending payments and fees. |
| Business owners boycotting together | Can break antitrust law. | Not offered; campaigns are for individuals. |
| Rent strike | Not protected in most of the US. Risks: eviction filings on a public record, fees, non-renewal; rules differ by state. Nevada's [NRS 118A.350](https://nevada.public.law/statutes/nrs_118a.350) lets a tenant end the lease after 14 days' written notice of an unfixed breach and says nothing about holding rent. | Risk warning and the state's own rules shown before pledging. |
| Debt strike | Not a crime, but late fees, credit damage, collections and lawsuits. | Same risk warning. |

### Lessons from earlier pledge sites

- **PledgeBank** (mySociety, 2005 to 2015, closed): open-ended pledges on any subject with little follow-up. So: a few narrow templates.
- **CollAction** (about 30,000 commitments): turning pledges into action was the hard part, and it needed vetting to block harmful campaigns. So: a reminder on the start day, a check-in afterward, and a vetting rule.

### Left out

- No paperwork and no hiding tools: a campaign is something people do together, not a form.
- No violence and no harm to people.
- The app never holds anyone's money.

### Rough build steps (when asked)

1. Campaign and pledge models, a Nostr client (publish, subscribe, verify signatures) and per-campaign keys.
2. Campaign templates for boycotts and bank switch day, with the legal notes above.
3. Counting across relays, the Go screen and the start-day reminder.
4. Fake-pledge handling: soft counts first, blind-signed tokens for groups.
