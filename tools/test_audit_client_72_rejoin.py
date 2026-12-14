import unittest

import audit_client_72_rejoin as audit
from audit_client_72_wire import messages


class RejoinChecks(unittest.TestCase):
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
