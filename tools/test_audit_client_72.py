import unittest

from audit_client_72 import compare, resource_delta


class ProfileAuditTest(unittest.TestCase):
    def test_ids_and_names_are_independent(self):
        result = compare(
            {"Match": 3, "Renamed": 4, "Mismatch": 5},
            {"fork": {"Match": 3, "OldName": 4, "Mismatch": 6}},
            {3, 4, 6},
        )
        self.assertEqual(result["missing_from_osrel"], [5])
        self.assertEqual(result["fork"], {
            "matching_names_and_ids": 1,
            "absent_names": ["Renamed"],
            "different_ids": {"Mismatch": [5, 6]},
        })

    def test_matching_totals_can_hide_local_only_points(self):
        delta = resource_delta({"points": {1, 2, 3}}, {"points": {2, 3, 4}})
        self.assertEqual(delta["points"], {
            "local": 3, "reference": 3, "only_local": 1, "only_reference": 1,
        })


if __name__ == "__main__":
    unittest.main()
