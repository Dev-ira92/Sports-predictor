"""US college football (FBS) from collegefootballdata.com. CFBD_KEY overrides the built-in key."""
import functools, json, os, urllib.request

API = "https://api.collegefootballdata.com/games?classification=fbs&seasonType=both&year="
DEFAULT_KEY = "+TFJ9BOehZWgdNX4YYAtdck/BspPaZDacgFVsQRfBLsOeF9VBJii5Ev2HB3RxGth"

@functools.lru_cache(maxsize=None)
def _season(year):
    """One request per season, so the monthly quota lasts."""
    key = os.environ.get("CFBD_KEY", "").strip() or DEFAULT_KEY
    try:
        req = urllib.request.Request(API + str(year), headers={"Authorization": "Bearer " + key, "User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.load(r)
    except Exception as e:
        print("cfbd skip", year, e)
        return []

def parse(g):
    def field(name, old):
        return g.get(name, g.get(old))
    home, away = field("homeTeam", "home_team"), field("awayTeam", "away_team")
    date = field("startDate", "start_date")
    if not (home and away and date):
        return None
    h, a = field("homePoints", "home_points"), field("awayPoints", "away_points")
    finished = bool(g.get("completed")) and h is not None and a is not None
    return dict(id=f"cf-{g.get('id')}", sport="ncaaf", league="NCAA Football", league_id="college-football",
                date=date, home=home, away=away, finished=finished,
                won=(1 if h > a else 0 if a > h else 0.5) if finished else None,
                home_score=h, away_score=a, ids=None)

def by_day(first, last):
    """{"YYYY-MM-DD": {id: match}}. A season that starts in August ends in January."""
    years = {d.year if d.month >= 7 else d.year - 1 for d in (first, last)}
    years |= set(range(min(years), max(years) + 1))
    out = {}
    for year in sorted(years):
        for m in filter(None, map(parse, _season(year))):
            if first.isoformat() <= m["date"][:10] <= last.isoformat():
                out.setdefault(m["date"][:10], {})[m["id"]] = m
    return out

def results(sport, day):
    names = {1: "home", 0: "away", 0.5: "draw"}
    return {(m["home"], m["away"]): names[m["won"]]
            for m in by_day(day, day).get(day.isoformat(), {}).values() if m["won"] is not None}
