import tempfile
import unittest
from pathlib import Path

from audit_client_72_wire import compare_wire, read_trace


class WireAuditTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.report = self.root / 'result.xml'
        (self.root / 'Reply.proto').write_text("""message Reply {
  message Local {
    string unrelated = 1;
  }
  oneof detail {
    Child child = 1;
  }
  repeated uint32 ids = 2;
  map<uint32, Child> entries = 3;
  bool legacy = 50000;
}
""", encoding='utf8')
        (self.root / 'Child.proto').write_text("""message Child {
  uint32 count = 7;
  string unused = 8;
}
""", encoding='utf8')
        self.raw = """// CmdId: 20 | MergeFrom: 0x0
message X {
  enum State {
    UNKNOWN = 0;
    OTHER = 3;
  }
  Y a = 1;
  repeated uint32 b = 2;
  map<uint32, Y> c = 3;
}
message Y {
  int32 number = 7;
}
"""

    def result(self, raw=None, fields=None):
        return compare_wire(self.root, {'Reply': 20}, raw or self.raw, {20},
                            fields or {'Reply': {1, 2, 3}, 'Child': {7}})

    def test_reads_only_observed_tags_and_follows_oneofs_and_map_values(self):
        self.report.write_text("""<testsuite tests="1" failures="0" errors="0" skipped="0">
<system-out>ignored unrelated line
KCP server commands [20]
KCP fields Reply [1, 2, 3]
KCP fields Reply.EntriesEntry [1, 2]
KCP fields Child [7]
</system-out></testsuite>""", encoding='utf8')
        sent, tags = read_trace(self.report)
        self.assertEqual({20}, sent)
        self.assertEqual({'Reply': {1, 2, 3}, 'Child': {7}}, tags)
        result = self.result(fields=tags)
        self.assertEqual(4, result['checked'])
        self.assertFalse(result['mismatches'])
        self.assertFalse(result['unresolved'])
        self.assertEqual(2, self.result(fields={'Reply': {3}, 'Child': {7}})['checked'])

    def test_unreadable_tags_and_unreachable_children_are_not_reported_as_matches(self):
        raw = self.raw.replace('  Y a = 1;', '  // unresolved (serializer virtualized): Y a;')
        result = self.result(raw, {'Reply': {1, 2}, 'Child': {7}})
        self.assertEqual(1, result['checked'])
        self.assertEqual(['Child.7', 'Reply.1'], result['unresolved'])
        self.assertFalse(result['mismatches'])

    def test_missing_changed_or_placeholder_fields_fail_the_check(self):
        for bad in ['bytes b = 2;', 'uint32 b = 2;', 'fixed32 b = 9;']:
            with self.subTest(bad=bad):
                raw = self.raw.replace('repeated uint32 b = 2;', bad)
                self.assertTrue(self.result(raw)['mismatches'])
        self.assertTrue(self.result(self.raw.replace('map<uint32, Y>', 'map<string, Y>'))['mismatches'])
        self.assertTrue(self.result(fields={'Reply': {50000}})['mismatches'])

    def test_failed_skipped_and_empty_reports_are_not_evidence(self):
        rows = 'KCP server commands [20]\nKCP fields Reply [1]'
        for attr in ['skipped="1"', 'errors="1"', 'failures="1"', '']:
            body = rows if attr else ''
            self.report.write_text(
                f'<testsuite tests="1" {attr}><system-out>{body}</system-out></testsuite>',
                encoding='utf8')
            with self.assertRaises(ValueError):
                read_trace(self.report)

    def test_an_unrelated_or_stale_generated_schema_cannot_pass(self):
        with self.assertRaises(ValueError):
            compare_wire(self.root, {'Reply': 20}, self.raw, {21}, {'Reply': {1}})
        with self.assertRaises(ValueError):
            compare_wire(self.root, {'Reply': 20}, self.raw, {20}, {'Missing': {1}})
