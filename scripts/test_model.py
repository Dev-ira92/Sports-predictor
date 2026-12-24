import math
import unittest
from model import soccer_probabilities, update_soccer, score_probabilities


class ModelTests(unittest.TestCase):
    def test_soccer_probabilities_sum_to_one(self):
        for home, away in [(1500, 1500), (1800, 1400), (1200, 1700)]:
            probs = soccer_probabilities(home, away)
            self.assertAlmostEqual(sum(probs), 1.0, places=12)
            self.assertTrue(all(0 < p < 1 for p in probs))

    def test_home_advantage_changes_probabilities(self):
        neutral = soccer_probabilities(1500, 1500, 0)
        home = soccer_probabilities(1500, 1500, 65)
        self.assertGreater(home[0], neutral[0])
        self.assertLess(home[2], neutral[2])

    def test_equal_teams_have_symmetric_win_probabilities(self):
        h, d, a = soccer_probabilities(1500, 1500, 0)
        self.assertAlmostEqual(h, a)
        self.assertGreater(d, 0)

    def test_soccer_update_is_zero_sum(self):
        table = {"home": [1500, 10], "away": [1500, 10]}
        before = table["home"][0] + table["away"][0]
        update_soccer(table, "home", "away", 1)
        after = table["home"][0] + table["away"][0]
        self.assertAlmostEqual(before, after, places=1)
        self.assertGreater(table["home"][0], 1500)

    def test_brier_and_log_loss(self):
        brier, loss = score_probabilities([0.7, 0.2, 0.1], 0)
        self.assertAlmostEqual(brier, 0.14)
        self.assertAlmostEqual(loss, -math.log(0.7))


if __name__ == "__main__":
    unittest.main()

class RecentFormTests(unittest.TestCase):
    def test_recent_form_is_deduplicated_and_capped(self):
        from model import record_form, form_summary
        form = {}
        for i in range(12):
            record_form(form, "nba", "home", "away", 1, f"g{i}", f"2026-01-{i+1:02d}")
        record_form(form, "nba", "home", "away", 0, "g12", "2026-01-13")
        record_form(form, "nba", "home", "away", 1, "g12", "2026-01-13")
        rate, count = form_summary(form, "nba", "home")
        self.assertEqual(count, 10)
        self.assertLess(rate, 1.0)
        self.assertEqual(len(form["nba"]["home"]), 10)

    def test_recent_form_adjustment_is_shrunk_for_small_samples(self):
        from model import record_form, form_adjustment
        form = {}
        record_form(form, "soccer", "home", "away", 1, "1", "2026-01-01")
        record_form(form, "soccer", "home", "away", 1, "2", "2026-01-02")
        self.assertEqual(form_adjustment(form, "soccer", "home"), 0.0)
        record_form(form, "soccer", "home", "away", 1, "3", "2026-01-03")
        self.assertGreater(form_adjustment(form, "soccer", "home"), 0.0)
        self.assertLessEqual(form_adjustment(form, "soccer", "home"), 50.0)

    def test_form_is_sport_specific(self):
        from model import record_form, form_adjustment
        form = {}
        for i in range(5):
            record_form(form, "nba", "same", "opponent", 1, str(i), f"2026-01-{i+1:02d}")
        self.assertGreater(form_adjustment(form, "nba", "same"), 0)
        self.assertEqual(form_adjustment(form, "wnba", "same"), 0.0)

    def test_score_form_tracks_for_and_against(self):
        from model import record_form, score_form_summary
        form = {}
        record_form(form, "soccer", "home", "away", 1, "m1", "2026-01-01", 3, 1)
        record_form(form, "soccer", "home", "away", 0.5, "m2", "2026-01-02", 2, 2)
        self.assertEqual(score_form_summary(form, "soccer", "home"), (2.5, 1.5, 2))
        self.assertEqual(score_form_summary(form, "soccer", "away"), (1.5, 2.5, 2))

    def test_existing_form_entry_can_be_enriched_with_score(self):
        from model import record_form, score_form_summary
        form = {}
        record_form(form, "soccer", "home", "away", 1, "m1", "2026-01-01")
        record_form(form, "soccer", "home", "away", 1, "m1", "2026-01-01", 2, 0)
        self.assertEqual(score_form_summary(form, "soccer", "home"), (2.0, 0.0, 1))
        self.assertEqual(len(form["soccer"]["home"]), 1)

class SoccerGoalModelTests(unittest.TestCase):
    def test_dixon_coles_probabilities_are_normalized(self):
        from model import dixon_coles_probabilities
        probs = dixon_coles_probabilities(1.6, 0.9)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertTrue(all(0 < p < 1 for p in probs))

    def test_goal_rates_use_recent_score_history_and_shrink_small_samples(self):
        from model import record_form, soccer_goal_rates
        form = {}
        lh0, la0, n0 = soccer_goal_rates(form, "h", "a")
        self.assertEqual(n0, 0)
        for i in range(6):
            record_form(form, "soccer", "h", "a", 1, f"g{i}", f"2026-01-{i+1:02d}", 3, 0)
        lh, la, n = soccer_goal_rates(form, "h", "a")
        self.assertEqual(n, 6)
        self.assertGreater(lh, lh0)
        self.assertLess(la, la0)

    def test_blended_soccer_model_falls_back_to_elo_without_score_sample(self):
        from model import blended_soccer_probabilities, soccer_probabilities
        elo = soccer_probabilities(1550, 1500)
        probs, meta = blended_soccer_probabilities({}, "h", "a", 1550, 1500)
        for actual, expected in zip(probs, elo):
            self.assertAlmostEqual(actual, expected)
        self.assertEqual(meta["score_weight"], 0.0)

    def test_blended_soccer_model_moves_when_score_history_is_available(self):
        from model import record_form, blended_soccer_probabilities
        form = {}
        for i in range(6):
            record_form(form, "soccer", "h", "a", 1, f"g{i}", f"2026-01-{i+1:02d}", 3, 0)
        probs, meta = blended_soccer_probabilities(form, "h", "a", 1500, 1500)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertGreater(meta["score_weight"], 0)
        self.assertGreater(probs[0], probs[2])


class BasketballModelTests(unittest.TestCase):
    def test_basketball_probabilities_are_normalized_and_fallback_to_elo(self):
        from model import blended_basketball_probabilities
        from common import prob
        expected = prob(1550, 1500, 100)
        probs, meta = blended_basketball_probabilities({}, "nba", "home", "away", 1550, 1500, 100)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertAlmostEqual(probs[0], expected)
        self.assertEqual(meta["score_weight"], 0.0)

    def test_basketball_model_uses_points_for_and_against(self):
        from model import record_form, blended_basketball_probabilities
        form = {}
        for i in range(8):
            record_form(form, "nba", "home", "away", 1, f"g{i}",
                        f"2026-01-{i+1:02d}", 125, 95)
        probs, meta = blended_basketball_probabilities(
            form, "nba", "home", "away", 1500, 1500, 0)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertEqual(meta["score_weight"], 0.65)
        self.assertGreater(meta["expected_margin"], 0)
        self.assertGreater(probs[0], 0.5)

    def test_basketball_priors_are_sport_specific(self):
        from model import basketball_score_rates
        nba = basketball_score_rates({}, "nba", "h", "a")
        ncaa = basketball_score_rates({}, "ncaa", "h", "a")
        self.assertGreater(nba[0], ncaa[0])


class TennisModelTests(unittest.TestCase):
    def test_tennis_model_falls_back_to_tour_elo_without_form(self):
        from model import blended_tennis_probabilities
        probs, meta = blended_tennis_probabilities({}, "atp", "p1", "p2", 1600, 1500)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertGreater(probs[0], 0.5)
        self.assertEqual(meta["form_weight"], 0.0)

    def test_tennis_form_changes_probability_only_with_sample(self):
        from model import record_form, blended_tennis_probabilities
        form = {}
        for i in range(8):
            record_form(form, "wta", "player_a", "player_b", 1, f"m{i}", f"2026-02-{i+1:02d}")
        probs, meta = blended_tennis_probabilities(form, "wta", "player_a", "player_b", 1500, 1500)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertEqual(meta["form_weight"], 0.2)
        self.assertGreater(probs[0], 0.5)
        self.assertFalse(meta["surface_adjustment"])

    def test_atp_and_wta_form_are_separate(self):
        from model import record_form, blended_tennis_probabilities
        form = {}
        for i in range(8):
            record_form(form, "atp", "player_a", "player_b", 1, f"a{i}", f"2026-02-{i+1:02d}")
        _, atp_meta = blended_tennis_probabilities(form, "atp", "player_a", "player_b", 1500, 1500)
        _, wta_meta = blended_tennis_probabilities(form, "wta", "player_a", "player_b", 1500, 1500)
        self.assertEqual(atp_meta["form_weight"], 0.2)
        self.assertEqual(wta_meta["form_weight"], 0.0)


class VolleyballModelTests(unittest.TestCase):
    def test_volleyball_model_falls_back_to_elo_without_score_history(self):
        from model import blended_volleyball_probabilities
        elo = 1.0 / (1.0 + 10.0 ** ((1500 - 1550 - 24) / 400.0))
        probs, meta = blended_volleyball_probabilities(
            {}, "volleyball-men", "home", "away", 1550, 1500, 24)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertAlmostEqual(probs[0], elo)
        self.assertEqual(meta["score_weight"], 0.0)
        self.assertFalse(meta["set_sequence_available"])

    def test_volleyball_score_history_adjusts_probability(self):
        from model import record_form, blended_volleyball_probabilities
        form = {}
        for i in range(8):
            record_form(form, "volleyball-men", "home", "away", 1,
                        f"v{i}", f"2026-03-{i+1:02d}", 3, 0)
        probs, meta = blended_volleyball_probabilities(
            form, "volleyball-men", "home", "away", 1500, 1500, 0)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertEqual(meta["score_weight"], 0.35)
        self.assertGreater(meta["expected_match_score_margin"], 0)
        self.assertGreater(probs[0], 0.5)

    def test_volleyball_men_and_women_have_separate_form(self):
        from model import record_form, blended_volleyball_probabilities
        form = {}
        for i in range(8):
            record_form(form, "volleyball-men", "home", "away", 1,
                        f"m{i}", f"2026-03-{i+1:02d}", 3, 0)
        _, men = blended_volleyball_probabilities(
            form, "volleyball-men", "home", "away", 1500, 1500, 0)
        _, women = blended_volleyball_probabilities(
            form, "volleyball-women", "home", "away", 1500, 1500, 0)
        self.assertGreater(men["score_weight"], 0)
        self.assertEqual(women["score_weight"], 0)


class NHLModelTests(unittest.TestCase):
    def test_nhl_final_probabilities_are_normalized_and_symmetric(self):
        from model import nhl_goal_probabilities
        probs = nhl_goal_probabilities(3.0, 3.0)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertAlmostEqual(probs[0], 0.5, places=8)
        self.assertAlmostEqual(probs[1], 0.5, places=8)

    def test_nhl_goal_rates_fall_back_to_conservative_prior(self):
        from model import nhl_goal_rates
        home, away, sample = nhl_goal_rates({}, "h", "a")
        self.assertEqual((home, away, sample), (3.0, 3.0, 0))

    def test_nhl_recent_scoring_and_defense_change_expected_goals(self):
        from model import record_form, nhl_goal_rates
        form = {}
        for i in range(10):
            record_form(form, "nhl", "h", "a", 1, f"g{i}",
                        f"2026-04-{i+1:02d}", 5, 1)
        home, away, sample = nhl_goal_rates(form, "h", "a")
        self.assertEqual(sample, 10)
        self.assertGreater(home, 3.0)
        self.assertLess(away, 3.0)

    def test_nhl_blend_falls_back_to_elo_without_score_history(self):
        from model import blended_nhl_probabilities
        elo = 1.0 / (1.0 + 10.0 ** ((1500 - 1550 - 35) / 400.0))
        probs, meta = blended_nhl_probabilities({}, "h", "a", 1550, 1500)
        self.assertAlmostEqual(probs[0], elo)
        self.assertEqual(meta["score_weight"], 0.0)
        self.assertFalse(meta["regulation_probabilities_available"])
        self.assertFalse(meta["goalie_adjustment_available"])

    def test_nhl_model_moves_with_recent_final_score_history(self):
        from model import record_form, blended_nhl_probabilities
        form = {}
        for i in range(8):
            record_form(form, "nhl", "h", "a", 1, f"g{i}",
                        f"2026-05-{i+1:02d}", 5, 1)
        probs, meta = blended_nhl_probabilities(form, "h", "a", 1500, 1500, 0)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertGreater(meta["score_weight"], 0)
        self.assertGreater(probs[0], 0.5)
        self.assertEqual(meta["probability_type"], "final_including_overtime_approximation")


class MLBModelTests(unittest.TestCase):
    def test_mlb_final_run_probabilities_are_normalized_and_symmetric(self):
        from model import mlb_run_probabilities
        probs = mlb_run_probabilities(4.5, 4.5)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertAlmostEqual(probs[0], 0.5, places=8)
        self.assertAlmostEqual(probs[1], 0.5, places=8)

    def test_mlb_run_rates_use_prior_without_history(self):
        from model import mlb_run_rates
        self.assertEqual(mlb_run_rates({}, "home", "away"), (4.5, 4.5, 0))

    def test_mlb_recent_offense_and_defense_change_expected_runs(self):
        from model import record_form, mlb_run_rates
        form = {}
        for i in range(10):
            record_form(form, "mlb", "home", "away", 1, f"mlb-{i}",
                        f"2026-05-{i+1:02d}", 8, 2)
        home_runs, away_runs, sample = mlb_run_rates(form, "home", "away")
        self.assertEqual(sample, 10)
        self.assertGreater(home_runs, 4.5)
        self.assertLess(away_runs, 4.5)

    def test_mlb_blend_falls_back_to_elo_without_score_history(self):
        from model import blended_mlb_probabilities
        elo = 1.0 / (1.0 + 10.0 ** ((1500 - 1550 - 25) / 400.0))
        probs, meta = blended_mlb_probabilities({}, "home", "away", 1550, 1500)
        self.assertAlmostEqual(probs[0], elo)
        self.assertEqual(meta["score_weight"], 0.0)
        self.assertFalse(meta["regulation_probabilities_available"])
        self.assertFalse(meta["pitcher_adjustment_available"])

    def test_mlb_recent_form_moves_probability_and_keeps_sum(self):
        from model import record_form, blended_mlb_probabilities
        form = {}
        for i in range(10):
            record_form(form, "mlb", "home", "away", 1, f"mlb-{i}",
                        f"2026-06-{i+1:02d}", 8, 2)
        probs, meta = blended_mlb_probabilities(form, "home", "away", 1500, 1500, 0)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertGreater(meta["score_weight"], 0)
        self.assertGreater(probs[0], 0.5)
        self.assertEqual(meta["probability_type"], "final_including_extra_innings_approximation")


class NFLModelTests(unittest.TestCase):
    def test_nfl_point_rates_fall_back_to_prior(self):
        from model import nfl_point_rates
        self.assertEqual(nfl_point_rates({}, "home", "away"), (22.5, 22.5, 0))

    def test_nfl_recent_offense_and_defense_change_expected_points(self):
        from model import record_form, nfl_point_rates
        form = {}
        for i in range(10):
            record_form(form, "nfl", "home", "away", 1, f"nfl-{i}",
                        f"2026-10-{i+1:02d}", 35, 10)
        home_points, away_points, sample = nfl_point_rates(form, "home", "away")
        self.assertEqual(sample, 10)
        self.assertGreater(home_points, 22.5)
        self.assertLess(away_points, 22.5)

    def test_nfl_blend_falls_back_to_elo_without_scores(self):
        from model import blended_nfl_probabilities
        elo = 1.0 / (1.0 + 10.0 ** ((1500 - 1550 - 55) / 400.0))
        probs, meta = blended_nfl_probabilities({}, "home", "away", 1550, 1500)
        self.assertAlmostEqual(probs[0], elo)
        self.assertEqual(meta["score_weight"], 0.0)
        self.assertFalse(meta["regulation_probabilities_available"])

    def test_nfl_recent_form_changes_probability_and_sums_to_one(self):
        from model import record_form, blended_nfl_probabilities
        form = {}
        for i in range(10):
            record_form(form, "nfl", "home", "away", 1, f"nfl-{i}",
                        f"2026-11-{i+1:02d}", 35, 10)
        probs, meta = blended_nfl_probabilities(form, "home", "away", 1500, 1500, 0)
        self.assertAlmostEqual(sum(probs), 1.0, places=12)
        self.assertGreater(meta["score_weight"], 0)
        self.assertGreater(probs[0], 0.5)
        self.assertEqual(meta["probability_type"], "final_including_overtime_feed_score")

class WalkForwardBacktestTests(unittest.TestCase):
    def test_backtest_is_chronological_and_reports_both_models(self):
        from backtest import evaluate
        events = []
        # Twelve prior fixtures per side create a warm-up history; later matches
        # are scored only after their pre-match forecast is produced.
        for i in range(12):
            events.append({"id": f"a{i}", "date": f"2026-01-{i+1:02d}",
                           "sport": "nba", "home": "A", "away": "B",
                           "home_score": 110, "away_score": 95})
        events.extend([
            {"id": "b1", "date": "2026-01-13", "sport": "nba", "home": "A", "away": "B", "home_score": 108, "away_score": 99},
            {"id": "b2", "date": "2026-01-14", "sport": "nba", "home": "B", "away": "A", "home_score": 90, "away_score": 105},
        ])
        report = evaluate(events, min_team_games=5)
        self.assertEqual(report["method"], "chronological_walk_forward")
        self.assertEqual(report["evaluated_matches"], 9)
        self.assertEqual(report["overall"]["model"]["matches"], 9)
        self.assertEqual(report["overall"]["elo_baseline"]["matches"], 9)
        self.assertIsNotNone(report["overall"]["model"]["brier"])

    def test_backtest_handles_soccer_draws_as_three_way(self):
        from backtest import evaluate
        events = []
        for i in range(6):
            events.append({"date": f"2026-02-{i+1:02d}", "sport": "soccer",
                           "home": "A", "away": "B", "home_score": 1, "away_score": 0})
        events.append({"date": "2026-02-07", "sport": "soccer", "home": "A", "away": "B",
                      "home_score": 1, "away_score": 1})
        report = evaluate(events)
        self.assertEqual(report["evaluated_matches"], 2)
        self.assertEqual(report["by_sport"]["soccer"]["model"]["matches"], 2)
        self.assertGreater(report["by_sport"]["soccer"]["model"]["brier"], 0)

    def test_invalid_rows_are_ignored_and_empty_metrics_are_safe(self):
        from backtest import evaluate
        report = evaluate([{"sport": "nba"}, {"date": "2026-01-01", "sport": "nba",
                                                "home": "A", "away": "B",
                                                "home_score": "bad", "away_score": 2}])
        self.assertEqual(report["matches_in_input"], 0)
        self.assertIsNone(report["overall"]["model"]["accuracy"])

class OnlineCalibrationTests(unittest.TestCase):
    def test_calibration_is_identity_until_minimum_history(self):
        from calibration import calibrate_probabilities
        raw = [0.8, 0.2]
        calibrated, meta = calibrate_probabilities(raw, [{"probs": raw, "actual": 0}] * 20)
        self.assertEqual(calibrated, raw)
        self.assertFalse(meta["applied"])
        self.assertEqual(meta["temperature"], 1.0)

    def test_calibration_output_is_normalized_and_bounded(self):
        from calibration import calibrate_probabilities
        history = []
        for i in range(120):
            # Deliberately overconfident forecasts: 0.95 confidence but only
            # 70% of outcomes favor the selected side in both train and holdout.
            history.append({"probs": [0.95, 0.05], "actual": 0 if i % 10 < 7 else 1})
        calibrated, meta = calibrate_probabilities([0.95, 0.05], history)
        self.assertAlmostEqual(sum(calibrated), 1.0, places=12)
        self.assertTrue(all(0 < p < 1 for p in calibrated))
        self.assertTrue(meta["applied"])
        self.assertLess(calibrated[0], 0.95)
        self.assertLess(meta["validation_log_loss_after"], meta["validation_log_loss_before"])

    def test_calibration_history_is_bounded_and_validated(self):
        from calibration import add_calibration_result
        rows = [{"probs": [0.5, 0.5], "actual": 0}] * 5
        result = add_calibration_result(rows, [0.6, 0.4], 1, limit=4)
        self.assertEqual(len(result), 4)
        self.assertEqual(result[-1]["actual"], 1)
        self.assertEqual(add_calibration_result(result, [0.6, 0.4], 3), result)

    def test_sports_calibrate_independently_in_walk_forward_backtest(self):
        from backtest import evaluate
        events = []
        for sport in ("nba", "nhl"):
            for i in range(12):
                events.append({"id": f"{sport}-{i}", "date": f"2026-01-{i+1:02d}",
                               "sport": sport, "home": "A", "away": "B",
                               "home_score": 110 if sport == "nba" else 4,
                               "away_score": 95 if sport == "nba" else 2})
            events.append({"id": f"{sport}-final", "date": "2026-01-20", "sport": sport,
                           "home": "A", "away": "B", "home_score": 108 if sport == "nba" else 3,
                           "away_score": 99 if sport == "nba" else 2})
        report = evaluate(events, min_team_games=5)
        for sport in ("nba", "nhl"):
            self.assertIn("raw_model", report["by_sport"][sport])
            self.assertIn("calibrated_model", report["by_sport"][sport])
            self.assertIn("elo_baseline", report["by_sport"][sport])
