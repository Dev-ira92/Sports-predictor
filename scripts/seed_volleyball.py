"""python scripts/seed_volleyball.py path/to/matches.csv"""
import csv, json, sys
from common import key, prob, update

rows = sorted(csv.DictReader(open(sys.argv[1], encoding="utf-8")), key=lambda r: r["date"])
tables, hit, total = {}, 0, 0
for r in rows:
    if not r["sets_a"] or not r["sets_b"] or float(r["sets_a"]) == float(r["sets_b"]):
        continue
    g = "women" if r["gender"].lower().startswith(("w", "f")) else "men"
    t = tables.setdefault("volleyball-" + g, {})
    a, b = key(r["team_a"]), key(r["team_b"])
    won = int(float(r["sets_a"]) > float(r["sets_b"]))
    if r["date"] >= "2024" and a in t and b in t:
        total += 1
        hit += (prob(t[a][0], t[b][0]) >= .5) == won
    update(t, a, b, won, 24)
json.dump({"ratings": tables, "done": []}, open("data/state.json", "w"), ensure_ascii=False)
print("accuracy since 2024:", round(hit / total, 3), "n =", total)
