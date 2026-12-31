"""Adds country and competition to soccer matches. To add a league, add one line to SOCCER."""
import json, datetime as dt, urllib.request, re

SOCCER = {  # ESPN slug: (country, competition)
    "eng.1": ("England", "Premier League"), "eng.2": ("England", "Championship"),
    "esp.1": ("Spain", "La Liga"), "ita.1": ("Italy", "Serie A"), "ger.1": ("Germany", "Bundesliga"),
    "fra.1": ("France", "Ligue 1"), "fra.2": ("France", "Ligue 2"), "ned.1": ("Netherlands", "Eredivisie"),
    "por.1": ("Portugal", "Primeira Liga"), "tur.1": ("Turkey", "Super Lig"), "bel.1": ("Belgium", "Pro League"),
    "sco.1": ("Scotland", "Premiership"), "sco.2": ("Scotland", "Championship"),
    "gre.1": ("Greece", "Super League"), "rus.1": ("Russia", "Premier League"),
    "ksa.1": ("Saudi Arabia", "Pro League"), "rsa.1": ("South Africa", "Premiership"),
    "usa.1": ("USA", "MLS"), "mex.1": ("Mexico", "Liga MX"), "bra.1": ("Brazil", "Serie A"),
    "arg.1": ("Argentina", "Liga Profesional"), "aus.1": ("Australia", "A-League"),
    "jpn.1": ("Japan", "J1 League"), "ind.1": ("India", "Super League"),
    "uefa.champions": ("Europe", "Champions League"), "uefa.europa": ("Europe", "Europa League"),
}


# Fallback metadata for competitions returned by the broad soccer/all feed but
# not yet present in the explicit ESPN slug table. This performs no extra API calls.
COUNTRY_HINTS = {
    "England": ("english", "efl", "fa cup"),
    "Spain": ("laliga", "la liga", "copa del rey"),
    "Italy": ("italian", "coppa italia"),
    "Germany": ("german", "dfb pokal"),
    "France": ("french", "ligue 1", "ligue 2", "coupe de france"),
    "Netherlands": ("eredivisie", "dutch"), "Portugal": ("portuguese", "primeira liga"),
    "Turkey": ("turkish", "super lig"), "Scotland": ("scottish",),
    "Saudi Arabia": ("saudi",), "South Korea": ("korean",),
    "Japan": ("j1 league", "japan"), "Australia": ("a-league", "australia"),
    "USA": ("mls", "major league soccer", "us open cup"),
    "Brazil": ("brazil", "brasileiro"), "Argentina": ("argentina", "liga profesional"),
    "Belgium": ("belgian",), "Greece": ("greek",),
    "Russia": ("russian",), "South Africa": ("south african",), "India": ("indian super league",),
    "Mexico": ("liga mx", "mexican"), "Austria": ("austrian",), "Switzerland": ("swiss",),
    "Denmark": ("danish",), "Norway": ("norwegian",), "Sweden": ("swedish",),
    "Poland": ("polish",), "Ukraine": ("ukrainian",), "Croatia": ("croatian",),
    "Czechia": ("czech",), "Romania": ("romanian",), "Ireland": ("irish",),
    "Wales": ("welsh",), "Finland": ("finnish",), "Israel": ("israeli",),
    "Colombia": ("colombian",), "Chile": ("chilean",), "Uruguay": ("uruguayan",),
    "Ecuador": ("ecuadorian",), "Peru": ("peruvian",), "Paraguay": ("paraguayan",),
    "Canada": ("canadian premier",), "New Zealand": ("new zealand",),
}

# ESPN publishes its soccer competition catalogue separately from scoreboards.
# Discover it at runtime instead of maintaining a small hand-written league list.
DROPDOWN_URL = "https://site.api.espn.com/apis/site/v2/leagues/dropdown?sport={sport}"
ESPN_SPORTS = ("soccer", "basketball", "tennis", "hockey", "baseball", "football")
ACTIVE_LEAGUES = {
    "basketball": ("nba", "wnba", "nbl", "mens-college-basketball", "womens-college-basketball"),
    "tennis": ("atp", "wta"), "hockey": ("nhl",), "baseball": ("mlb",),
    "football": ("nfl",), "soccer": ("all",),
}
SPORT_LABELS = {"soccer": "Football / Soccer", "basketball": "Basketball", "tennis": "Tennis",
                "hockey": "Ice hockey", "baseball": "Baseball", "football": "American football",
                "volleyball": "Volleyball", "rugby": "Rugby", "rugby-league": "Rugby league",
                "golf": "Golf", "mma": "MMA", "racing": "Motorsport", "lacrosse": "Lacrosse",
                "cricket": "Cricket", "field-hockey": "Field hockey", "water-polo": "Water polo",
                "australian-football": "Australian football"}
COUNTRY_BY_PREFIX = {
    "eng": "England", "esp": "Spain", "ita": "Italy", "ger": "Germany",
    "fra": "France", "ned": "Netherlands", "por": "Portugal", "tur": "Turkey",
    "bel": "Belgium", "sco": "Scotland", "gre": "Greece", "rus": "Russia",
    "ksa": "Saudi Arabia", "rsa": "South Africa", "usa": "USA", "mex": "Mexico",
    "bra": "Brazil", "arg": "Argentina", "aus": "Australia", "jpn": "Japan",
    "ind": "India", "kor": "South Korea", "aut": "Austria", "sui": "Switzerland",
    "den": "Denmark", "nor": "Norway", "swe": "Sweden", "pol": "Poland",
    "ukr": "Ukraine", "cro": "Croatia", "cze": "Czechia", "rou": "Romania",
    "irl": "Ireland", "wal": "Wales", "fin": "Finland", "isr": "Israel",
    "col": "Colombia", "chi": "Chile", "uru": "Uruguay", "ecu": "Ecuador",
    "per": "Peru", "par": "Paraguay", "can": "Canada", "nzl": "New Zealand",
}
INTERNATIONAL_PREFIXES = ("fifa", "uefa", "caf", "afc", "concacaf", "conmebol", "ofc")

def _slug_from_season(value):
    value = str(value or "").strip().lower()
    value = re.sub(r"^\d{4}(?:-\d{2})?-", "", value)
    return value if value and value != "all" else ""

def _competition_type(name, slug=""):
    text = (str(name) + " " + str(slug)).lower()
    if re.search(r"u(?:1[0-9]|2[0-3])|under[- ]?(?:1[0-9]|2[0-3])|youth|junior", text):
        return "Youth"
    if any(x in text for x in ("women", "woman", "female", "ladies", ".w", "_w")):
        gender = "Women"
    elif any(x in text for x in ("men", "male", ".m", "_m")):
        gender = "Men"
    else:
        gender = "Open / Unspecified"
    if any(x in text for x in ("champions league", "europa league", "conference league", "continental")):
        return "Continental club" if gender == "Open / Unspecified" else "Continental club · " + gender
    if slug.startswith(INTERNATIONAL_PREFIXES) or any(x in text for x in ("world cup", "worldq", "nations league", "olympic", "international friendly", "qualifying")):
        return "National / International" if gender == "Open / Unspecified" else "National / International · " + gender
    if any(x in text for x in ("cup", "pokal", "copa", "coupe", "fa cup")):
        return "Domestic cup" if gender == "Open / Unspecified" else "Domestic cup · " + gender
    if gender != "Open / Unspecified":
        return "Domestic league · " + gender
    if any(x in text for x in ("league", "premier", "serie", "bundesliga", "liga", "division", "championship")):
        return "Domestic league"
    return "Other / Unclassified"

def fetch_catalog(sport="soccer"):
    request = urllib.request.Request(DROPDOWN_URL.format(sport=sport), headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(request, timeout=30) as response:
        payload = json.load(response)
    raw = payload.get("leagues", []) if isinstance(payload, dict) else []
    catalog = {}
    for item in raw:
        if not isinstance(item, dict):
            continue
        slug = str(item.get("slug") or item.get("abbreviation") or "").strip().lower()
        name = str(item.get("name") or item.get("shortName") or slug).strip()
        if not slug:
            continue
        prefix = slug.split(".", 1)[0].split("_", 1)[0]
        country = COUNTRY_BY_PREFIX.get(prefix, "")
        if not country:
            country = infer_country(name)
        catalog[slug] = {
            "id": slug, "sport": sport, "sport_name": SPORT_LABELS.get(sport, sport.title()),
            "name": name, "country": country,
            "competition_type": _competition_type(name, slug),
            "gender": "Women" if "women" in (name + " " + slug).lower() or slug.endswith(".w") else
                      "Men" if "men" in (name + " " + slug).lower() or slug.endswith(".m") else "Open / Unspecified",
            "source": "ESPN dropdown", "verified": True,
        }
    return catalog


def infer_country(competition):
    name = str(competition or "").lower()
    return next((country for country, hints in COUNTRY_HINTS.items()
                 if any(hint in name for hint in hints)), "")



def fetch(slug, span):
    url = f"https://site.api.espn.com/apis/site/v2/sports/soccer/{slug}/scoreboard?dates={span}&limit=500"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.load(r).get("events", [])
    except Exception as e:
        print("skip", slug, e)
        return []


def key(date, home, away):
    return date[:10], home.lower(), away.lower()


def main():
    catalogs = {}
    discovery = {}
    for sport in ESPN_SPORTS:
        try:
            found = fetch_catalog(sport)
            if found:
                catalogs[sport] = found
                discovery[sport] = {"succeeded": True, "count": len(found)}
                print(f"ESPN {sport} catalogue discovered: {len(found)}")
            else:
                discovery[sport] = {"succeeded": False, "count": 0, "reason": "empty catalogue"}
        except Exception as exc:
            discovery[sport] = {"succeeded": False, "count": 0, "reason": str(exc)[:240]}
            print(f"ESPN {sport} catalogue unavailable: {exc}")

    # The soccer fallback preserves the prior behaviour. Other active feeds are
    # listed as candidates only; they are not claimed as API-verified catalogues.
    if not catalogs.get("soccer"):
        catalogs["soccer"] = {slug: {"id": slug, "sport": "soccer", "sport_name": SPORT_LABELS["soccer"],
            "name": name, "country": country, "competition_type": _competition_type(name, slug),
            "gender": "Women" if "women" in name.lower() else "Open / Unspecified",
            "source": "built-in fallback", "verified": False}
            for slug, (country, name) in SOCCER.items()}

    for sport, slugs in ACTIVE_LEAGUES.items():
        target = catalogs.setdefault(sport, {})
        for slug in slugs:
            if slug not in target:
                target[slug] = {"id": slug, "sport": sport, "sport_name": SPORT_LABELS.get(sport, sport.title()),
                    "name": slug.replace("-", " ").title(), "country": "",
                    "competition_type": _competition_type(slug, slug), "gender": "Open / Unspecified",
                    "source": "active scoreboard path", "verified": False}

    flat = [item for catalog in catalogs.values() for item in catalog.values()]
    registry = {
        "source": "ESPN public league dropdown where available; active-feed fallbacks otherwise",
        "updated_at": dt.datetime.now(dt.timezone.utc).isoformat(),
        "discovery": discovery,
        "discovery_succeeded": any(x.get("succeeded") for x in discovery.values()),
        "count": len(flat),
        "verified_count": sum(1 for x in flat if x.get("verified")),
        "leagues": sorted(flat, key=lambda x: (x["sport_name"], x["country"], x["name"])),
    }
    with open("docs/leagues.json", "w", encoding="utf-8") as f:
        json.dump(registry, f, ensure_ascii=False, indent=2)

    # Map active ESPN feed keys to the slug used by its league endpoint.
    sport_paths = {"nba": ("basketball", "nba"), "wnba": ("basketball", "wnba"),
        "nbl": ("basketball", "nbl"), "ncaa": ("basketball", "mens-college-basketball"),
        "ncaaw": ("basketball", "womens-college-basketball"), "atp": ("tennis", "atp"),
        "wta": ("tennis", "wta"), "nhl": ("hockey", "nhl"), "mlb": ("baseball", "mlb"),
        "nfl": ("football", "nfl"), "soccer": ("soccer", "all")}
    for path in ("docs/data.json", "docs/history.json", "docs/results.json"):
        try:
            with open(path, encoding="utf-8") as f:
                rows = json.load(f)
        except (FileNotFoundError, json.JSONDecodeError):
            continue
        changed = 0
        for match in rows:
            sport_key = str(match.get("sport", ""))
            base = sport_key.split("-")[0]
            espn_sport, active_slug = sport_paths.get(base, ("", ""))
            if not espn_sport:
                continue
            slug = _slug_from_season(match.get("league_id")) or active_slug
            meta = catalogs.get(espn_sport, {}).get(slug, {})
            competition = meta.get("name") or match.get("competition") or match.get("league", "")
            country = meta.get("country") or match.get("country", "")
            match["league_id"] = slug
            match["competition"] = competition
            match["country"] = country
            match["competition_type"] = meta.get("competition_type") or (
                _competition_type(competition, slug) if espn_sport == "soccer" else
                "Tour" if espn_sport == "tennis" else "League / Competition")
            match["gender"] = meta.get("gender") or match.get("gender") or "Open / Unspecified"
            changed += 1
        with open(path, "w", encoding="utf-8") as f:
            json.dump(rows, f, ensure_ascii=False, indent=1)
        print(path, "ESPN rows enriched", changed)

if __name__ == "__main__":
    main()
