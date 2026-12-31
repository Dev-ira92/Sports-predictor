"""Adds country and competition to soccer matches. To add a league, add one line to SOCCER."""
import json, datetime as dt, urllib.request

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
    today = dt.date.today()
    span = f"{today - dt.timedelta(14):%Y%m%d}-{today + dt.timedelta(14):%Y%m%d}"
    found = {}
    for slug, label in SOCCER.items():
        for ev in fetch(slug, span):
            teams = {c.get("homeAway"): c.get("team", {}).get("displayName", "")
                     for c in ev.get("competitions", [{}])[0].get("competitors", [])}
            found[key(ev.get("date", ""), teams.get("home", ""), teams.get("away", ""))] = label
    for path in ("docs/data.json", "docs/history.json"):
        with open(path, encoding="utf-8") as f:
            rows = json.load(f)
        hits = 0
        for m in rows:
            label = found.get(key(m["date"], m["home"], m["away"])) if m["sport"] == "soccer" else None
            if label:
                m["country"], m["competition"] = label
                hits += 1
        with open(path, "w", encoding="utf-8") as f:
            json.dump(rows, f, ensure_ascii=False)
        print(path, "labelled", hits)


if __name__ == "__main__":
    main()
