import json, sys, time, urllib.request
from datetime import date, timedelta
from common import key, prob, update

ESPN = "https://site.api.espn.com/apis/site/v2/sports/"
SDB = "https://www.thesportsdb.com/api/v1/json/123/eventsday.php?s=Volleyball&d="
K = {"nba": 20, "atp": 32, "wta": 32}

def get(url):
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        return json.load(urllib.request.urlopen(req, timeout=30))
    except Exception as e:
        print("skip", url, e)
        return {}

def espn(sport, path, day):
    data = get(f"{ESPN}{path}/scoreboard?dates={day:%Y%m%d}")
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
            yield dict(id=f"{sport}-{c['id']}", sport=sport, date=c.get("date", ""),
                       home=names[0], away=names[1], won=won, finished=finished)

def volleyball(day):
    for e in get(SDB + day.isoformat()).get("events") or []:
        sport = "volleyball-" + ("women" if "women" in e["strLeague"].lower() else "men")
        h, a = e.get("intHomeScore"), e.get("intAwayScore")
        finished = h not in (None, "") and a not in (None, "") and e.get("strStatus") in ("FT", "AOT", "Match Finished")
        won = int(int(h) > int(a)) if finished and h != a else None
        yield dict(id="v-" + e["idEvent"], sport=sport, date=e.get("strTimestamp") or e["dateEvent"],
                   home=e["strHomeTeam"], away=e["strAwayTeam"], won=won, finished=finished)

def main(back):
    try:
        state = json.load(open("data/state.json"))
    except FileNotFoundError:
        state = {"ratings": {}, "done": []}
    done, upcoming, today = set(state["done"]), {}, date.today()
    for offset in range(-back, 4):
        day = today + timedelta(days=offset)
        found = list(espn("nba", "basketball/nba", day))
        if offset >= -3:
            found += list(volleyball(day))
            time.sleep(2)
        found += list(espn("atp", "tennis/atp", day)) + list(espn("wta", "tennis/wta", day))
        for m in sorted(found, key=lambda x: x["date"]):
            table = state["ratings"].setdefault(m["sport"], {})
            h, a = key(m["home"]), key(m["away"])
            if m["won"] is not None:
                if m["id"] not in done:
                    update(table, h, a, m["won"], K.get(m["sport"], 24), 100 if m["sport"] == "nba" else 0)
                    done.add(m["id"])
            elif not m["finished"] and offset >= 0:
                upcoming[m["id"]] = m
        time.sleep(1)
    out = []
    for m in upcoming.values():
        if m["id"] in done:
            continue
        t = state["ratings"][m["sport"]]
        h, a = t.get(key(m["home"])), t.get(key(m["away"]))
        p = None
        if h and a and min(h[1], a[1]) >= 5:
            p = round(100 * prob(h[0], a[0], 100 if m["sport"] == "nba" else 0))
        out.append({k: m[k] for k in ("sport", "date", "home", "away")} | {"home_percent": p})
    state["done"] = sorted(done)
    json.dump(state, open("data/state.json", "w"), ensure_ascii=False)
    json.dump(sorted(out, key=lambda x: x["date"]), open("docs/data.json", "w"), ensure_ascii=False, indent=1)
    print(len(out), "upcoming")

if __name__ == "__main__":
    main(int(sys.argv[1]) if len(sys.argv) > 1 else 3)
