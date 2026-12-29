"""Blend bookmaker odds (The Odds API) into model probabilities. No key = no-op."""
import json, os, re, unicodedata, urllib.request
from datetime import datetime

API = "https://api.the-odds-api.com/v4/sports/"
KEY = os.environ.get("ODDS_API_KEY", "")
WEIGHT = float(os.environ.get("MARKET_WEIGHT") or 0.9)  # backtested on 2025-27 football
MAX_CALLS = int(os.environ.get("ODDS_MAX_CALLS") or 14)  # 1 credit each; free plan is 500/month
SPORTS = {"soccer": ["soccer_epl", "soccer_uefa_champs_league", "soccer_spain_la_liga", "soccer_italy_serie_a",
                     "soccer_germany_bundesliga", "soccer_france_ligue_one"],
          "nba": ["basketball_nba"], "nfl": ["americanfootball_nfl"], "nhl": ["icehockey_nhl"],
          "mlb": ["baseball_mlb"], "atp": ["tennis_atp_"], "wta": ["tennis_wta_"],
          "ncaa": ["basketball_ncaab"], "wnba": ["basketball_wnba"], "nbl": ["basketball_nbl"],
          "ncaaw": ["basketball_wncaab"]}


def _get(url):
    try:
        with urllib.request.urlopen(url, timeout=30) as response:
            return json.load(response)
    except Exception as e:  # never print the URL: it holds the key
        print("odds skipped:", type(e).__name__, getattr(e, "code", ""))
        return []


def _norm(name):
    text = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode().lower()
    return " ".join(w for w in re.findall(r"[a-z0-9]+", text) if w not in ("fc", "afc", "cf", "sc", "ac"))


# Short names used by football-data.co.uk
ALIASES = {"man city": "manchester city", "man united": "manchester united", "nott m forest": "nottingham forest",
           "wolves": "wolverhampton wanderers", "qpr": "queens park rangers", "queen s park": "queens park",
           "west brom": "west bromwich albion", "sheffield weds": "sheffield wednesday",
           "peterboro": "peterborough united", "bristol rvs": "bristol rovers", "raith rvs": "raith rovers",
           "boston utd": "boston united", "hearts": "heart of midlothian", "sp braga": "braga",
           "c d nacional": "nacional"}


def _same(a, b):
    """Equal names, or one is the start of the other ("blackburn" / "blackburn rovers")."""
    a, b = ALIASES.get(a, a), ALIASES.get(b, b)
    return a == b or a.startswith(b + " ") or b.startswith(a + " ")


def _time(text):
    return datetime.fromisoformat(text.replace("Z", "+00:00")).timestamp()


def devig(event):
    """Average margin-free probabilities across bookmakers, keyed by outcome name."""
    totals, count = {}, 0
    for book in event.get("bookmakers", []):
        for market in book.get("markets", []):
            outs = [o for o in market.get("outcomes", []) if o.get("price", 0) > 1]
            if market.get("key") != "h2h" or len(outs) < 2:
                continue
            inverse = {("draw" if o["name"] == "Draw" else _norm(o["name"])): 1 / o["price"] for o in outs}
            total = sum(inverse.values())
            for name, value in inverse.items():
                totals.setdefault(name, []).append(value / total)
            count += 1
    return {n: sum(v) / len(v) for n, v in totals.items()} if count else {}


def fetch(sports):
    if not KEY:
        return []
    active = [s["key"] for s in _get(f"{API}?apiKey={KEY}") if s.get("active")]  # free call
    wanted = []
    for sport, prefixes in SPORTS.items():
        if sport in sports:
            wanted += [k for k in active if any(k == p or (p.endswith("_") and k.startswith(p)) for p in prefixes)]
    events = []
    for k in wanted[:MAX_CALLS]:
        events += _get(f"{API}{k}/odds?apiKey={KEY}&regions=eu&markets=h2h&oddsFormat=decimal")
    return events


def market(match, events):
    """[home, away] or [home, draw, away] from odds, or None when not matched."""
    home, away = _norm(match["home"]), _norm(match["away"])
    for e in events:
        first, second = _norm(e.get("home_team", "")), _norm(e.get("away_team", ""))
        if not (_same(home, first) and _same(away, second) or _same(home, second) and _same(away, first)):
            continue
        swapped = not (_same(home, first) and _same(away, second))
        try:
            if abs(_time(e["commence_time"]) - _time(match["date"])) > 36 * 3600:
                continue
        except (KeyError, ValueError, TypeError):
            continue
        p = devig(e)
        ours = [second, first] if swapped else [first, second]
        labels = [ours[0], "draw", ours[1]] if match["sport"] == "soccer" else ours
        if all(n in p for n in labels):
            values = [p[n] for n in labels]
            return [v / sum(values) for v in values]
    return None


def blend(model, odds):
    if odds is None:
        return model
    if model is None:
        return odds
    return [WEIGHT * o + (1 - WEIGHT) * m for m, o in zip(model, odds)]
