import unittest

import audit_client_72_rejoin as audit
from audit_client_72_wire import messages


class RejoinChecks(unittest.TestCase):
    def test_statue_map_and_entity_reports_require_the_captured_commands(self):
        expected = {
            'EnterTransPointRegionNotify': 25959, 'ExitTransPointRegionNotify': 3410,
            'GetMapMarkTipsReq': 20856, 'GetMapMarkTipsRsp': 25684,
            'GetCityReputationMapInfoReq': 29401, 'GetCityReputationMapInfoRsp': 27248,
            'EntityAiKillSelfNotify': 9194,
        }
        self.assertEqual(expected, {name: binding[0] for name, binding in audit.BINDINGS.items()
                                    if name in expected})
        self.assertEqual(expected, {name: value for name, value in audit.active_profile().items()
                                    if name in expected})

    def test_wrong_command_is_rejected_even_with_an_empty_payload(self):
        bindings = {'ExampleReq': (17, 'X', 0x30)}
        raw = '// CmdId: 17 | MergeFrom: 0x0\nmessage X {}\n'
        self.assertEqual({'ExampleReq': 'X'}, audit.bind({'ExampleReq': 17}, raw, bindings))
        with self.assertRaises(ValueError):
            audit.bind({'ExampleReq': 19}, raw, bindings)
        with self.assertRaises(ValueError):
            audit.bind({'ExampleReq': 17}, raw.replace('X', 'Y'), bindings)
        with self.assertRaises(ValueError):
            audit.check_layouts({'ExampleReq': 'X'}, {'ExampleReq': ''}, {'X': 'uint32 value = 1;'})

    def test_recurses_into_lists_and_ignores_only_unbound_compatibility_tags(self):
        local = messages("""message Example {
  message Entry {
    uint32 id = 5;
    float legacy = 50001;
  }
  repeated Entry items = 3;
}
""")
        raw = """message X {
  repeated Y list = 3;
}
message Y {
  uint32 value = 5;
}
"""
        bindings = {'Example': 'X'}
        self.assertEqual(2, audit.check_layouts(bindings, local, messages(raw)))
        for invalid in (raw.replace('repeated ', ''), raw.replace('uint32', 'float'),
                        raw.replace('5;', '4;'), raw.replace('Y list', 'int32 list')):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                audit.check_layouts(bindings, local, messages(invalid))

    def test_a_getter_must_return_the_exact_16_bit_command(self):
        self.assertTrue(audit.is_getter(bytes.fromhex('66b8bc06c3'), 1724))
        self.assertFalse(audit.is_getter(bytes.fromhex('66b8bc06c3'), 1725))
        self.assertFalse(audit.is_getter(bytes.fromhex('66b8bc06'), 1724))

    def test_equal_wire_width_is_insufficient_for_rejoin_fields(self):
        for actual, expected in [('uint32', 'int32'), ('int32', 'sint32'), ('uint32', 'bool'),
                                 ('uint32', 'uint64'), ('bytes', 'string'), ('fixed32', 'float'),
                                 ('map<uint32, int32>', 'map<int32, int32>')]:
            with self.subTest(actual=actual, expected=expected), self.assertRaises(ValueError):
                audit.check_layouts({'Rejoin': 'X'}, {'Rejoin': f'{actual} data = 1;'},
                                    {'X': f'{expected} data = 1;'})

    def test_enum_aliases_are_limited_to_the_matching_field_and_values(self):
        local = {'WorldWatcherInfo': 'uint32 reward_state = 2;'}
        remote = {'X': 'LGBAAILOFOG state = 2;'}
        self.assertEqual(1, audit.check_layouts({'WorldWatcherInfo': 'X'}, local, remote))
        with self.assertRaises(ValueError):
            audit.check_layouts({'Other': 'X'}, {'Other': local['WorldWatcherInfo']}, remote)
        shape = 'enum ShapeType { ShapeType_OBSTACLE_SHAPE_CAPSULE = 0; ShapeType_OBSTACLE_SHAPE_BOX = 1; }'
        raw = shape.replace('ShapeType', 'POFFMIJFHNB') + """
        enum LGBAAILOFOG {
          LGBAAILOFOG_UNFINISHED = 0;
          LGBAAILOFOG_FINISHED = 1;
          LGBAAILOFOG_TAKEN_REWARD = 2;
        }"""
        self.assertEqual(2, audit.verify_enums(shape, raw))
        for a, b in [(shape, raw.replace('REWARD = 2', 'REWARD = 1')),
                     (shape.replace('BOX = 1', 'BOX = 5'), raw),
                     (shape, raw.replace('CAPSULE = 0', 'CAPSULE = 2')),
                     (shape, '')]:
            with self.subTest(raw=b, shape=a), self.assertRaises(ValueError):
                audit.verify_enums(a, b)

    def test_report_distinguishes_partial_models_from_an_empty_remote_message(self):
        omitted = {}
        self.assertEqual(1, audit.check_layouts({'Reply': 'X'}, {'Reply': 'int32 code = 1;'},
                         {'X': 'int32 code = 1;\n  repeated uint32 active = 14;'}, omitted))
        self.assertEqual({'Reply': [14]}, omitted)
