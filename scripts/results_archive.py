"""Append-only, deduplicated archive of completed match results."""
import json
import hashlib
from pathlib import Path


def outcome_label(value):
    if value == 1 or value == 1.0:
        return "home"
    if value == 0 or value == 0.0:
        return "away"
    if value == 0.5:
        return "draw"
    return None


def normalize_match(match):
    """Convert a completed feed match into a stable, backtest-ready record."""
    if not match.get("finished") or match.get("won") not in (0, 0.0, 0.5, 1, 1.0):
        return None
    match_id = str(match.get("id") or "").strip()
    sport = str(match.get("sport") or "").strip().lower()
    home = str(match.get("home") or "").strip()
    away = str(match.get("away") or "").strip()
    date = str(match.get("date") or "").strip()
    result = outcome_label(match.get("won"))
    if not all((match_id, sport, home, away, date, result)) or home.casefold() == away.casefold():
        return None
    row = {
        "id": match_id, "sport": sport, "league": match.get("league", ""),
        "league_id": match.get("league_id", ""), "country": match.get("country", ""),
        "competition": match.get("competition", ""),
        "competition_type": match.get("competition_type", ""),
        "gender": match.get("gender", ""), "date": date,
        "home": home, "away": away, "result": result,
        "source": match.get("source", "ESPN"),
    }
    for key in ("home_score", "away_score"):
        value = match.get(key)
        if isinstance(value, (int, float)) and value >= 0:
            row[key] = value
    return row


def _identity(row):
    """Cross-source identity when the provider event IDs differ."""
    return "|".join((
        str(row.get("sport", "")).casefold(),
        str(row.get("date", ""))[:16],
        str(row.get("home", "")).casefold().strip(),
        str(row.get("away", "")).casefold().strip(),
    ))


def merge_results(existing, matches, limit=20000):
    """Merge by provider event ID and a cross-source match identity."""
    merged = {}
    identities = {}
    for row in existing if isinstance(existing, list) else []:
        if isinstance(row, dict) and row.get("id"):
            event_id = str(row["id"])
            merged[event_id] = row
            identities[_identity(row)] = event_id
    added = 0
    for match in matches:
        row = normalize_match(match)
        if row is None:
            continue
        event_id = row["id"]
        identity = _identity(row)
        key = event_id if event_id in merged else identities.get(identity, event_id)
        if key not in merged:
            merged[key] = row
            added += 1
        else:
            old = merged[key]
            # Replace a synthetic history ID with the real provider event ID.
            if str(old.get("id", "")).startswith("history-") and not event_id.startswith("history-"):
                old["id"] = event_id
                merged.pop(key, None)
                merged[event_id] = old
                key = event_id
            for field, value in row.items():
                if value not in (None, ""):
                    if field == "source" and old.get(field) and value == "prediction-history":
                        continue
                    old[field] = value
        identities[identity] = key
    rows = sorted(merged.values(), key=lambda x: (x.get("date", ""), x.get("id", "")))
    return rows[-limit:], added


def update_file(path, matches):
    path = Path(path)
    try:
        existing = json.loads(path.read_text(encoding="utf-8"))
    except (FileNotFoundError, json.JSONDecodeError):
        existing = []
    rows, added = merge_results(existing, matches)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(rows, ensure_ascii=False, indent=1), encoding="utf-8")
    return len(rows), added


def history_matches(history):
    """Adapt already-graded predictions to the archive without inventing scores."""
    labels = {"home": 1.0, "away": 0.0, "draw": 0.5}
    matches = []
    for item in history if isinstance(history, list) else []:
        if not isinstance(item, dict) or item.get("result") not in labels:
            continue
        identity = "|".join(str(item.get(k, "")) for k in ("sport", "date", "home", "away"))
        event_id = str(item.get("id") or "history-" + hashlib.sha256(identity.encode("utf-8")).hexdigest()[:20])
        matches.append({
            "id": event_id, "sport": item.get("sport"), "league": item.get("league", ""),
            "league_id": item.get("league_id", ""), "country": item.get("country", ""),
            "competition": item.get("competition", ""),
            "competition_type": item.get("competition_type", ""),
            "gender": item.get("gender", ""), "date": item.get("date"),
            "home": item.get("home"), "away": item.get("away"),
            "finished": True, "won": labels[item["result"]], "source": "prediction-history",
        })
    return matches
