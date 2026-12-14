#!/usr/bin/env python3
"""Check data.json before it is published. Exit code 0 = OK, 1 = problems found.

Usage: python3 validate.py [path/to/data.json]
The daily update must run this and must not push if it fails.
"""
import json
import sys
from datetime import datetime, timezone

TOKENS = {"PAXG", "XAUT", "XRP", "POL", "SOL", "BTC", "ETH", "NEAR", "ALL"}
errors = []


def err(where, msg):
    errors.append(f"{where}: {msg}")


def need_str(obj, key, where, allow_empty=False):
    v = obj.get(key) if isinstance(obj, dict) else None
    if not isinstance(v, str) or (not allow_empty and not v.strip()):
        err(where, f"'{key}' must be a non-empty string")
        return ""
    return v


def need_url(obj, key, where):
    v = need_str(obj, key, where)
    if v and not v.startswith("https://"):
        err(where, f"'{key}' must start with https:// (got {v[:40]!r})")


def check_news(items, where, kind):
    if not isinstance(items, list) or not items:
        err(where, "must be a non-empty list")
        return
    titles = set()
    for n, i in enumerate(items):
        w = f"{where}[{n}]"
        if not isinstance(i, dict):
            err(w, "must be an object")
            continue
        for k in ("date", "title", "text", "details", "source"):
            need_str(i, k, w)
        need_url(i, "url", w)
        t = i.get("title")
        if t in titles:
            err(w, f"duplicate title {t!r}")
        titles.add(t)
        if kind == "ai":
            need_str(i, "tag", w)
        else:
            tags = i.get("tags")
            if not isinstance(tags, list) or not tags:
                err(w, "'tags' must be a non-empty list")
            else:
                bad = [x for x in tags if x not in TOKENS]
                if bad:
                    err(w, f"unknown tags {bad}; allowed {sorted(TOKENS)}")
        u = i.get("url", "")
        if "/category/" in u or "/tag/" in u or u.rstrip("/").endswith(("/news", "/finance")):
            err(w, f"url looks like a category page, not an article: {u}")


def main(path):
    try:
        d = json.load(open(path, encoding="utf-8"))
    except Exception as e:  # noqa: BLE001
        print(f"FAIL: cannot parse {path}: {e}")
        return 1
    if not isinstance(d, dict):
        print("FAIL: top level must be an object")
        return 1

    need_str(d, "updated", "updated")
    check_news(d.get("ai"), "ai", "ai")
    check_news(d.get("crypto"), "crypto", "crypto")

    f = d.get("fuel")
    if not isinstance(f, dict):
        err("fuel", "must be an object")
    else:
        need_str(f, "effective", "fuel")
        need_str(f, "vs", "fuel")
        for region in ("inland", "coastal"):
            rows = f.get(region)
            if not isinstance(rows, list) or len(rows) != 4:
                err(f"fuel.{region}", "must list exactly 4 fuels (93, 95, diesel 500ppm, diesel 50ppm)")
                continue
            for n, r in enumerate(rows):
                w = f"fuel.{region}[{n}]"
                need_str(r, "k", w)
                v = need_str(r, "v", w)
                try:
                    if not 5 < float(v) < 80:
                        err(w, f"price {v} looks wrong")
                except ValueError:
                    err(w, f"price {v!r} is not a number like 26.35")
                need_str(r, "d", w)
                if r.get("dir") not in ("up", "down", "same"):
                    err(w, "'dir' must be up, down or same")

    up = d.get("upcoming")
    if not isinstance(up, list):
        err("upcoming", "must be a list (may be empty)")
    else:
        for n, u in enumerate(up):
            for k in ("what", "sub", "chg"):
                need_str(u, k, f"upcoming[{n}]")

    r = d.get("rates")
    if not isinstance(r, dict):
        err("rates", "must be an object")
    else:
        for k in ("repo", "prime", "lastSet"):
            need_str(r, k, "rates")
        try:
            repo = float(r.get("repo", "").rstrip("%"))
            prime = float(r.get("prime", "").rstrip("%"))
            if abs(prime - repo - 3.5) > 0.001:
                err("rates", f"prime ({prime}) should equal repo ({repo}) + 3.5")
        except ValueError:
            err("rates", "repo and prime must look like '7.25%'")
        nx = r.get("next")
        if not isinstance(nx, dict):
            err("rates.next", "must be an object with label and iso")
        else:
            need_str(nx, "label", "rates.next")
            try:
                when = datetime.fromisoformat(nx.get("iso", ""))
                if when.tzinfo is None:
                    err("rates.next.iso", "must include a timezone, e.g. +02:00")
                elif when < datetime.now(timezone.utc):
                    err("rates.next.iso", f"{nx.get('iso')} is in the past; use the next MPC date")
            except ValueError:
                err("rates.next.iso", f"not a valid ISO date: {nx.get('iso')!r}")
        exp = r.get("expected")
        if exp is not None:
            if not isinstance(exp, dict):
                err("rates.expected", "must be null or {sub, chg}")
            else:
                need_str(exp, "sub", "rates.expected")
                need_str(exp, "chg", "rates.expected")
                need_str(r, "ifRepo", "rates")
                need_str(r, "ifPrime", "rates")

    src = d.get("sources")
    if not isinstance(src, list) or not src:
        err("sources", "must be a non-empty list")
    else:
        for n, s in enumerate(src):
            need_str(s, "t", f"sources[{n}]")
            need_url(s, "u", f"sources[{n}]")

    if errors:
        print(f"FAIL: {len(errors)} problem(s) in {path}")
        for e in errors:
            print("  -", e)
        return 1
    print(f"OK: {path} ({len(d['ai'])} AI, {len(d['crypto'])} crypto items)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "data.json"))
