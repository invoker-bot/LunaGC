import tempfile
import unittest
from pathlib import Path

from audit_client_72 import compare, compare_fields, read_entity_id_shift, read_fields, resource_delta


class ProfileAuditTest(unittest.TestCase):
    def test_reference_entity_type_shift_is_an_independent_wire_setting(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            constants = root / "src/main/java/emu/grasscutter/GameConstants.java"
            constants.parent.mkdir(parents=True)
            constants.write_text("""// public static final int ENTITY_ID_BIT_SHIFT = 21;
                public static final int ENTITY_ID_BIT_SHIFT = 27; // 7.2
                public static final int DEFAULT_TEAMS = 4;
            """, encoding="utf-8")
            self.assertEqual(read_entity_id_shift(root), 27)
            constants.write_text("public static final int ENTITY_ID_BIT_SHIFT = version();",
                                 encoding="utf-8")
            self.assertIsNone(read_entity_id_shift(root))

    def test_field_comparison_ignores_comments_missing_names_and_compatibility_slots(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            proto = root / "src/main/proto"
            proto.mkdir(parents=True)
            (proto / "A.proto").write_text("""message A {
                // uint32 old = 5;
                repeated uint32 tags = 11;
                map<uint32, uint32> areas = 4;
                uint32 alias = 20001;
                bool pending = 1;
            }""", encoding="utf-8")
            fields = read_fields(root, {"A", "Absent"})
        result = compare_fields(
            {"A.tags": 11, "A.areas": 6, "A.old": 1, "A.alias": 4, "A.pending": 50000},
            fields,
        )
        self.assertEqual(result, {"comparable": 2, "different_tags": {"A.areas": [6, 4]}})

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
