import json, sys, time, urllib.request
from datetime import date, datetime, timedelta, timezone
from common import key, prob, update

ESPN = "https://site.api.espn.com/apis/site/v2/sports/"
SDB = "https://www.thesportsdb.com/api/v1/json/123/eventsday.php?s=Volleyball&d="
K = {"nba": 20, "atp": 32, "wta": 32, "nhl": 8, "mlb": 4, "nfl": 20, "soccer": 24}
HOME = {"nba": 100, "nfl": 55, "nhl": 35, "mlb": 25, "soccer": 65}
LEAGUES = [("nba", "basketball/nba"), ("nba-w", "basketball/wnba"), ("nba-nbl", "basketball/nbl"),
           ("nba-ncaa", "basketball/mens-college-basketball"), ("nba-ncaaw", "basketball/womens-college-basketball"),
           ("atp", "tennis/atp"), ("wta", "tennis/wta"), ("nhl", "hockey/nhl"), ("mlb", "baseball/mlb"),
           ("nfl", "football/nfl"), ("soccer", "soccer/all")]

def get(url):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        return json.load(urllib.request.urlopen(req, timeout=30))
    except Exception as e:
        print("skip", url, e)
        return {}

def espn(sport, path, day):
    data = get(f"{ESPN}{path}/scoreboard?dates={day:%Y%m%d}&limit=1000" + ("&groups=50" if "college" in path else ""))
    for ev in data.get("events", []):
        comps = ev.get("competitions", [])
        for grp in ev.get("groupings", []):
            comps = comps + grp.get("competitions", [])
        for c in comps:
            p = c.get("competitors", [])
            if len(p) != 2:
                continue
            p = sorted(p, key=lambda x: x.get("homeAway") != "home")
            names = [(x.get("team") or x.get("athlete") or {}).get("displayName") for x in p]
            if not all(names) or "TBD" in names:
                continue
            finished = c.get("status", {}).get("type", {}).get("completed", False)
            won = None
            if finished and any(x.get("winner") for x in p):
                won = int(bool(p[0].get("winner")))
            elif finished and sport == "soccer":
                won = 0.5
            yield dict(id=f"{sport}-{c['id']}", sport=sport, date=c.get("date", ""),
                       home=names[0], away=names[1], won=won, finished=finished,
                       ids=[f"#{x['team']['id']}" for x in p] if sport == "soccer" else None)

def volleyball(day):
    for e in get(SDB + day.isoformat()).get("events") or []:
        sport = "volleyball-" + ("women" if "women" in e["strLeague"].lower() else "men")
        h, a = e.get("intHomeScore"), e.get("intAwayScore")
        finished = h not in (None, "") and a not in (None, "") and e.get("strStatus") in ("FT", "AOT", "Match Finished")
        won = int(int(h) > int(a)) if finished and h != a else None
        yield dict(id="v-" + e["idEvent"], sport=sport, date=e.get("strTimestamp") or e["dateEvent"],
                   home=e["strHomeTeam"], away=e["strAwayTeam"], won=won, finished=finished)

def starts(text):
    try:
        d = datetime.fromisoformat(text.replace("Z", "+00:00"))
    except ValueError:
        return datetime.min.replace(tzinfo=timezone.utc)
    return d if d.tzinfo else d.replace(tzinfo=timezone.utc)

def main(back):
    try:
        state = json.load(open("data/state.json"))
    except FileNotFoundError:
        state = {"ratings": {}, "done": []}
    if state.get("v") != 3:  # keep volleyball, rebuild the rest from history
        state = {"v": 3, "ratings": {k: v for k, v in state["ratings"].items() if k.startswith("volleyball")},
                 "done": [i for i in state["done"] if i.startswith("v-")]}
    done, upcoming, today = set(state["done"]), {}, date.today()
    pending = state.setdefault("pending", {})
    try:
        history = json.load(open("docs/history.json"))
    except FileNotFoundError:
        history = []
    for offset in range(-back, 8):
        day = today + timedelta(days=offset)
        found = [m for sport, path in LEAGUES for m in espn(sport, path, day)]
        if -3 <= offset <= 3:
            found += list(volleyball(day))
            time.sleep(2)
        for m in sorted(found, key=lambda x: x["date"]):
            table = state["ratings"].setdefault(m["sport"], {})
            h, a = m.get("ids") or (key(m["home"]), key(m["away"]))
            if m["won"] is not None:
                if m["id"] not in done:
                    old = pending.pop(m["id"], None)
                    if old:
                        history.append(old | {"result": {1: "home", 0: "away"}.get(m["won"], "draw")})
                    update(table, h, a, m["won"], K.get(m["sport"].split("-")[0], 24), HOME.get(m["sport"].split("-")[0], 0))
                    done.add(m["id"])
            elif not m["finished"] and offset >= 0:
                upcoming[m["id"]] = m
        time.sleep(1)
    out = []
    for m in upcoming.values():
        if m["id"] in done:
            continue
        t = state["ratings"][m["sport"]]
        h, a = map(t.get, m.get("ids") or (key(m["home"]), key(m["away"])))
        p = draw = None
        if h and a and min(h[1], a[1]) >= 5:
            e = prob(h[0], a[0], HOME.get(m["sport"].split("-")[0], 0))
            if m["sport"] == "soccer":
                d = 0.27 * (1 - abs(2 * e - 1))
                e, draw = e - d / 2, round(100 * d)
            p = round(100 * e)
        out.append({k: m[k] for k in ("sport", "date", "home", "away")} | {"home_percent": p, "draw_percent": draw})
        if p is not None and starts(m["date"]) > datetime.now(timezone.utc):
            pending[m["id"]] = out[-1]
    limit = datetime.now(timezone.utc) - timedelta(days=10)
    state["pending"] = {i: x for i, x in pending.items() if starts(x["date"]) > limit}
    json.dump(history[-3000:], open("docs/history.json", "w"), ensure_ascii=False)
    state["done"] = sorted(done)
    json.dump(state, open("data/state.json", "w"), ensure_ascii=False)
    json.dump(sorted(out, key=lambda x: x["date"]), open("docs/data.json", "w"), ensure_ascii=False, indent=1)
    print(len(out), "upcoming")

if __name__ == "__main__":
    main(int(sys.argv[1]) if len(sys.argv) > 1 else 3)
