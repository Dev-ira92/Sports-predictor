"""Records pre-match predictions and their results. Independent of update.py."""
import json, urllib.request
from datetime import datetime, timedelta, timezone
import apisports
import pandascore
import cfbd
from results_archive import history_matches, update_file as update_results_archive

ESPN = "https://site.api.espn.com/apis/site/v2/sports/"
SDB = "https://www.thesportsdb.com/api/v1/json/123/eventsday.php?s=Volleyball&d="
PATHS = {"soccer": "soccer/all", "nba": "basketball/nba", "wnba": "basketball/wnba", "nbl": "basketball/nbl",
         "ncaa": "basketball/mens-college-basketball", "ncaaw": "basketball/womens-college-basketball",
         "atp": "tennis/atp", "wta": "tennis/wta", "nhl": "hockey/nhl", "mlb": "baseball/mlb", "nfl": "football/nfl"}

def get(url):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        return json.load(urllib.request.urlopen(req, timeout=30))
    except Exception as e:
        print("skip", url, e)
        return {}

def load(path, default):
    try:
        return json.load(open(path, encoding="utf-8"))
    except (FileNotFoundError, ValueError):
        return default

def starts(text):
    try:
        d = datetime.fromisoformat(text.replace("Z", "+00:00"))
    except ValueError:
        return None
    return d if d.tzinfo else d.replace(tzinfo=timezone.utc)

def side(home, away):
    return "home" if home > away else "away" if away > home else "draw"

def results(sport, day):
    """{(home, away): 'home' | 'away' | 'draw'} for finished matches of one day."""
    out = {}
    if sport in apisports.HOSTS:
        for g in apisports.games(sport, day):
            if g["finished"]:
                out[g["home"], g["away"]] = side(g["home_score"], g["away_score"])
        return out
    if sport.startswith("volleyball"):
        for e in get(SDB + day.isoformat()).get("events") or []:
            h, a = e.get("intHomeScore"), e.get("intAwayScore")
            if e.get("strStatus") in ("FT", "AOT", "Match Finished") and h not in (None, "") and a not in (None, ""):
                out[e["strHomeTeam"], e["strAwayTeam"]] = side(int(h), int(a))
        return out
    if sport.startswith("esports"):
        return pandascore.results(sport, day)
    if sport == "ncaaf":
        return cfbd.results(sport, day)
    path = PATHS.get(sport)
    if not path:
        return out
    extra = "&groups=50" if "college" in path else ""
    for ev in get(f"{ESPN}{path}/scoreboard?dates={day:%Y%m%d}&limit=1000{extra}").get("events", []):
        comps = ev.get("competitions", []) + [c for g in ev.get("groupings", []) for c in g.get("competitions", [])]
        for c in comps:
            status = c.get("status", {}).get("type", {})
            p = sorted(c.get("competitors", []), key=lambda x: x.get("homeAway") != "home")
            if len(p) != 2 or not status.get("completed") or "CANCEL" in status.get("name", ""):
                continue
            names = tuple((x.get("team") or x.get("athlete") or {}).get("displayName") for x in p)
            win = [bool(x.get("winner")) for x in p]
            if any(win):
                out[names] = "home" if win[0] else "away"
            elif sport == "soccer" and all(str(x.get("score", "")).isdigit() for x in p):
                out[names] = side(int(p[0]["score"]), int(p[1]["score"]))
    if sport == "soccer" and (datetime.now(timezone.utc).date() - day).days <= 1:
        for m in apisports.football(day):
            if m["finished"]:
                out[m["home"], m["away"]] = side(m["home_score"], m["away_score"])
    return out

def main():
    now = datetime.now(timezone.utc)
    pending, history = load("docs/pending.json", {}), load("docs/history.json", [])
    for m in load("docs/data.json", []):
        t = starts(m["date"])
        if t and t > now and m.get("home_percent") is not None:
            key = "|".join([m["sport"], m["date"], m["home"], m["away"]])
            pending[key] = {k: m.get(k) for k in ("id", "sport", "league", "league_id", "country", "competition", "competition_type", "gender", "date", "home", "away", "home_percent", "draw_percent", "strong")}
    cache = {}
    for key, m in list(pending.items()):
        t = starts(m["date"])
        if t > now - timedelta(hours=2):
            continue
        for day in (t.date(), t.date() - timedelta(days=1)):  # ESPN days follow US time
            if m["sport"] in apisports.HOSTS and (now.date() - day).days > 1:
                continue
            k = (m["sport"], day)
            if k not in cache:
                cache[k] = results(*k)
            result = cache[k].get((m["home"], m["away"]))
            if result:
                history.append(m | {"result": result})
                del pending[key]
                break
        else:
            if t < now - timedelta(days=10):
                del pending[key]
    json.dump(pending, open("docs/pending.json", "w", encoding="utf-8"), ensure_ascii=False)
    history = history[-3000:]
    json.dump(history, open("docs/history.json", "w", encoding="utf-8"), ensure_ascii=False)
    archive_total, archive_added = update_results_archive("docs/results.json", history_matches(history))
    print(len(pending), "pending,", len(history), "in history,", archive_total, "archived results (", archive_added, "new)")

if __name__ == "__main__":
    main()
