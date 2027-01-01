"""Esports fixtures and results from PandaScore. PANDASCORE_TOKEN overrides the built-in token."""
import functools, json, os, time, urllib.request, urllib.parse
from datetime import timedelta

API = "https://api.pandascore.co/matches/"
DEFAULT_TOKEN = "zQuCh7oiinCfSrCjUcj04l0jPKfhC3iv62FucwGXRBT1KnZs6-U"

def _page(kind, params):
    token = os.environ.get("PANDASCORE_TOKEN", "").strip() or DEFAULT_TOKEN
    if not token:
        return []
    url = API + kind + "?" + urllib.parse.urlencode(params)
    try:
        req = urllib.request.Request(url, headers={"Authorization": "Bearer " + token, "User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.load(r)
    except Exception as e:
        print("pandascore skip", kind, e)
        return []

def parse(row):
    teams = [o.get("opponent") or {} for o in row.get("opponents") or []]
    date = row.get("begin_at") or row.get("scheduled_at")
    if len(teams) != 2 or not date or not all(t.get("name") for t in teams):
        return None
    status, winner = row.get("status"), row.get("winner_id")
    if status in ("canceled", "postponed"):
        return None
    finished = status == "finished"
    score = {r.get("team_id"): r.get("score") for r in row.get("results") or []}
    won = None
    if finished and not row.get("forfeit"):
        won = 0.5 if row.get("draw") else 1 if winner == teams[0].get("id") else 0 if winner == teams[1].get("id") else None
    game = row.get("videogame") or {}
    slug = game.get("slug") or "other"
    league = f"{game.get('name') or slug} - {(row.get('league') or {}).get('name') or ''}".strip(" -")
    return dict(id=f"ps-{row.get('id')}", sport="esports-" + slug, league=league, league_id=slug, date=date,
                home=teams[0]["name"], away=teams[1]["name"], won=won, finished=finished,
                home_score=score.get(teams[0].get("id")), away_score=score.get(teams[1].get("id")), ids=None)

def _all(kind, params, pages):
    for page in range(1, pages + 1):
        rows = _page(kind, params | {"page": page, "per_page": 100})
        yield from filter(None, map(parse, rows))
        if len(rows) < 100:
            return
        time.sleep(0.5)

@functools.lru_cache(maxsize=None)
def by_day(first, last):
    """{"YYYY-MM-DD": {id: match}} of past, running and upcoming matches."""
    span = f"{first.isoformat()}T00:00:00Z,{(last + timedelta(days=1)).isoformat()}T00:00:00Z"
    out = {}
    for kind, pages in (("past", 150), ("running", 2), ("upcoming", 20)):
        for m in _all(kind, {"range[begin_at]": span}, pages):
            out.setdefault(m["date"][:10], {})[m["id"]] = m
    return out

def results(sport, day):
    """{(home, away): 'home' | 'away' | 'draw'} for one day."""
    names = {1: "home", 0: "away", 0.5: "draw"}
    return {(m["home"], m["away"]): names[m["won"]]
            for m in by_day(day, day).get(day.isoformat(), {}).values()
            if m["sport"] == sport and m["won"] is not None}
