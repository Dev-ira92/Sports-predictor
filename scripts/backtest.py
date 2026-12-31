"""Chronological, prequential backtest for Sports Predictor.

Input JSON is a list of completed matches with: date, sport, home, away,
home_score, away_score. Scores must use the same final-score semantics as the
feed. Predictions are made BEFORE each result updates Elo or recent form.
"""
import argparse
import csv
import json
import math
from collections import defaultdict
from pathlib import Path

from common import update, prob, key
from calibration import calibrate_probabilities, add_calibration_result
from model import (
    soccer_probabilities, update_soccer, record_form, form_adjustment,
    blended_soccer_probabilities, blended_basketball_probabilities,
    blended_tennis_probabilities, blended_volleyball_probabilities,
    blended_nhl_probabilities, blended_mlb_probabilities,
    blended_nfl_probabilities, BASKETBALL_PRIORS,
)

HOME = {"nba": 100, "wnba": 100, "nbl": 100, "ncaa": 100, "ncaaw": 100,
        "nfl": 55, "nhl": 35, "mlb": 25, "soccer": 65}
K = {"nba": 20, "wnba": 20, "nbl": 20, "ncaa": 20, "ncaaw": 20,
     "atp": 32, "wta": 32, "nhl": 8, "mlb": 4, "nfl": 20,
     "soccer": 24, "volleyball": 24}


def _safe_probabilities(values):
    values = [max(1e-9, float(v)) for v in values]
    total = sum(values)
    return [v / total for v in values]


def _predict(sport, home, away, ratings, form):
    table = ratings.setdefault(sport, {})
    hr, ar = table.get(home, [1500.0, 0]), table.get(away, [1500.0, 0])
    base = sport.split("-")[0]
    tennis = base in ("atp", "wta")
    h_rating = hr[0] if tennis else hr[0] + form_adjustment(form, sport, home)
    a_rating = ar[0] if tennis else ar[0] + form_adjustment(form, sport, away)
    home_adv = HOME.get(base, 0)
    if sport == "soccer":
        current, _ = blended_soccer_probabilities(form, home, away, h_rating, a_rating, home_adv)
        baseline = soccer_probabilities(hr[0], ar[0], home_adv)
    elif tennis:
        current, _ = blended_tennis_probabilities(form, base, home, away, h_rating, a_rating)
        p = prob(hr[0], ar[0], 0)
        baseline = (p, 1-p)
    elif base in BASKETBALL_PRIORS:
        current, _ = blended_basketball_probabilities(form, base, home, away, h_rating, a_rating, home_adv)
        p = prob(hr[0], ar[0], home_adv)
        baseline = (p, 1-p)
    elif sport.startswith("volleyball-"):
        current, _ = blended_volleyball_probabilities(form, sport, home, away, h_rating, a_rating, home_adv)
        p = prob(hr[0], ar[0], home_adv)
        baseline = (p, 1-p)
    elif sport == "nhl":
        current, _ = blended_nhl_probabilities(form, home, away, h_rating, a_rating, home_adv)
        p = prob(hr[0], ar[0], home_adv)
        baseline = (p, 1-p)
    elif sport == "mlb":
        current, _ = blended_mlb_probabilities(form, home, away, h_rating, a_rating, home_adv)
        p = prob(hr[0], ar[0], home_adv)
        baseline = (p, 1-p)
    elif sport == "nfl":
        current, _ = blended_nfl_probabilities(form, home, away, h_rating, a_rating, home_adv)
        p = prob(hr[0], ar[0], home_adv)
        baseline = (p, 1-p)
    else:
        p = prob(h_rating, a_rating, home_adv)
        current = (p, 1-p)
        p0 = prob(hr[0], ar[0], home_adv)
        baseline = (p0, 1-p0)
    return _safe_probabilities(current), _safe_probabilities(baseline)


def _metrics(rows):
    if not rows:
        return {"matches": 0, "accuracy": None, "brier": None,
                "log_loss": None, "ece": None}
    n = len(rows)
    correct = 0
    brier = loss = 0.0
    bins = [[0, 0.0, 0.0] for _ in range(10)]
    for probs, actual in rows:
        pick = max(range(len(probs)), key=lambda i: probs[i])
        correct += int(pick == actual)
        brier += sum((p - (i == actual)) ** 2 for i, p in enumerate(probs))
        loss -= math.log(max(1e-15, probs[actual]))
        confidence = max(probs)
        index = min(9, int(confidence * 10))
        bins[index][0] += 1
        bins[index][1] += confidence
        bins[index][2] += int(pick == actual)
    ece = sum((count / n) * abs(conf / count - hit / count)
              for count, conf, hit in bins if count)
    return {"matches": n, "accuracy": round(correct / n, 6),
            "brier": round(brier / n, 6), "log_loss": round(loss / n, 6),
            "ece": round(ece, 6)}


def evaluate(events, min_team_games=5):
    """Evaluate models in date order; every forecast precedes its match result."""
    cleaned = []
    for item in events:
        try:
            date = str(item["date"])
            sport = str(item["sport"]).lower()
            home, away = key(item["home"]), key(item["away"])
            hs = float(item["home_score"]) if item.get("home_score") not in (None, "") else None
            aws = float(item["away_score"]) if item.get("away_score") not in (None, "") else None
            result = str(item.get("result", "")).strip().lower()
            result_map = {"home": 1.0, "h": 1.0, "away": 0.0, "a": 0.0,
                          "draw": 0.5, "d": 0.5}
            outcome = result_map.get(result)
            if outcome is None and hs is not None and aws is not None:
                outcome = 1.0 if hs > aws else 0.5 if hs == aws else 0.0
            if (not sport or not home or not away or home == away or
                    (hs is not None and hs < 0) or (aws is not None and aws < 0) or outcome is None):
                continue
            # A non-soccer draw is not a valid binary outcome for these models.
            if sport != "soccer" and outcome == 0.5:
                continue
            cleaned.append((date, sport, home, away, hs, aws, outcome, item))
        except (KeyError, TypeError, ValueError):
            continue
    cleaned.sort(key=lambda row: (row[0], str(row[7].get("id", ""))))
    ratings, form = {}, {}
    results = defaultdict(lambda: {"model": [], "calibrated": [], "elo": []})
    calibration_history = {}
    skipped = 0
    for date, sport, home, away, hs, aws, outcome, original in cleaned:
        table = ratings.setdefault(sport, {})
        h_count = table.get(home, [1500, 0])[1]
        a_count = table.get(away, [1500, 0])[1]
        if min(h_count, a_count) >= min_team_games:
            current, baseline = _predict(sport, home, away, ratings, form)
            raw_current = list(current)
            current, calibration_meta = calibrate_probabilities(
                current, calibration_history.get(sport, []))
            if sport == "soccer":
                actual = 0 if outcome == 1.0 else (1 if outcome == 0.5 else 2)
            else:
                actual = 0 if outcome == 1.0 else 1
            results[sport]["model"].append((raw_current, actual))
            results[sport]["calibrated"].append((current, actual))
            results[sport]["elo"].append((baseline, actual))
            calibration_history[sport] = add_calibration_result(
                calibration_history.get(sport, []), raw_current, actual)
        else:
            skipped += 1
        # Crucial: update only AFTER both forecasts have been recorded.
        if sport == "soccer":
            update_soccer(table, home, away, outcome, K.get("soccer", 24), HOME["soccer"])
        else:
            update(table, home, away, outcome, K.get(sport.split("-")[0], 24), HOME.get(sport.split("-")[0], 24 if sport.startswith("volleyball-") else 0))
        record_form(form, sport, home, away, outcome, str(original.get("id", f"{date}:{home}:{away}")), date, hs, aws)
    report = {}
    all_model, all_calibrated, all_elo = [], [], []
    for sport, pair in sorted(results.items()):
        report[sport] = {"model": _metrics(pair["model"]),
                         "raw_model": _metrics(pair["model"]),
                         "calibrated_model": _metrics(pair["calibrated"]),
                         "elo_baseline": _metrics(pair["elo"])}
        all_model.extend(pair["model"])
        all_calibrated.extend(pair["calibrated"])
        all_elo.extend(pair["elo"])
    return {"method": "chronological_walk_forward", "min_team_games": min_team_games,
            "matches_in_input": len(cleaned),
            "data_coverage": {
                "matches_with_numeric_scores": sum(1 for row in cleaned if row[4] is not None and row[5] is not None),
                "result_only_matches": sum(1 for row in cleaned if row[4] is None or row[5] is None),
            },
            "evaluated_matches": len(all_model), "warmup_skipped": skipped,
            "overall": {"model": _metrics(all_model),
                        "raw_model": _metrics(all_model),
                        "calibrated_model": _metrics(all_calibrated),
                        "elo_baseline": _metrics(all_elo)},
            "by_sport": report,
            "notes": ["Predictions are generated before updating ratings or recent form.",
                      "The first min_team_games matches per team are warm-up, not scored.",
                      "Temperature calibration uses only earlier forecasts; the newest 25% of prior calibration records is a holdout.",
                      "Result-only rows update win/loss form but cannot train score-based features; numeric scores are used only when present.",
                      "Metrics are only meaningful with a sufficiently large, representative historical dataset."]}


def load_events(path):
    path = Path(path)
    if path.suffix.lower() == ".csv":
        with path.open(newline="", encoding="utf-8-sig") as handle:
            return list(csv.DictReader(handle))
    data = json.loads(path.read_text(encoding="utf-8"))
    if isinstance(data, dict):
        data = data.get("matches", data.get("events", []))
    if not isinstance(data, list):
        raise ValueError("Input JSON must be a list or an object with matches/events list")
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", help="completed matches JSON or CSV")
    parser.add_argument("--output", default="backtest-report.json")
    parser.add_argument("--min-team-games", type=int, default=5)
    args = parser.parse_args()
    report = evaluate(load_events(args.input), max(0, args.min_team_games))
    Path(args.output).write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
