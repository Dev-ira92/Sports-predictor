"""Free pre-match odds from football-data.co.uk/fixtures.csv (no key)."""
import csv, io, urllib.request
from datetime import datetime

URL = "https://football-data.co.uk/fixtures.csv"


def parse(text):
    """Rows as events in the same shape odds.py reads."""
    events = []
    for row in csv.DictReader(io.StringIO(text.lstrip("\ufeff"))):
        try:
            when = datetime.strptime(f"{row['Date']} {row.get('Time') or '12:00'}", "%d/%m/%Y %H:%M")
            home, away = row["HomeTeam"], row["AwayTeam"]
            prices = [(home, float(row["AvgH"])), ("Draw", float(row["AvgD"])), (away, float(row["AvgA"]))]
        except (KeyError, TypeError, ValueError):
            continue
        events.append({"home_team": home, "away_team": away, "commence_time": when.isoformat() + "+00:00",
                       "bookmakers": [{"markets": [{"key": "h2h", "outcomes": [
                           {"name": n, "price": p} for n, p in prices]}]}]})
    return events


def fetch():
    try:
        request = urllib.request.Request(URL, headers={"User-Agent": "Mozilla/5.0"})
        with urllib.request.urlopen(request, timeout=30) as response:
            events = parse(response.read().decode("utf-8-sig", errors="replace"))
    except Exception as e:
        print("football-data skipped:", type(e).__name__, getattr(e, "code", ""))
        return []
    print(f"football-data: {len(events)} matches with odds")
    return events
