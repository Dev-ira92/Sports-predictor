import unittest
from unittest.mock import patch
from datetime import date
from update import record_score, _score, _competition_result, espn, league_id

class UpdatePipelineTests(unittest.TestCase):
    def test_soccer_league_id_is_preserved_from_espn_season_slug(self):
        self.assertEqual(league_id("soccer/all", {"season": {"slug": "2026-27-eng.1"}}), "eng.1")
        self.assertEqual(league_id("basketball/nba", {"season": {"slug": "2026-nba"}}), "nba")
        self.assertEqual(league_id("hockey/nhl", {}), "nhl")

    def test_three_way_prediction_updates_metrics_and_calibration(self):
        stats = {}
        q = {"pick": "h", "top": 60, "probs": [0.6, 0.2, 0.2]}
        record_score(stats, ["all", "soccer", "league:Premier League"], q, "h", 0)
        row = stats["all"]
        self.assertEqual(row[0:2], [1, 1])
        self.assertGreater(row[2], 0)
        self.assertGreater(row[3], 0)
        # Confidence 0.6 is in the [0.6, 0.7) bucket.
        self.assertEqual(row[13], 1)
        self.assertAlmostEqual(row[14], 0.6)
        self.assertEqual(stats["league:Premier League"][0:2], [1, 1])

    def test_legacy_away_pick_probability_is_oriented_correctly(self):
        stats = {}
        q = {"pick": "a", "top": 80}
        record_score(stats, ["all"], q, "a", 1)
        self.assertAlmostEqual(stats["all"][2], 0.08, places=6)
        self.assertAlmostEqual(stats["all"][3], -__import__("math").log(0.8), places=6)

    def test_legacy_soccer_draw_is_not_given_fake_binary_score(self):
        stats = {}
        q = {"pick": "h", "top": 55}
        record_score(stats, ["all"], q, "d", 1)
        self.assertEqual(stats["all"][0:2], [0, 1])
        self.assertEqual(stats["all"][2:4], [0.0, 0.0])
        self.assertEqual(sum(stats["all"][4::3]), 0)

    def test_calibration_bins_track_confidence_and_outcome(self):
        stats = {}
        for _ in range(3):
            record_score(stats, ["all"], {"pick":"h", "top":75, "probs":[.75,.25]}, "h", 0)
        row = stats["all"]
        # [0.7, 0.8) is bucket 4, starting at index 16.
        self.assertEqual(row[16], 3)
        self.assertAlmostEqual(row[17], 2.25)
        self.assertEqual(row[18], 3)

    def test_score_parser_rejects_non_numeric_values(self):
        self.assertEqual(_score("2"), 2)
        self.assertEqual(_score("3.0"), 3)
        self.assertIsNone(_score("2-1"))
        self.assertIsNone(_score(""))

    def test_soccer_completed_without_winner_uses_real_score(self):
        competition = {"status": {"type": {"completed": True, "name": "STATUS_FINAL"}}}
        competitors = [{"score": "2", "winner": False}, {"score": "2", "winner": False}]
        self.assertEqual(_competition_result(competition, "soccer", competitors), (True, 0.5, 2, 2))

    def test_completed_event_without_result_is_not_fabricated_as_draw(self):
        competition = {"status": {"type": {"completed": True, "name": "STATUS_FINAL"}}}
        competitors = [{"winner": False}, {"winner": False}]
        self.assertEqual(_competition_result(competition, "soccer", competitors), (True, None, None, None))

    def test_cancelled_event_is_not_counted(self):
        competition = {"status": {"type": {"completed": True, "name": "STATUS_CANCELED"}}}
        competitors = [{"score": "0"}, {"score": "0"}]
        self.assertEqual(_competition_result(competition, "soccer", competitors), (True, None, None, None))

    def test_grouping_duplicate_competition_is_yielded_once(self):
        comp = {"id": "77", "date": "2026-01-01T12:00:00Z", "status": {"type": {"completed": False}},
                "competitors": [{"homeAway": "home", "team": {"id": "1", "displayName": "Home"}},
                                {"homeAway": "away", "team": {"id": "2", "displayName": "Away"}}]}
        payload = {"events": [{"id": "77", "competitions": [comp], "groupings": [{"competitions": [comp]}]}]}
        with patch("update.get", return_value=payload):
            matches = list(espn("nba", "basketball/nba", date(2026, 1, 1)))
        self.assertEqual(len(matches), 1)
        self.assertEqual(matches[0]["id"], "nba-77")

if __name__ == "__main__":
    unittest.main()
