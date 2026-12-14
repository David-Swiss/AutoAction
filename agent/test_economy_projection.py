import unittest
from economy import target_rate_projection


class TargetRateProjectionTests(unittest.TestCase):
    def test_calculates_required_rate_for_ten_billion_in_one_week(self):
        result = target_rate_projection("0", "10B", 7)
        self.assertEqual(result["remaining"], "10000000000")
        self.assertEqual(result["required_per_day"], "1428571428.57")
        self.assertEqual(result["required_per_hour"], "59523809.52")
        self.assertEqual(result["required_per_second"], "16534.3915")
        self.assertFalse(result["guaranteed"])

    def test_existing_balance_reduces_required_rate(self):
        result = target_rate_projection("3B", "10B", 7)
        self.assertEqual(result["remaining"], "7000000000")

    def test_rejects_invalid_duration_or_balance(self):
        self.assertIsNone(target_rate_projection("not a balance", "10B", 7))
        self.assertIsNone(target_rate_projection("0", "10B", 0))


if __name__ == "__main__":
    unittest.main()
