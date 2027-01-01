"""Football odds from API-Sports, shaped like The Odds API events. No key = no-op."""
import json, os, time, urllib.request
from datetime import date, timedelta

DEFAULT_KEY = "19169349cd8ecfdac62b32f80e3ee7e2"
KEY = os.environ.get("APISPORTS_KEY", "").strip() or DEFAULT_KEY
BASE = "https://v3.football.api-sports.io/"
BUDGET = int(os.environ.get("APISPORTS_MAX_CALLS") or 80)  # free plan: 100 a day


def fetch(get=None, days=(0, 1)):
    if not KEY:
        return []
    used = 0

    def call(path):
        nonlocal used
        if used >= BUDGET:
            return {}
        used += 1
        try:
            if get:
                data = get(path)
            else:
                request = urllib.request.Request(BASE + path, headers={"x-apisports-key": KEY})
                with urllib.request.urlopen(request, timeout=30) as response:
                    data = json.load(response)
                time.sleep(7)  # per-minute limit
        except Exception as e:
            print("apisports skipped:", type(e).__name__, getattr(e, "code", ""))
            used = BUDGET  # stop: do not hammer a failing or blocked account
            return {}
        if data.get("errors"):
            print("apisports error:", data["errors"])
            used = BUDGET if not isinstance(data["errors"], dict) or "plan" not in data["errors"] else used
            return {}
        return data

    events = []
    for offset in days:
        day = date.today() + timedelta(days=offset)
        games = {g["fixture"]["id"]: g for g in call(f"fixtures?date={day}").get("response", [])}
        page, pages = 1, 1
        while games and page <= min(pages, 3):  # free plan: page 3 at most
            data = call(f"odds?date={day}&page={page}")
            pages = data.get("paging", {}).get("total", 0)
            for item in data.get("response", []):
                game = games.get(item.get("fixture", {}).get("id"))
                if game:
                    events.append(_event(game, item))
            page += 1
    print(f"apisports: {len(events)} matches with odds, {used} calls")
    return events


def _event(game, item):
    home, away = game["teams"]["home"]["name"], game["teams"]["away"]["name"]
    names = {"Home": home, "Draw": "Draw", "Away": away}
    books = []
    for book in item.get("bookmakers", []):
        for bet in book.get("bets", []):
            if bet.get("name") == "Match Winner":
                books.append({"markets": [{"key": "h2h", "outcomes": [
                    {"name": names[v["value"]], "price": float(v["odd"])}
                    for v in bet.get("values", []) if v.get("value") in names]}]})
    return {"home_team": home, "away_team": away,
            "commence_time": game["fixture"]["date"], "bookmakers": books}


HOSTS = {"handball": "v1.handball", "rugby": "v1.rugby",
         "basketball": "v1.basketball", "volleyball": "v1.volleyball",
         "hockey": "v1.hockey", "baseball": "v1.baseball"}
FINISHED = ("FT", "AET", "AOT", "AP", "PEN")
# These leagues already come from ESPN.
ESPN_LEAGUES = ("nba", "wnba", "ncaa", "ncaab", "ncaaw", "ncaa women")


def _from_espn(game):
    name = str(game.get("league", {}).get("name", "")).lower()
    country = str(game.get("country", {}).get("name", "")).lower()
    if name in ("nhl", "mlb") or name.startswith("mlb "):
        return True
    return name in ESPN_LEAGUES or (name == "nbl" and country == "australia")


def games(sport, day, get=None):
    """Matches of one day in update.py's shape. Free plan: yesterday to tomorrow only."""
    if not KEY:
        return []
    url = f"https://{HOSTS[sport]}.api-sports.io/games?date={day}"
    try:
        if get:
            data = get(url)
        else:
            request = urllib.request.Request(url, headers={"x-apisports-key": KEY})
            with urllib.request.urlopen(request, timeout=30) as response:
                data = json.load(response)
            time.sleep(7)
    except Exception as e:
        print("apisports skipped:", sport, type(e).__name__, getattr(e, "code", ""))
        return []
    if data.get("errors"):
        print("apisports error:", sport, data["errors"])
    out = []
    for g in data.get("response", []):
        try:
            status = g["status"]["short"]
            if sport in ("basketball", "hockey", "baseball") and _from_espn(g):
                continue
            h, a = g["scores"]["home"], g["scores"]["away"]
            if isinstance(h, dict):  # basketball reports points per quarter plus a total
                h, a = h.get("total"), a.get("total")
            done = status in FINISHED and h is not None and a is not None
            if not done and status != "NS":
                continue
            out.append(dict(
                league=g["league"]["name"], id=f"{sport}-{g['id']}", sport=sport, date=g["date"],
                home=g["teams"]["home"]["name"], away=g["teams"]["away"]["name"],
                # Draws are left unrated: the two-way model has no draw outcome.
                won=(1.0 if h > a else 0.0) if done and h != a else None, finished=done,
                home_score=int(h) if done else None, away_score=int(a) if done else None,
                # Team ids keep same-named teams (men, women, countries) apart.
                ids=[f"#{g['teams'][side]['id']}" for side in ("home", "away")], api=True))
        except (KeyError, TypeError, ValueError):
            continue
    return out


# Football countries that ESPN does not list.
COUNTRIES = {"Iran", "United-Arab-Emirates", "Qatar", "Iraq", "Jordan", "Oman", "Kuwait", "Bahrain",
             "Uzbekistan", "Egypt", "Morocco", "Algeria", "Tunisia"}


def football(day, get=None):
    """One request returns the whole world for a day; keep COUNTRIES. Free plan: yesterday to tomorrow."""
    if not KEY:
        return []
    url = f"{BASE}fixtures?date={day}"
    try:
        if get:
            data = get(url)
        else:
            request = urllib.request.Request(url, headers={"x-apisports-key": KEY})
            with urllib.request.urlopen(request, timeout=30) as response:
                data = json.load(response)
            time.sleep(7)
    except Exception as e:
        print("apisports skipped: football", type(e).__name__, getattr(e, "code", ""))
        return []
    if data.get("errors"):
        print("apisports error: football", data["errors"])
    out = []
    for g in data.get("response", []):
        try:
            league, status = g["league"], g["fixture"]["status"]["short"]
            if league["country"] not in COUNTRIES:
                continue
            h, a = g["goals"]["home"], g["goals"]["away"]
            done = status in FINISHED and h is not None and a is not None
            if not done and status != "NS":
                continue
            country = league["country"].replace("-", " ")
            out.append(dict(
                league=league["name"], competition=league["name"], country=country,
                league_id=f"as-{league['id']}", id=f"asf-{g['fixture']['id']}", sport="soccer",
                date=g["fixture"]["date"], home=g["teams"]["home"]["name"], away=g["teams"]["away"]["name"],
                won=(1 if h > a else 0 if a > h else 0.5) if done else None, finished=done,
                home_score=h if done else None, away_score=a if done else None,
                # "as" keeps these ids apart from ESPN team ids in the same rating table.
                ids=[f"#as{g['teams'][side]['id']}" for side in ("home", "away")]))
        except (KeyError, TypeError, ValueError):
            continue
    return out
