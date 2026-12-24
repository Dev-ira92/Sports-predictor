"""Probability and scoring helpers for Sports Predictor.

Elo ratings are maintained independently per competition family. Soccer uses a
Davidson-style three-outcome model; other supported sports use binary Elo.
"""
import math


def soccer_probabilities(home_rating, away_rating, home_advantage=65, draw_strength=0.72):
    """Return coherent (home, draw, away) probabilities summing to one."""
    scale = 400 / math.log(10)
    delta = (home_rating + home_advantage - away_rating) / scale
    home_strength = math.exp(max(-30.0, min(30.0, delta)))
    away_strength = 1.0
    draw_strength_term = draw_strength * math.sqrt(home_strength * away_strength)
    total = home_strength + away_strength + draw_strength_term
    return home_strength / total, draw_strength_term / total, away_strength / total


def update_soccer(table, home, away, result, k=24, home_advantage=65):
    """Elo update using expected score from the same three-way model."""
    rh = table.get(home, [1500, 0])
    ra = table.get(away, [1500, 0])
    ph, pd, _ = soccer_probabilities(rh[0], ra[0], home_advantage)
    expected_home_score = ph + 0.5 * pd
    delta = k * (result - expected_home_score)
    table[home] = [round(rh[0] + delta, 1), rh[1] + 1]
    table[away] = [round(ra[0] - delta, 1), ra[1] + 1]


def score_probabilities(probabilities, actual_index):
    """Return multiclass Brier score and clipped log loss."""
    brier = sum((p - (1.0 if i == actual_index else 0.0)) ** 2
                for i, p in enumerate(probabilities))
    chosen = max(1e-15, min(1.0, probabilities[actual_index]))
    return brier, -math.log(chosen)


def record_form(form, sport, home, away, result, match_id, match_date,
                home_score=None, away_score=None, limit=10):
    """Store deduplicated recent results and optional scores for each team."""
    sport_form = form.setdefault(sport, {})
    records = (
        (home, float(result), home_score, away_score),
        (away, 1.0 - float(result), away_score, home_score),
    )
    for team, points, scored, conceded in records:
        games = sport_form.setdefault(team, [])
        item = next((entry for entry in games if entry.get("id") == match_id), None)
        if item is None:
            item = {"id": match_id, "date": str(match_date), "points": points}
            games.append(item)
        else:
            # Preserve the first recorded result; a later response may only enrich scores.
            item.setdefault("date", str(match_date))
        if scored is not None and conceded is not None:
            item["scored"] = int(scored)
            item["conceded"] = int(conceded)
        games.sort(key=lambda entry: (entry.get("date", ""), entry.get("id", "")))
        sport_form[team] = games[-limit:]


def score_form_summary(form, sport, team, limit=10):
    """Return recent average scored/conceded values and scored-game sample size."""
    games = form.get(sport, {}).get(team, [])[-limit:]
    scored_games = [g for g in games if "scored" in g and "conceded" in g]
    if not scored_games:
        return None, None, 0
    return (sum(g["scored"] for g in scored_games) / len(scored_games),
            sum(g["conceded"] for g in scored_games) / len(scored_games),
            len(scored_games))



def _poisson_pmf(k, rate):
    """Poisson probability mass, with defensive rate bounds."""
    rate = max(0.05, min(5.0, float(rate)))
    return math.exp(-rate) * (rate ** k) / math.factorial(k)


def soccer_goal_rates(form, home, away, home_prior=1.45, away_prior=1.15,
                      prior_games=4.0):
    """Estimate expected goals from recent scoring/conceding, shrunk to priors.

    The priors are conservative global starting points, not fitted league rates.
    Small samples therefore have limited influence until real score history builds.
    """
    hs, hc, hn = score_form_summary(form, "soccer", home)
    ass, ac, an = score_form_summary(form, "soccer", away)

    def blend(observed, prior, n):
        if observed is None or n <= 0:
            return prior
        return (observed * n + prior * prior_games) / (n + prior_games)

    # Combine a team's attack with its opponent's recent defensive allowance.
    home_scored = blend(hs, home_prior, hn)
    away_conceded = blend(ac, home_prior, an)
    away_scored = blend(ass, away_prior, an)
    home_conceded = blend(hc, away_prior, hn)
    lam_home = (home_scored + away_conceded) / 2.0
    lam_away = (away_scored + home_conceded) / 2.0
    return max(0.15, min(4.0, lam_home)), max(0.15, min(4.0, lam_away)), min(hn, an)


def dixon_coles_probabilities(home_rate, away_rate, rho=-0.08, max_goals=10):
    """Return (home, draw, away) using a low-score Dixon-Coles correction."""
    lh = max(0.05, min(5.0, float(home_rate)))
    la = max(0.05, min(5.0, float(away_rate)))
    scores = []
    for h in range(max_goals + 1):
        ph = _poisson_pmf(h, lh)
        for a in range(max_goals + 1):
            pa = _poisson_pmf(a, la)
            tau = 1.0
            if h == 0 and a == 0:
                tau = 1.0 - lh * la * rho
            elif h == 0 and a == 1:
                tau = 1.0 + lh * rho
            elif h == 1 and a == 0:
                tau = 1.0 + la * rho
            elif h == 1 and a == 1:
                tau = 1.0 - rho
            scores.append((h, a, ph * pa * max(0.01, tau)))
    total = sum(p for _, _, p in scores)
    home = sum(p for h, a, p in scores if h > a) / total
    draw = sum(p for h, a, p in scores if h == a) / total
    away = sum(p for h, a, p in scores if h < a) / total
    return home, draw, away


def blended_soccer_probabilities(form, home, away, home_rating, away_rating,
                                 home_advantage=65, score_weight=0.75):
    """Blend goal-model probabilities with Elo; reduce score-model weight on thin data."""
    elo = soccer_probabilities(home_rating, away_rating, home_advantage)
    lh, la, sample = soccer_goal_rates(form, home, away)
    weight = score_weight * min(1.0, sample / 6.0)
    if weight <= 0:
        return elo, {"home_goals": round(lh, 3), "away_goals": round(la, 3), "score_weight": 0.0}
    h, d, a = dixon_coles_probabilities(lh, la)
    tilt = 10.0 ** (home_advantage / 800.0)
    total = h * tilt + d + a / tilt
    goal_probs = (h * tilt / total, d / total, a / tilt / total)
    mixed = tuple(weight * g + (1.0 - weight) * e for g, e in zip(goal_probs, elo))
    total = sum(mixed)
    return tuple(p / total for p in mixed), {"home_goals": round(lh, 3), "away_goals": round(la, 3), "score_weight": round(weight, 3)}


def with_home_advantage(p, home_advantage):
    """Shift a neutral-venue win probability by the home edge, in Elo points."""
    odds = 10.0 ** (home_advantage / 400.0)
    return p * odds / (p * odds + 1.0 - p)


BASKETBALL_PRIORS = {
    "nba": 112.0, "wnba": 82.0, "nbl": 90.0,
    "ncaa": 72.0, "ncaaw": 68.0,
}


def basketball_score_rates(form, sport, home, away, prior_games=5.0):
    """Estimate points for each side from recent offense/defense, with shrinkage."""
    prior = BASKETBALL_PRIORS.get(sport, 80.0)
    hs, hc, hn = score_form_summary(form, sport, home)
    ass, ac, an = score_form_summary(form, sport, away)

    def shrink(value, n):
        if value is None or n <= 0:
            return prior
        return (value * n + prior * prior_games) / (n + prior_games)

    home_attack = shrink(hs, hn)
    home_allowed = shrink(hc, hn)
    away_attack = shrink(ass, an)
    away_allowed = shrink(ac, an)
    expected_home = (home_attack + away_allowed) / 2.0
    expected_away = (away_attack + home_allowed) / 2.0
    return max(35.0, min(180.0, expected_home)), max(35.0, min(180.0, expected_away)), min(hn, an)


def blended_basketball_probabilities(form, sport, home, away, home_rating,
                                     away_rating, home_advantage=100,
                                     score_weight=0.65, margin_scale=13.0):
    """Blend Elo with a recent points-for/against margin model."""
    elo_home = 1.0 / (1.0 + 10.0 ** ((away_rating - home_rating - home_advantage) / 400.0))
    home_points, away_points, sample = basketball_score_rates(form, sport, home, away)
    weight = score_weight * min(1.0, sample / 8.0)
    margin = home_points - away_points
    # Logistic conversion avoids treating a raw point margin as a probability.
    margin_home = 1.0 / (1.0 + math.exp(-max(-30.0, min(30.0, margin / margin_scale))))
    home_probability = (1.0 - weight) * elo_home + weight * with_home_advantage(margin_home, home_advantage)
    return (home_probability, 1.0 - home_probability), {
        "home_points": round(home_points, 2),
        "away_points": round(away_points, 2),
        "expected_margin": round(margin, 2),
        "score_weight": round(weight, 3),
    }


def blended_tennis_probabilities(form, tour, home, away, home_rating, away_rating,
                                 form_weight=0.20, form_scale=2.2):
    """Blend tour-specific Elo with recency-weighted player form.

    Surface is deliberately not inferred: the current ESPN feed used by this
    project does not provide a consistently parsed court-surface field.
    """
    elo_home = 1.0 / (1.0 + 10.0 ** ((away_rating - home_rating) / 400.0))
    home_rate, home_n = form_summary(form, tour, home)
    away_rate, away_n = form_summary(form, tour, away)
    sample = min(home_n, away_n)
    weight = form_weight * min(1.0, sample / 8.0)
    if home_rate is None or away_rate is None:
        weight = 0.0
        form_home = 0.5
    else:
        delta = max(-10.0, min(10.0, (home_rate - away_rate) * form_scale))
        form_home = 1.0 / (1.0 + math.exp(-delta))
    p_home = (1.0 - weight) * elo_home + weight * form_home
    return (p_home, 1.0 - p_home), {
        "home_recent_win_rate": round(home_rate, 3) if home_rate is not None else None,
        "away_recent_win_rate": round(away_rate, 3) if away_rate is not None else None,
        "form_weight": round(weight, 3),
        "surface_adjustment": False,
    }


VOLLEYBALL_PRIORS = {"volleyball-men": 2.5, "volleyball-women": 2.5}


def volleyball_score_rates(form, sport, home, away, prior_games=5.0):
    """Estimate provider aggregate match-score units from recent scored results.

    The current provider does not expose reliably parsed set-by-set sequences.
    These are aggregate event-score estimates, not set-by-set forecasts.
    """
    prior = VOLLEYBALL_PRIORS.get(sport, 2.5)
    hs, hc, hn = score_form_summary(form, sport, home)
    ass, ac, an = score_form_summary(form, sport, away)

    def shrink(value, n):
        if value is None or n <= 0:
            return prior
        return (value * n + prior * prior_games) / (n + prior_games)

    expected_home = (shrink(hs, hn) + shrink(ac, an)) / 2.0
    expected_away = (shrink(ass, an) + shrink(hc, hn)) / 2.0
    return max(0.0, min(5.0, expected_home)), max(0.0, min(5.0, expected_away)), min(hn, an)


def blended_volleyball_probabilities(form, sport, home, away, home_rating,
                                     away_rating, home_advantage=24,
                                     score_weight=0.35, margin_scale=0.75):
    """Blend Elo with recent aggregate match-score differential."""
    elo_home = 1.0 / (1.0 + 10.0 ** ((away_rating - home_rating - home_advantage) / 400.0))
    home_score, away_score, sample = volleyball_score_rates(form, sport, home, away)
    weight = score_weight * min(1.0, sample / 8.0)
    margin = home_score - away_score
    score_home = 1.0 / (1.0 + math.exp(-max(-30.0, min(30.0, margin / margin_scale))))
    p_home = (1.0 - weight) * elo_home + weight * with_home_advantage(score_home, home_advantage)
    return (p_home, 1.0 - p_home), {
        "expected_home_match_score": round(home_score, 2),
        "expected_away_match_score": round(away_score, 2),
        "expected_match_score_margin": round(margin, 2),
        "score_weight": round(weight, 3),
        "set_sequence_available": False,
    }



NHL_PRIOR_GOALS = 3.0

def _poisson_distribution(rate, max_goals=12, max_rate=7.0):
    """Return a normalized finite Poisson distribution with safe rate bounds."""
    rate = max(0.1, min(float(max_rate), float(rate)))
    values = [math.exp(-rate) * (rate ** k) / math.factorial(k)
              for k in range(max_goals + 1)]
    total = sum(values)
    return [value / total for value in values]

def nhl_goal_rates(form, home, away, prior=NHL_PRIOR_GOALS, prior_games=5.0):
    """Estimate final-score goals using recent 5/10 game scoring and allowance.

    ESPN's parsed competitor score is the final score and may include OT/SO.
    Consequently these rates are final-score rates, not regulation-only rates.
    """
    def recent(team, limit):
        scored, conceded, count = score_form_summary(form, "nhl", team, limit)
        return scored, conceded, count

    def blended(team, limit):
        scored, conceded, count = recent(team, limit)
        if not count:
            return prior, prior, 0
        shrink = (count / (count + prior_games))
        return (prior + (scored - prior) * shrink,
                prior + (conceded - prior) * shrink, count)

    h5s, h5c, h5n = blended(home, 5)
    h10s, h10c, h10n = blended(home, 10)
    a5s, a5c, a5n = blended(away, 5)
    a10s, a10c, a10n = blended(away, 10)
    # Recent five games receive extra weight while ten-game context stabilizes it.
    home_attack = 0.65 * h5s + 0.35 * h10s
    home_defense = 0.65 * h5c + 0.35 * h10c
    away_attack = 0.65 * a5s + 0.35 * a10s
    away_defense = 0.65 * a5c + 0.35 * a10c
    expected_home = (home_attack + away_defense) / 2.0
    expected_away = (away_attack + home_defense) / 2.0
    return (max(0.5, min(7.0, expected_home)),
            max(0.5, min(7.0, expected_away)), min(h10n, a10n))

def nhl_goal_probabilities(home_rate, away_rate, max_goals=12):
    """Approximate final winner probabilities; a tied score is split 50/50.

    This explicitly models an eventual winner, not a regulation 3-way market.
    The 50/50 tie-break is a neutral OT/SO approximation, not goalie data.
    """
    home_dist = _poisson_distribution(home_rate, max_goals)
    away_dist = _poisson_distribution(away_rate, max_goals)
    home_win = draw = away_win = 0.0
    for h, ph in enumerate(home_dist):
        for a, pa in enumerate(away_dist):
            mass = ph * pa
            if h > a:
                home_win += mass
            elif h < a:
                away_win += mass
            else:
                draw += mass
    total = home_win + away_win + draw
    return ((home_win + 0.5 * draw) / total,
            (away_win + 0.5 * draw) / total)

def blended_nhl_probabilities(form, home, away, home_rating, away_rating,
                              home_advantage=35, score_weight=0.55):
    """Blend NHL Elo with a shrinkage-based final-goals model."""
    elo_home = 1.0 / (1.0 + 10.0 ** ((away_rating - home_rating - home_advantage) / 400.0))
    home_goals, away_goals, sample = nhl_goal_rates(form, home, away)
    weight = score_weight * min(1.0, sample / 8.0)
    score_probs = nhl_goal_probabilities(home_goals, away_goals)
    p_home = (1.0 - weight) * elo_home + weight * with_home_advantage(score_probs[0], home_advantage)
    p_home = max(0.001, min(0.999, p_home))
    return (p_home, 1.0 - p_home), {
        "expected_home_final_goals": round(home_goals, 2),
        "expected_away_final_goals": round(away_goals, 2),
        "score_weight": round(weight, 3),
        "sample_games": sample,
        "probability_type": "final_including_overtime_approximation",
        "regulation_probabilities_available": False,
        "goalie_adjustment_available": False,
    }


MLB_PRIOR_RUNS = 4.5

def mlb_run_rates(form, home, away, prior=MLB_PRIOR_RUNS, prior_games=6.0):
    """Estimate final runs from last-five/last-ten offense and runs allowed.

    ESPN final scores may include extra innings. These are final-run rates, not
    regulation-only estimates; sparse histories shrink toward a neutral prior.
    """
    def blended(team, limit):
        scored, allowed, count = score_form_summary(form, "mlb", team, limit)
        if not count:
            return prior, prior, 0
        reliability = count / (count + prior_games)
        return (prior + (scored - prior) * reliability,
                prior + (allowed - prior) * reliability, count)

    h5s, h5a, h5n = blended(home, 5)
    h10s, h10a, h10n = blended(home, 10)
    a5s, a5a, a5n = blended(away, 5)
    a10s, a10a, a10n = blended(away, 10)
    home_attack = 0.65 * h5s + 0.35 * h10s
    home_allowed = 0.65 * h5a + 0.35 * h10a
    away_attack = 0.65 * a5s + 0.35 * a10s
    away_allowed = 0.65 * a5a + 0.35 * a10a
    expected_home = (home_attack + away_allowed) / 2.0
    expected_away = (away_attack + home_allowed) / 2.0
    return (max(0.5, min(12.0, expected_home)),
            max(0.5, min(12.0, expected_away)), min(h10n, a10n))

def mlb_run_probabilities(home_rate, away_rate, max_runs=20):
    """Approximate eventual winner from independent Poisson final-run rates.

    A tied regulation-score mass is split evenly as a neutral extra-innings
    approximation. This is not a regulation moneyline or inning-level model.
    """
    home_dist = _poisson_distribution(home_rate, max_runs, max_rate=12.0)
    away_dist = _poisson_distribution(away_rate, max_runs, max_rate=12.0)
    home_win = away_win = tied = 0.0
    for h, ph in enumerate(home_dist):
        for a, pa in enumerate(away_dist):
            mass = ph * pa
            if h > a:
                home_win += mass
            elif h < a:
                away_win += mass
            else:
                tied += mass
    total = home_win + away_win + tied
    return ((home_win + 0.5 * tied) / total,
            (away_win + 0.5 * tied) / total)

def blended_mlb_probabilities(form, home, away, home_rating, away_rating,
                              home_advantage=25, score_weight=0.55):
    """Blend MLB Elo with a shrinkage-based final-runs model."""
    elo_home = 1.0 / (1.0 + 10.0 ** ((away_rating - home_rating - home_advantage) / 400.0))
    home_runs, away_runs, sample = mlb_run_rates(form, home, away)
    weight = score_weight * min(1.0, sample / 10.0)
    run_probs = mlb_run_probabilities(home_runs, away_runs)
    p_home = (1.0 - weight) * elo_home + weight * with_home_advantage(run_probs[0], home_advantage)
    p_home = max(0.001, min(0.999, p_home))
    return (p_home, 1.0 - p_home), {
        "expected_home_final_runs": round(home_runs, 2),
        "expected_away_final_runs": round(away_runs, 2),
        "score_weight": round(weight, 3),
        "sample_games": sample,
        "probability_type": "final_including_extra_innings_approximation",
        "regulation_probabilities_available": False,
        "pitcher_adjustment_available": False,
    }


NFL_PRIOR_POINTS = 22.5

def nfl_point_rates(form, home, away, prior=NFL_PRIOR_POINTS, prior_games=5.0):
    """Estimate NFL final points from recent offense/defense with shrinkage.

    Scores are final event scores and can include overtime; no regulation-only
    estimate is made because the current feed does not preserve period splits.
    """
    def blended(team, limit):
        scored, allowed, count = score_form_summary(form, "nfl", team, limit)
        if not count:
            return prior, prior, 0
        reliability = count / (count + prior_games)
        return (prior + (scored - prior) * reliability,
                prior + (allowed - prior) * reliability, count)

    h5s, h5a, h5n = blended(home, 5)
    h10s, h10a, h10n = blended(home, 10)
    a5s, a5a, a5n = blended(away, 5)
    a10s, a10a, a10n = blended(away, 10)
    home_attack = 0.65 * h5s + 0.35 * h10s
    home_allowed = 0.65 * h5a + 0.35 * h10a
    away_attack = 0.65 * a5s + 0.35 * a10s
    away_allowed = 0.65 * a5a + 0.35 * a10a
    expected_home = (home_attack + away_allowed) / 2.0
    expected_away = (away_attack + home_allowed) / 2.0
    return (max(3.0, min(55.0, expected_home)),
            max(3.0, min(55.0, expected_away)), min(h10n, a10n))

def blended_nfl_probabilities(form, home, away, home_rating, away_rating,
                              home_advantage=55, score_weight=0.60, margin_scale=13.5):
    """Blend NFL Elo with a points-for/against expected-margin model."""
    elo_home = 1.0 / (1.0 + 10.0 ** ((away_rating - home_rating - home_advantage) / 400.0))
    home_points, away_points, sample = nfl_point_rates(form, home, away)
    weight = score_weight * min(1.0, sample / 10.0)
    margin = home_points - away_points
    score_home = 1.0 / (1.0 + math.exp(-max(-30.0, min(30.0, margin / margin_scale))))
    p_home = max(0.001, min(0.999, (1.0 - weight) * elo_home + weight * with_home_advantage(score_home, home_advantage)))
    return (p_home, 1.0 - p_home), {
        "expected_home_final_points": round(home_points, 2),
        "expected_away_final_points": round(away_points, 2),
        "expected_final_point_margin": round(margin, 2),
        "score_weight": round(weight, 3),
        "sample_games": sample,
        "probability_type": "final_including_overtime_feed_score",
        "regulation_probabilities_available": False,
        "player_injury_adjustment_available": False,
    }

def form_summary(form, sport, team, decay=0.85):
    """Return recency-weighted points rate and sample size for a team's last games."""
    games = form.get(sport, {}).get(team, [])
    if not games:
        return None, 0
    ordered = sorted(games, key=lambda item: (item.get("date", ""), item.get("id", ""))) [-10:]
    weights = [decay ** (len(ordered) - 1 - i) for i in range(len(ordered))]
    total = sum(weights)
    rate = sum(float(game.get("points", 0.5)) * weight
               for game, weight in zip(ordered, weights)) / total
    return rate, len(ordered)


def form_adjustment(form, sport, team):
    """Conservative Elo-point adjustment from recent form, shrunk for small samples."""
    rate, count = form_summary(form, sport, team)
    if rate is None or count < 3:
        return 0.0
    reliability = min(1.0, count / 5.0)
    return (rate - 0.5) * 100.0 * reliability
