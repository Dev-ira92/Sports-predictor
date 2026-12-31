import unittest
from backtest import evaluate


class BacktestResultLabelTests(unittest.TestCase):
    def test_result_label_without_numeric_score_is_accepted(self):
        events = []
        for index in range(8):
            events.append({"id": str(index), "date": f"2026-01-{index + 1:02d}",
                           "sport": "nba", "home": "Team A", "away": f"Team {index + 1}",
                           "result": "home" if index % 2 == 0 else "away"})
        report = evaluate(events, min_team_games=0)
        self.assertEqual(report["matches_in_input"], 8)
        self.assertEqual(report["evaluated_matches"], 8)

    def test_soccer_draw_label_is_scored(self):
        events = [{"date": f"2026-01-{i:02d}", "sport": "soccer", "home": "A",
                   "away": f"B{i}", "result": "draw"} for i in range(1, 7)]
        report = evaluate(events, min_team_games=0)
        self.assertEqual(report["evaluated_matches"], 6)

    def test_binary_sport_draw_is_excluded(self):
        report = evaluate([{"date": "2026-01-01", "sport": "nba", "home": "A",
                            "away": "B", "result": "draw"}], min_team_games=0)
        self.assertEqual(report["matches_in_input"], 0)


if __name__ == "__main__":
    unittest.main()
