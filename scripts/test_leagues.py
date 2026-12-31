import unittest
from unittest.mock import patch
import io, json
from leagues import infer_country, fetch_catalog, _slug_from_season, _competition_type, COUNTRY_BY_PREFIX


class LeagueMetadataTests(unittest.TestCase):
    def test_country_inference_for_unlisted_competitions(self):
        self.assertEqual(infer_country("English League One"), "England")
        self.assertEqual(infer_country("German 2. Bundesliga"), "Germany")
        self.assertEqual(infer_country("Liga MX"), "Mexico")

    def test_unknown_competition_is_not_assigned_a_guessed_country(self):
        self.assertEqual(infer_country("International Friendly Tournament"), "")

    def test_season_slug_is_normalized(self):
        self.assertEqual(_slug_from_season("2026-27-eng.1"), "eng.1")
        self.assertEqual(_slug_from_season("fifa.wwc"), "fifa.wwc")

    def test_country_prefix_registry_covers_major_regions(self):
        self.assertEqual(COUNTRY_BY_PREFIX["eng"], "England")
        self.assertEqual(COUNTRY_BY_PREFIX["jpn"], "Japan")
        self.assertEqual(COUNTRY_BY_PREFIX["usa"], "USA")

    def test_competition_types_are_classified_conservatively(self):
        self.assertEqual(_competition_type("FIFA Women's World Cup", "fifa.wwc"), "National / International · Women")
        self.assertEqual(_competition_type("UEFA Champions League", "uefa.champions"), "Continental club")
        self.assertEqual(_competition_type("English FA Cup", "eng.fa"), "Domestic cup")
        self.assertEqual(_competition_type("Unknown Event", "x.unknown"), "Other / Unclassified")

    def test_catalogue_discovers_all_returned_leagues(self):
        payload = {"leagues": [
            {"slug": "eng.1", "name": "English Premier League"},
            {"slug": "fifa.wwc", "name": "FIFA Women's World Cup"},
        ]}
        class Response(io.BytesIO):
            pass
        with patch("leagues.urllib.request.urlopen", return_value=Response(json.dumps(payload).encode())):
            catalog = fetch_catalog()
        self.assertEqual(set(catalog), {"eng.1", "fifa.wwc"})
        self.assertEqual(catalog["eng.1"]["country"], "England")
        self.assertEqual(catalog["fifa.wwc"]["gender"], "Women")

    def test_catalogue_is_requested_for_the_selected_sport(self):
        payload = {"leagues": [{"slug": "nba", "name": "National Basketball Association"}]}
        class Response(io.BytesIO):
            pass
        with patch("leagues.urllib.request.urlopen", return_value=Response(json.dumps(payload).encode())) as opened:
            catalog = fetch_catalog("basketball")
        self.assertEqual(set(catalog), {"nba"})
        self.assertEqual(catalog["nba"]["sport"], "basketball")
        self.assertIn("sport=basketball", opened.call_args.args[0].full_url)


if __name__ == "__main__":
    unittest.main()
