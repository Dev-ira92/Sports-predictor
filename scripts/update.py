import json, math, re, sys, time, urllib.request, urllib.error
import apisports
import leagues
import pandascore
import cfbd
from concurrent.futures import ThreadPoolExecutor
import footballdata
import odds
from datetime import date, timedelta
from common import key, prob, update
from calibration import calibrate_probabilities, add_calibration_result
from results_archive import update_file as update_results_archive
from model import (soccer_probabilities, update_soccer, score_probabilities,
                   record_form, form_adjustment, form_summary, score_form_summary,
                   blended_soccer_probabilities, blended_basketball_probabilities, blended_tennis_probabilities, blended_volleyball_probabilities, blended_nhl_probabilities, blended_mlb_probabilities, blended_nfl_probabilities, BASKETBALL_PRIORS)

ESPN = "https://site.api.espn.com/apis/site/v2/sports/"
SDB = "https://www.thesportsdb.com/api/v1/json/123/eventsday.php?s=Volleyball&d="
K = {"nba": 20, "wnba": 20, "nbl": 20, "ncaa": 20, "ncaaw": 20, "atp": 32, "wta": 32, "hockey": 8, "baseball": 4, "nhl": 8, "mlb": 4, "nfl": 20, "ncaaf": 20, "soccer": 24, "volleyball": 24}
HOME = {"nba": 100, "wnba": 100, "nbl": 100, "ncaa": 100, "ncaaw": 100, "nfl": 55, "ncaaf": 55, "handball": 60, "rugby": 60, "basketball": 80, "hockey": 35, "baseball": 25, "nhl": 35, "mlb": 25, "soccer": 65}
LEAGUES = [("nba", "basketball/nba"), ("wnba", "basketball/wnba"), ("nbl", "basketball/nbl"),
           ("ncaa", "basketball/mens-college-basketball"), ("ncaaw", "basketball/womens-college-basketball"),
           ("atp", "tennis/atp"), ("wta", "tennis/wta"), ("nhl", "hockey/nhl"), ("mlb", "baseball/mlb"),
           ("nfl", "football/nfl"), ("soccer", "soccer/all")]

calls = fails = 0

# Margin that counts as a normal win. Sports not listed ignore the margin.
MARGIN_UNIT = {"basketball": 8, "soccer": 1, "nba": 8, "wnba": 8, "nbl": 8, "ncaa": 8, "ncaaw": 8, "nfl": 7, "ncaaf": 7}


def margin_multiplier(sport, result, home_score, away_score):
    unit = MARGIN_UNIT.get(sport)
    if not unit or result == 0.5 or home_score is None or away_score is None:
        return 1.0
    return math.log2(1 + max(1, abs(home_score - away_score)) / unit)

NAMES = {"basketball/nba": "NBA", "basketball/wnba": "WNBA", "basketball/nbl": "NBL", "hockey/nhl": "NHL",
         "basketball/mens-college-basketball": "NCAA Men", "basketball/womens-college-basketball": "NCAA Women",
         "baseball/mlb": "MLB", "football/nfl": "NFL"}

def league_id(path, ev):
    """Return ESPN's competition slug, falling back to the explicit feed path."""
    slug = str(ev.get("season", {}).get("slug", "") or "").lower()
    slug = re.sub(r"^\d{4}(?:-\d{2})?-", "", slug)
    if slug and slug != "all":
        return slug
    return path.rsplit("/", 1)[-1] if "/" in path else ""

def league(path, ev):
    if path.startswith("soccer"):
        slug = league_id(path, ev)
        return slug.replace(".", " ").replace("-", " ").title()
    return NAMES.get(path) or ev.get("name", "")

def get(url, retries=3):
    """Fetch JSON with bounded retries and Retry-After support."""
    global calls, fails
    for attempt in range(retries):
        calls += 1
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
            with urllib.request.urlopen(req, timeout=30) as response:
                return json.load(response)
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return {}  # A missing date/endpoint is not necessarily an outage.
            if e.code not in (408, 425, 429, 500, 502, 503, 504) or attempt == retries - 1:
                fails += 1
                print("skip", url, e)
                return {}
            retry_after = e.headers.get("Retry-After")
            try:
                delay = min(30.0, max(1.0, float(retry_after))) if retry_after else 2.0 ** attempt
            except ValueError:
                delay = 2.0 ** attempt
            time.sleep(delay)
        except Exception as e:
            if attempt == retries - 1:
                fails += 1
                print("skip", url, e)
                return {}
            time.sleep(2.0 ** attempt)
    return {}


def _score(value):
    """Parse an ESPN competitor score only when it is a plain numeric score."""
    try:
        text = str(value).strip()
        return int(float(text)) if text and re.fullmatch(r"\d+(?:\.0+)?", text) else None
    except (TypeError, ValueError):
        return None


def _competition_result(competition, sport, competitors):
    """Return (finished, result, home_score, away_score), rejecting invalid finals."""
    status = competition.get("status", {}).get("type", {})
    if not status.get("completed"):
        return False, None, None, None
    status_name = str(status.get("name", "")).lower()
    if any(word in status_name for word in ("cancel", "postpon", "suspend", "abandon", "delay")):
        return True, None, None, None
    home_score, away_score = _score(competitors[0].get("score")), _score(competitors[1].get("score"))
    winners = [bool(item.get("winner")) for item in competitors]
    if winners.count(True) == 1:
        result = 1.0 if winners[0] else 0.0
    elif sport == "soccer" and home_score is not None and away_score is not None:
        result = 1.0 if home_score > away_score else 0.0 if home_score < away_score else 0.5
    elif sport != "soccer" and home_score is not None and away_score is not None and home_score != away_score:
        result = 1.0 if home_score > away_score else 0.0
    else:
        result = None
    return True, result, home_score, away_score

def espn(sport, path, day, span=None):
    span = span or f"{day:%Y%m%d}"
    data = get(f"{ESPN}{path}/scoreboard?dates={span}&limit=1000" + ("&groups=50" if "college" in path else ""))
    # Groupings often repeat competitions already present on the event.
    for ev in data.get("events", []):
        competitions = {}
        for competition in ev.get("competitions", []):
            competitions[str(competition.get("id", id(competition)))] = competition
        for grouping in ev.get("groupings", []):
            for competition in grouping.get("competitions", []):
                competitions[str(competition.get("id", id(competition)))] = competition
        for competition in competitions.values():
            competitors = competition.get("competitors", [])
            if len(competitors) != 2:
                continue
            competitors = sorted(competitors, key=lambda x: x.get("homeAway") != "home")
            names = [((item.get("team") or item.get("athlete") or {}).get("displayName")) for item in competitors]
            if not all(names) or any("TBD" in name.upper() for name in names):
                continue
            finished, won, home_score, away_score = _competition_result(competition, sport, competitors)
            team_ids = []
            for item in competitors:
                team = item.get("team") or item.get("athlete") or {}
                team_ids.append(f"#{team['id']}" if team.get("id") else key(team.get("displayName", "")))
            yield dict(league=league(path, ev), league_id=league_id(path, ev), id=f"{sport}-{competition.get('id', ev.get('id', 'unknown'))}",
                       sport=sport, date=competition.get("date", ev.get("date", "")),
                       home=names[0], away=names[1], won=won, finished=finished,
                       home_score=home_score, away_score=away_score,
                       ids=team_ids if sport == "soccer" else None)

def volleyball(day):
    for e in get(SDB + day.isoformat()).get("events") or []:
        sport = "volleyball-" + ("women" if "women" in e["strLeague"].lower() else "men")
        h, a = e.get("intHomeScore"), e.get("intAwayScore")
        finished = h not in (None, "") and a not in (None, "") and e.get("strStatus") in ("FT", "AOT", "Match Finished")
        won = int(int(h) > int(a)) if finished and h != a else None
        yield dict(league=e["strLeague"], id="v-" + e["idEvent"], sport=sport, date=e.get("strTimestamp") or e["dateEvent"],
                   home=e["strHomeTeam"], away=e["strAwayTeam"], won=won, finished=finished,
                   home_score=int(h) if finished else None, away_score=int(a) if finished else None)

def record_score(stats, names, prediction, actual_label, actual_index):
    """Accumulate accuracy, proper scoring rules, and confidence calibration.

    Row layout: [correct, total, brier_sum, logloss_sum,
                 then seven (count, confidence_sum, correct_sum) bins].
    Confidence bins cover [0,.4), [.4,.5), [.5,.6), ... [.9,1.0].
    """
    probs = prediction.get("probs")
    pick = prediction.get("pick")
    correct = int(pick == actual_label)
    brier = logloss = None
    if probs and len(probs) in (2, 3):
        brier, logloss = score_probabilities(probs, actual_index)
        confidence = max(probs)
    else:
        # Legacy records stored only the selected side's probability. Rebuild
        # the home/away ordering from the selected side; never treat the pick
        # probability as if it were always the home probability.
        top = max(0.0, min(1.0, prediction.get("top", 0) / 100))
        if actual_label == "d":
            # A legacy two-way prediction has no recoverable draw probability.
            confidence = None
        else:
            legacy_probs = [top, 1 - top] if pick == "h" else [1 - top, top]
            legacy_actual = 0 if actual_label == "h" else 1
            brier, logloss = score_probabilities(legacy_probs, legacy_actual)
            confidence = top
    edges = (0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0000001)
    bucket = next((i for i, edge in enumerate(edges) if confidence is not None and confidence < edge), 6) if confidence is not None else None
    for name in names:
        row = stats.setdefault(name, [0, 0, 0.0, 0.0])
        while len(row) < 25:
            row.append(0.0)
        row[0] += correct
        row[1] += 1
        if brier is not None:
            row[2] += brier
            row[3] += logloss
        if bucket is not None:
            offset = 4 + bucket * 3
            row[offset] += 1
            row[offset + 1] += confidence
            row[offset + 2] += correct


def soccer_slugs():
    """Every soccer competition known from the ESPN catalogue and the built-in table."""
    slugs = set(leagues.SOCCER)
    try:
        with open("docs/leagues.json", encoding="utf-8") as f:
            slugs |= {x["id"] for x in json.load(f)["leagues"] if x.get("sport") == "soccer"}
    except (OSError, ValueError, KeyError):
        pass
    return sorted(slugs - {"all"})

def all_soccer(first, last):
    """soccer/all may leave competitions out, so ask each league too, one day per request.
    This is an extra source: its failures never count towards aborting the update."""
    global calls, fails
    days = [first + timedelta(days=n) for n in range((last - first).days + 1)]

    def one(job):
        slug, day = job
        try:
            return list(espn("soccer", "soccer/" + slug, day))
        except Exception as exc:  # one broken league must not stop the update
            print("skip", slug, exc)
            return []

    before = calls, fails
    by_day = {}
    with ThreadPoolExecutor(8) as pool:
        for rows in pool.map(one, [(s, d) for s in soccer_slugs() for d in days]):
            for m in rows:
                by_day.setdefault(m["date"][:10], {})[m["id"]] = m
    calls, fails = before
    return by_day

def main(back):
    try:
        state = json.load(open("data/state.json"))
    except FileNotFoundError:
        state = {"ratings": {}, "done": []}
    version = state.get("v", 0)
    if version < 4:  # rebuild legacy mixed basketball rating pools
        back = max(back, 365)
        state = {"ratings": {k: v for k, v in state.get("ratings", {}).items() if k.startswith("volleyball")},
                 "done": [i for i in state.get("done", []) if i.startswith("v-")],
                 "pred": {next((n + i[len(o):] for o, n in (("nba-w-", "wnba-"), ("nba-nbl-", "nbl-"),
                                ("nba-ncaaw-", "ncaaw-"), ("nba-ncaa-", "ncaa-")) if i.startswith(o)), i): q
                          for i, q in state.get("pred", {}).items()},
                 "stats": state.get("stats", {})}
    elif version < 5:  # retain valid v4 ratings and reconstruct recent-form history
        back = max(back, 365)
    elif version < 6:  # reconstruct score history for the soccer goal model
        back = max(back, 365)
    state["v"] = 13
    state.setdefault("ratings", {})
    state.setdefault("done", [])
    form = state.setdefault("form", {})
    calibration = state.setdefault("calibration", {})
    done, upcoming, today = set(state["done"]), {}, date.today()
    archived_matches = []
    pred, stats = state.setdefault("pred", {}), state.setdefault("stats", {})
    extra_soccer = all_soccer(today - timedelta(days=1), today + timedelta(days=7))
    esports = pandascore.by_day(today - timedelta(days=back), today + timedelta(days=7))
    college = cfbd.by_day(today - timedelta(days=back), today + timedelta(days=7))
    for offset in range(-back, 8):
        day = today + timedelta(days=offset)
        found = [m for sport, path in LEAGUES for m in espn(sport, path, day)]
        seen = {m["id"] for m in found}
        found += [m for i, m in extra_soccer.get(day.isoformat(), {}).items() if i not in seen]
        found += list(esports.get(day.isoformat(), {}).values())
        found += list(college.get(day.isoformat(), {}).values())
        if -3 <= offset <= 3:
            found += list(volleyball(day))
            time.sleep(2)
        if -1 <= offset <= 1:
            found += apisports.football(day)
            for sport in apisports.HOSTS:
                extra = apisports.games(sport, day)
                if sport == "volleyball":  # skip matches the old volleyball source already has
                    def pair(x):
                        return tuple(key(n.removesuffix(" W")) for n in (x["home"], x["away"]))
                    known = {pair(x) for x in found if x["sport"].startswith("volleyball-")}
                    extra = [x for x in extra if pair(x) not in known]
                found += extra
        archived_matches.extend(m for m in found if m.get("finished") and m.get("won") is not None)
        for m in sorted(found, key=lambda x: x["date"]):
            table = state["ratings"].setdefault(m["sport"], {})
            h, a = m.get("ids") or (key(m["home"]), key(m["away"]))
            if m["won"] is not None:
                # Build a deduplicated, last-10 results form table independently
                # of Elo's done-set so historical form can be reconstructed safely.
                record_form(form, m["sport"], h, a, m["won"], m["id"], m["date"],
                            m.get("home_score"), m.get("away_score"))
                if m["id"] in pred:  # score the prediction saved before the result
                    q = pred.pop(m["id"])
                    actual_label = {1: "h", 0.5: "d", 0: "a"}[m["won"]]
                    actual = {"h": 0, "d": 1, "a": 2}[actual_label] if m["sport"] == "soccer" else (0 if actual_label == "h" else 1)
                    record_score(stats, ["all", m["sport"], "league:" + m["league"]] + (["strict"] if q.get("strong") else []), q, actual_label, actual)
                    calibration[m["sport"]] = add_calibration_result(
                        calibration.get(m["sport"], []), q.get("raw_probs"), actual)
                if m["id"] not in done:
                    base_sport = m["sport"].split("-")[0]
                    k_value = K.get(base_sport, 24) * margin_multiplier(
                        m["sport"], m["won"], m.get("home_score"), m.get("away_score"))
                    if m["sport"] == "soccer":
                        update_soccer(table, h, a, m["won"], k_value, HOME.get(base_sport, 0))
                    else:
                        update(table, h, a, m["won"], k_value, HOME.get(base_sport, 0))
                    done.add(m["id"])
            elif not m["finished"] and offset >= 0:
                upcoming[m["id"]] = m
        time.sleep(1)
    if fails > calls * 0.3:  # sources are down: keep the previous files
        sys.exit(f"{fails}/{calls} requests failed, nothing saved")
    archive_count, archive_added = update_results_archive("docs/results.json", archived_matches)
    print("results archive:", archive_count, "total,", archive_added, "new")
    out = []
    events = odds.fetch({m["sport"] for m in upcoming.values()}) + apisports.fetch() + footballdata.fetch()
    for m in upcoming.values():
        if m["id"] in done:
            continue
        t = state["ratings"][m["sport"]]
        h_key, a_key = m.get("ids") or (key(m["home"]), key(m["away"]))
        h, a = t.get(h_key), t.get(a_key)
        p = draw = away_percent = None
        probs = None
        goal_meta = basketball_meta = tennis_meta = volleyball_meta = nhl_meta = mlb_meta = nfl_meta = None
        h_form, h_form_n = form_summary(form, m["sport"], h_key)
        a_form, a_form_n = form_summary(form, m["sport"], a_key)
        h_scored, h_conceded, h_score_n = score_form_summary(form, m["sport"], h_key)
        a_scored, a_conceded, a_score_n = score_form_summary(form, m["sport"], a_key)
        if h and a and min(h[1], a[1]) >= 5:
            base_sport = m["sport"].split("-")[0]
            is_tennis = base_sport in ("atp", "wta")
            home_rating = h[0] if is_tennis else h[0] + form_adjustment(form, m["sport"], h_key)
            away_rating = a[0] if is_tennis else a[0] + form_adjustment(form, m["sport"], a_key)
            if m["sport"] == "soccer":
                probs, goal_meta = blended_soccer_probabilities(
                    form, h_key, a_key, home_rating, away_rating, HOME.get(base_sport, 0))
                basketball_meta = None
                tennis_meta = None
                volleyball_meta = None
            elif is_tennis:
                probs, tennis_meta = blended_tennis_probabilities(
                    form, base_sport, h_key, a_key, home_rating, away_rating)
                goal_meta = basketball_meta = None
                volleyball_meta = None
            elif base_sport in BASKETBALL_PRIORS:
                probs, basketball_meta = blended_basketball_probabilities(
                    form, base_sport, h_key, a_key, home_rating, away_rating,
                    HOME.get(base_sport, 0))
                goal_meta = None
                tennis_meta = None
                volleyball_meta = None
            elif m["sport"].startswith("volleyball-"):
                probs, volleyball_meta = blended_volleyball_probabilities(
                    form, m["sport"], h_key, a_key, home_rating, away_rating,
                    HOME.get(base_sport, 0))
                goal_meta = basketball_meta = tennis_meta = nhl_meta = None
            elif m["sport"] == "nhl":
                probs, nhl_meta = blended_nhl_probabilities(
                    form, h_key, a_key, home_rating, away_rating, HOME.get(base_sport, 35))
                goal_meta = basketball_meta = tennis_meta = volleyball_meta = mlb_meta = None
            elif m["sport"] == "mlb":
                probs, mlb_meta = blended_mlb_probabilities(
                    form, h_key, a_key, home_rating, away_rating, HOME.get(base_sport, 25))
                goal_meta = basketball_meta = tennis_meta = volleyball_meta = nhl_meta = nfl_meta = None
            elif m["sport"] == "nfl":
                probs, nfl_meta = blended_nfl_probabilities(
                    form, h_key, a_key, home_rating, away_rating, HOME.get(base_sport, 55))
                goal_meta = basketball_meta = tennis_meta = volleyball_meta = nhl_meta = mlb_meta = None
            else:
                goal_meta = None
                basketball_meta = None
                tennis_meta = None
                volleyball_meta = None
                nhl_meta = None
                mlb_meta = None
                nfl_meta = None
                home_probability = prob(home_rating, away_rating, HOME.get(base_sport, 0))
                probs = [home_probability, 1 - home_probability]
            p = round(100 * probs[0])
            if m["sport"] == "soccer":
                draw = round(100 * probs[1])
                away_percent = max(0, 100 - p - draw)
            else:
                away_percent = 100 - p
        calibration_meta = {"temperature": 1.0, "samples": len(calibration.get(m["sport"], [])), "applied": False}
        raw_probs = list(probs) if probs is not None else None
        if probs is not None:
            probs, calibration_meta = calibrate_probabilities(
                probs, calibration.get(m["sport"], []))
        market_probs = odds.market(m, events)
        probs = odds.blend(probs, market_probs)
        if probs is not None:
            # Show the same numbers that get scored (calibrated and blended).
            p = round(100 * probs[0])
            if m["sport"] == "soccer":
                draw = round(100 * probs[1])
                away_percent = max(0, 100 - p - draw)
            else:
                draw, away_percent = None, 100 - p
            labels = ("h", "d", "a") if m["sport"] == "soccer" else ("h", "a")
            best_index = max(range(len(probs)), key=lambda i: probs[i])
            best = labels[best_index]
            top = round(100 * probs[best_index])
            # Strict mark: high chance, enough games, and model and market agree.
            def favourite(values):
                return max(range(len(values)), key=lambda i: values[i])
            strong = bool(probs[best_index] >= 0.70 and h and a and min(h[1], a[1]) >= 10
                          and market_probs and raw_probs
                          and favourite(market_probs) == favourite(raw_probs) == best_index)
            pred[m["id"]] = {"pick": best, "top": top, "probs": probs, "raw_probs": raw_probs, "strong": strong}
        if probs is None and m.get("api") and m["sport"] != "volleyball":
            continue  # listed once both teams have enough results
        out.append({k: m.get(k, "") for k in ("id", "sport", "league", "league_id", "country", "competition", "date", "home", "away")} | {
            "market_used": market_probs is not None,
            "strong": probs is not None and pred[m["id"]]["strong"],
            "home_percent": p, "draw_percent": draw, "away_percent": away_percent,
            "home_form": round(h_form * 100) if h_form is not None else None,
            "away_form": round(a_form * 100) if a_form is not None else None,
            "home_form_games": h_form_n, "away_form_games": a_form_n,
            "home_avg_scored": round(h_scored, 2) if h_scored is not None else None,
            "home_avg_conceded": round(h_conceded, 2) if h_conceded is not None else None,
            "away_avg_scored": round(a_scored, 2) if a_scored is not None else None,
            "away_avg_conceded": round(a_conceded, 2) if a_conceded is not None else None,
            "home_score_games": h_score_n, "away_score_games": a_score_n,
            "calibration_temperature": calibration_meta["temperature"],
            "calibration_samples": calibration_meta["samples"],
            "calibration_applied": calibration_meta["applied"],
            "prediction_model": ("elo-form-dixon-coles-v1" if m["sport"] == "soccer" else "elo-form-basketball-margin-v1" if m["sport"].split("-")[0] in BASKETBALL_PRIORS else "elo-tennis-form-v1" if m["sport"].split("-")[0] in ("atp", "wta") else "elo-volleyball-score-margin-v1" if m["sport"].startswith("volleyball-") else "elo-nhl-final-goals-v1" if m["sport"] == "nhl" else "elo-mlb-final-runs-v1" if m["sport"] == "mlb" else "elo-nfl-final-points-margin-v1" if m["sport"] == "nfl" else "elo-form-v2"),
            "expected_home_goals": goal_meta["home_goals"] if m["sport"] == "soccer" and goal_meta else None,
            "expected_away_goals": goal_meta["away_goals"] if m["sport"] == "soccer" and goal_meta else None,
            "goal_model_weight": goal_meta["score_weight"] if m["sport"] == "soccer" and goal_meta else None,
            "expected_home_points": basketball_meta["home_points"] if m["sport"].split("-")[0] in BASKETBALL_PRIORS and basketball_meta else None,
            "expected_away_points": basketball_meta["away_points"] if m["sport"].split("-")[0] in BASKETBALL_PRIORS and basketball_meta else None,
            "expected_point_margin": basketball_meta["expected_margin"] if m["sport"].split("-")[0] in BASKETBALL_PRIORS and basketball_meta else None,
            "basketball_model_weight": basketball_meta["score_weight"] if m["sport"].split("-")[0] in BASKETBALL_PRIORS and basketball_meta else None,
            "tennis_form_weight": tennis_meta["form_weight"] if m["sport"].split("-")[0] in ("atp", "wta") and tennis_meta else None,
            "tennis_home_recent_win_rate": tennis_meta["home_recent_win_rate"] if m["sport"].split("-")[0] in ("atp", "wta") and tennis_meta else None,
            "tennis_away_recent_win_rate": tennis_meta["away_recent_win_rate"] if m["sport"].split("-")[0] in ("atp", "wta") and tennis_meta else None,
            "expected_home_match_score": volleyball_meta["expected_home_match_score"] if m["sport"].startswith("volleyball-") and volleyball_meta else None,
            "expected_away_match_score": volleyball_meta["expected_away_match_score"] if m["sport"].startswith("volleyball-") and volleyball_meta else None,
            "expected_match_score_margin": volleyball_meta["expected_match_score_margin"] if m["sport"].startswith("volleyball-") and volleyball_meta else None,
            "volleyball_model_weight": volleyball_meta["score_weight"] if m["sport"].startswith("volleyball-") and volleyball_meta else None,
            "expected_home_final_goals": nhl_meta["expected_home_final_goals"] if m["sport"] == "nhl" and nhl_meta else None,
            "expected_away_final_goals": nhl_meta["expected_away_final_goals"] if m["sport"] == "nhl" and nhl_meta else None,
            "nhl_model_weight": nhl_meta["score_weight"] if m["sport"] == "nhl" and nhl_meta else None,
            "nhl_probability_type": nhl_meta["probability_type"] if m["sport"] == "nhl" and nhl_meta else None,
            "nhl_regulation_probabilities_available": nhl_meta["regulation_probabilities_available"] if m["sport"] == "nhl" and nhl_meta else None,
            "nhl_goalie_adjustment_available": nhl_meta["goalie_adjustment_available"] if m["sport"] == "nhl" and nhl_meta else None,
            "expected_home_final_runs": mlb_meta["expected_home_final_runs"] if m["sport"] == "mlb" and mlb_meta else None,
            "expected_away_final_runs": mlb_meta["expected_away_final_runs"] if m["sport"] == "mlb" and mlb_meta else None,
            "mlb_model_weight": mlb_meta["score_weight"] if m["sport"] == "mlb" and mlb_meta else None,
            "mlb_probability_type": mlb_meta["probability_type"] if m["sport"] == "mlb" and mlb_meta else None,
            "mlb_regulation_probabilities_available": mlb_meta["regulation_probabilities_available"] if m["sport"] == "mlb" and mlb_meta else None,
            "mlb_pitcher_adjustment_available": mlb_meta["pitcher_adjustment_available"] if m["sport"] == "mlb" and mlb_meta else None,
            "expected_home_final_points": nfl_meta["expected_home_final_points"] if m["sport"] == "nfl" and nfl_meta else None,
            "expected_away_final_points": nfl_meta["expected_away_final_points"] if m["sport"] == "nfl" and nfl_meta else None,
            "expected_final_point_margin": nfl_meta["expected_final_point_margin"] if m["sport"] == "nfl" and nfl_meta else None,
            "nfl_model_weight": nfl_meta["score_weight"] if m["sport"] == "nfl" and nfl_meta else None,
            "nfl_probability_type": nfl_meta["probability_type"] if m["sport"] == "nfl" and nfl_meta else None,
            "nfl_regulation_probabilities_available": nfl_meta["regulation_probabilities_available"] if m["sport"] == "nfl" and nfl_meta else None,
            "nfl_player_injury_adjustment_available": nfl_meta["player_injury_adjustment_available"] if m["sport"] == "nfl" and nfl_meta else None})
    state["form"] = form
    state["calibration"] = calibration
    state["done"] = sorted(done)
    json.dump(state, open("data/state.json", "w"), ensure_ascii=False)
    json.dump(sorted(out, key=lambda x: x["date"]), open("docs/data.json", "w"), ensure_ascii=False, indent=1)
    json.dump(stats, open("docs/stats.json", "w"))
    print(len(out), "upcoming")

if __name__ == "__main__":
    main(int(sys.argv[1]) if len(sys.argv) > 1 else 3)
