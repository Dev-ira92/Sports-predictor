"""One-off check of what the API-Sports free plan returns. Never prints the key."""
import json, os, sys, time, urllib.request
from datetime import date, timedelta

KEY = os.environ.get("APISPORTS_KEY", "").strip()
SPORTS = {"football": "v3.football", "basketball": "v1.basketball", "volleyball": "v1.volleyball",
          "handball": "v1.handball", "hockey": "v1.hockey", "baseball": "v1.baseball"}


def call(name, host, path):
    url = f"https://{host}.api-sports.io/{path}"
    try:
        req = urllib.request.Request(url, headers={"x-apisports-key": KEY})
        with urllib.request.urlopen(req, timeout=30) as response:
            data = json.load(response)
        print(f"{name:11} {path:30} results={data.get('results')} errors={data.get('errors') or '-'}")
    except Exception as e:
        print(f"{name:11} {path:30} failed: {type(e).__name__} {getattr(e, 'code', '')}")
    time.sleep(7)  # free plan has a per-minute limit


if not KEY:
    sys.exit("APISPORTS_KEY is missing. Add it under Settings > Secrets and variables > Actions.")
for name, host in SPORTS.items():
    games = "fixtures" if name == "football" else "games"
    for offset in (-1, 0, 1, 5):
        call(name, host, f"{games}?date={date.today() + timedelta(days=offset)}")
call("football", "v3.football", f"odds?date={date.today() + timedelta(days=1)}")
