import unittest
from leaderboard import parse_leaderboard_rows, leaderboard_summary


class LeaderboardParserTests(unittest.TestCase):
    def test_parses_only_explicit_rank_and_balance(self):
        items = [
            {"name": "#1 PlayerOne", "lore": ["Balance: 10B Coins"]},
            {"name": "Rank: 2 PlayerTwo", "lore": ["$8.5B"]},
            {"name": "PlayerThree", "lore": ["Balance: 7B Coins"]},
            {"name": "#1001 OutsideRange", "lore": ["Balance: 6B Coins"]},
            {"name": "#3 NoBalance", "lore": ["Online: yes"]},
        ]
        rows = parse_leaderboard_rows(items)
        self.assertEqual([row["rank"] for row in rows], [1, 2])
        self.assertEqual(rows[0]["player"], "PlayerOne")
        self.assertEqual(rows[0]["balance"], "10000000000")

    def test_deduplicates_ranks_and_limits_input(self):
        items = [
            {"name": "#4 First", "lore": ["4B Coins"]},
            {"name": "#4 Duplicate", "lore": ["3B Coins"]},
        ]
        self.assertEqual(len(parse_leaderboard_rows(items)), 1)
        self.assertEqual(parse_leaderboard_rows(None), [])

    def test_summary_does_not_claim_top_1000_from_partial_menu(self):
        summary = leaderboard_summary([
            {"name": "#1 Player", "lore": ["1B Coins"]},
            {"name": "#2 Player2", "lore": ["900M Coins"]},
        ])
        self.assertEqual(summary["visible_ranked_entries"], 2)
        self.assertFalse(summary["top_1000_complete"])
        self.assertEqual(summary["source"], "visible_menu_items_only")


if __name__ == "__main__":
    unittest.main()
