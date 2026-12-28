import unittest
import odds

EVENT = {"home_team": "Arsenal", "away_team": "Chelsea", "commence_time": "2027-01-02T15:00:00Z",
         "bookmakers": [{"markets": [{"key": "h2h", "outcomes": [
             {"name": "Chelsea", "price": 4.0}, {"name": "Arsenal", "price": 2.0}, {"name": "Draw", "price": 3.5}]}]}]}
MATCH = {"sport": "soccer", "home": "Arsenal FC", "away": "Chelsea", "date": "2027-01-02T15:00Z"}


class OddsTest(unittest.TestCase):
    def test_market(self):
        p = odds.market(MATCH, [EVENT])
        self.assertAlmostEqual(sum(p), 1)
        self.assertTrue(p[0] > p[1] > p[2])

    def test_unmatched_and_blend(self):
        self.assertIsNone(odds.market(dict(MATCH, away="Leeds"), [EVENT]))
        self.assertEqual(odds.blend([0.5, 0.5], None), [0.5, 0.5])
        self.assertAlmostEqual(sum(odds.blend([0.5, 0.5], [0.8, 0.2])), 1)


if __name__ == "__main__":
    unittest.main()
