import tempfile
import unittest
from pathlib import Path
from results_archive import merge_results, normalize_match, update_file, history_matches


class ResultsArchiveTests(unittest.TestCase):
    def match(self, **overrides):
        value = {"id": "nba-101", "sport": "nba", "league": "NBA",
                 "league_id": "nba", "date": "2026-12-01T20:00Z",
                 "home": "Home Team", "away": "Away Team", "finished": True,
                 "won": 1.0, "home_score": 110, "away_score": 99}
        value.update(overrides)
        return value

    def test_normalize_completed_result(self):
        row = normalize_match(self.match())
        self.assertEqual(row["result"], "home")
        self.assertEqual((row["home_score"], row["away_score"]), (110, 99))

    def test_non_finished_or_unknown_result_is_rejected(self):
        self.assertIsNone(normalize_match(self.match(finished=False)))
        self.assertIsNone(normalize_match(self.match(won=None)))

    def test_draw_is_preserved(self):
        row = normalize_match(self.match(sport="soccer", won=0.5, home_score=1, away_score=1))
        self.assertEqual(row["result"], "draw")

    def test_merge_deduplicates_by_event_id_and_enriches(self):
        first = self.match()
        rows, added = merge_results([], [first, first])
        self.assertEqual((len(rows), added), (1, 1))
        enriched = self.match(home_score=111, source="ESPN")
        rows, added = merge_results(rows, [enriched])
        self.assertEqual((len(rows), added), (1, 0))
        self.assertEqual(rows[0]["home_score"], 111)

    def test_prediction_history_import_does_not_invent_scores(self):
        rows = history_matches([{"sport": "soccer", "date": "2026-01-01T12:00Z",
                                 "home": "A", "away": "B", "result": "draw"}])
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["won"], 0.5)
        self.assertNotIn("home_score", rows[0])
        self.assertTrue(rows[0]["id"].startswith("history-"))

    def test_deduplicates_same_match_across_history_and_provider_ids(self):
        history = {"id": "history-abc", "sport": "nba", "date": "2026-12-01T20:00Z",
                   "home": "Home Team", "away": "Away Team", "finished": True, "won": 1.0}
        provider = self.match(id="nba-101", source="ESPN")
        rows, added = merge_results([], [history])
        rows, added2 = merge_results(rows, [provider])
        self.assertEqual(len(rows), 1)
        self.assertEqual(added, 1)
        self.assertEqual(added2, 0)
        self.assertEqual(rows[0]["id"], "nba-101")

    def test_file_writer(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "results.json"
            total, added = update_file(path, [self.match()])
            self.assertEqual((total, added), (1, 1))
            total, added = update_file(path, [self.match()])
            self.assertEqual((total, added), (1, 0))


if __name__ == "__main__":
    unittest.main()
