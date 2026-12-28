import unittest
from unittest import mock
import apisports
import odds

GAME = {"fixture": {"id": 1, "date": "2027-01-02T15:00:00+00:00"},
        "teams": {"home": {"name": "Arsenal"}, "away": {"name": "Chelsea"}}}
ODDS = {"fixture": {"id": 1}, "bookmakers": [{"bets": [{"name": "Match Winner", "values": [
    {"value": "Home", "odd": "2.0"}, {"value": "Draw", "odd": "3.5"}, {"value": "Away", "odd": "4.0"}]}]}]}


class ApiSportsTest(unittest.TestCase):
    def test_fetch(self):
        def get(path):
            return {"response": [GAME]} if path.startswith("fixtures") else {"paging": {"total": 1}, "response": [ODDS]}
        with mock.patch.object(apisports, "KEY", "x"):
            events = apisports.fetch(get, days=(0,))
        match = {"sport": "soccer", "home": "Arsenal", "away": "Chelsea", "date": "2027-01-02T15:00Z"}
        p = odds.market(match, events)
        self.assertTrue(p[0] > p[1] > p[2])


if __name__ == "__main__":
    unittest.main()
