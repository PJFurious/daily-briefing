# My Daily Briefing

A personal daily briefing web app: AI breakthroughs, crypto news for chosen tokens, and South African fuel prices with the SARB repo and prime rates.

Live site: https://pjfurious.github.io/daily-briefing/

## How it works

- `index.html` is the app. It loads `data.json` on open and when you tap refresh, and keeps the last copy on the device for offline use.
- `data.json` holds all news and figures. A scheduled task rewrites it every morning at about 6am (South African time) and pushes it here.
- Token choices, Inland/Coastal and the last tab are saved per device in the browser.

## Checking data

Run `python3 validate.py` before every push. Do not push if it fails.

## data.json shape

- `updated`: display date, e.g. `"16 December 2026"`
- `ai[]`: `{date, tag, title, text, details, source, url}` — newest first; `details` is 2–3 short paragraphs separated by `\n`
- `crypto[]`: `{tags:[token codes or "ALL"], date, title, text, details, source, url}` — tokens: PAXG, XAUT, XRP, POL, SOL, BTC, ETH, NEAR
- `fuel`: `{effective, vs, inland[], coastal[]}`, each entry `{k, v, d, dir:"up"|"down", wholesale?}`
- `upcoming[]`: `{what, sub, chg}` — projected FUEL changes only (the rate decision comes from `rates`); remove entries once their date has passed
- `rates`: `{repo, prime, lastSet, next:{label, iso}, expected:{sub, chg}|null, ifRepo, ifPrime, forecastNote, otherDates}`
- `sources[]`: `{t, u}`

## Android app

`android/` holds the WebView wrapper source (build with `android/build.sh`). The signing key is NOT in this repo; it is backed up privately in the owner's Google Drive ("Briefing app" folder).
