#!/usr/bin/env python3
"""Writes docs/SCREENING-COMPANIES.md from app/src/main/assets/reporting_companies.json.

Run from the repo root: python3 scripts/screening_companies_table.py
"""
import json
import pathlib

root = pathlib.Path(__file__).resolve().parent.parent
data = json.loads((root / "app/src/main/assets/reporting_companies.json").read_text())

def cell(text):
    return text.replace("|", "\\|").replace("\n", " ")

out = [
    "# Screening companies and where to mail them",
    "",
    "The We tab's \"Files kept on you\" list, with the mailing addresses its letters use. The",
    "data lives in `app/src/main/assets/reporting_companies.json`; this table is generated from it",
    "by `scripts/screening_companies_table.py`.",
    "",
    f"The company list and every address start from the CFPB's list of consumer reporting companies",
    f"([page]({data['source']}), [CSV]({data['addressSource']}), {data['asOf']}). Each address was then",
    f"looked for on the company's own site on {data['addressesChecked']}. **Site** means the company's own",
    "site (or a form it links) gives that address; where it differs from the CFPB list, the company's",
    "own address is used and the note says so. **CFPB only** means the company's site gave no address",
    "we could read, so the letter uses the CFPB's, unconfirmed.",
    "",
    "The letters cite the Fair Credit Reporting Act: 15 U.S.C. § 1681g (what the file must include),",
    "§ 1681j (when it's free: yearly, within 60 days of being turned down, job seeking, public",
    "assistance, fraud) and § 1681i (disputes, 30 days). This is not legal advice.",
    "",
    "| Company | Kind | Requests | Disputes | Checked | Notes |",
    "|---|---|---|---|---|---|",
]
for c in data["companies"]:
    m = c["mail"]
    req = "<br>".join(cell(x) for x in m["request"])
    dis = "<br>".join(cell(x) for x in m["dispute"]) if m.get("dispute") else "same"
    status = f"[Site]({m['source']})" if m["status"] == "site" else "CFPB only"
    notes = " ".join(x for x in [m.get("differs"), m.get("enclose")] if x)
    out.append(f"| {cell(c['name'])} | {cell(c['category'])} | {req} | {dis} | {status}, {m['checked']} | {cell(notes)} |")
out.append("")
(root / "docs/SCREENING-COMPANIES.md").write_text("\n".join(out))
print(len(data["companies"]), "companies")
