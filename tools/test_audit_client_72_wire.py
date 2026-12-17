import tempfile
import unittest
from pathlib import Path

import audit_client_72_wire as audit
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

    def test_duplicate_commands_require_the_exact_reviewed_candidates(self):
        duplicate = self.raw + "// CmdId: 20 | MergeFrom: 0x0\nmessage Other {\n}\n"
        with self.assertRaisesRegex(ValueError, 'Ambiguous.*20'):
            self.result(raw=duplicate)

        def entry(name):
            return f'// CmdId: 1017 | MergeFrom: 0x0\nmessage {name} {{\n}}\n'

        a, b = entry('HDPGCNCMACO'), entry('NCJGOJMOPHB')
        for raw in (a + b, b + a):
            self.assertEqual({1017: 'HDPGCNCMACO'}, audit.command_index(raw, {1017}))
        with self.assertRaisesRegex(ValueError, 'Ambiguous.*1017'):
            audit.command_index(a + b + entry('NewCandidate'), {1017})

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

    def test_nested_message_type_is_scoped_and_checked_when_present_on_the_wire(self):
        (self.root / 'Reply.proto').write_text("""
message Reply {
  // A brace in a comment must not end a message: }
  message Info {
    uint32 state = 7;
  }
  Info data = 1;
}
""", encoding='utf8')
        (self.root / 'Info.proto').write_text("message Info {\n  string other = 7;\n}\n", encoding='utf8')
        self.report.write_text("""<testsuite tests="1"><system-out>
KCP server commands [20]
KCP fields Reply [1]
KCP fields Reply.Info [7]
</system-out></testsuite>""", encoding='utf8')
        _, tags = read_trace(self.report)
        self.assertEqual({'Reply': {1}, 'Reply.Info': {7}}, tags)
        self.assertEqual(2, self.result(fields=tags)['checked'])
        broken = self.raw.replace('int32 number = 7;', 'string number = 7;')
        self.assertTrue(self.result(broken, tags)['mismatches'])

    def test_empty_messages_cannot_swallow_the_next_schema(self):
        schema = audit.messages("message Request {}\nmessage Response {\n int32 retcode = 1;\n}\n")
        self.assertEqual({}, audit.fields(schema['Request']))
        self.assertEqual({1: ('int32', False)}, audit.fields(schema['Response']))

    def test_named_references_are_separate_from_unresolved_osrel_paths(self):
        raw = self.raw.replace('  Y a = 1;', '  // unresolved (serializer virtualized): Y a;')
        result = self.result(raw, {'Reply': {1, 2}, 'Child': {7}})
        refs = {'left': self.root, 'right': self.root}
        evidence = audit.named_evidence(self.root, refs, result['unresolved'])
        self.assertEqual(2, evidence['all_match'])
        self.assertEqual({'left': 2, 'right': 2}, evidence['matches'])
        self.assertFalse(evidence['gaps'])
        self.assertEqual(['Child.7', 'Reply.1'], result['unresolved'])
        self.assertEqual(1, result['checked'])

    def test_named_evidence_requires_name_number_type_and_cardinality_in_each_source(self):
        other = self.root / 'other'
        other.mkdir()
        refs = {'first': self.root, 'second': other}
        for field in ['uint32 count = 1;', 'repeated uint32 count = 7;',
                      'string count = 7;', 'uint32 unrelated = 7;', 'uint32 count = 50000;',
                      '// uint32 count = 7;', 'message Internal { uint32 count = 7; }']:
            with self.subTest(field=field):
                (other / 'Child.proto').write_text('message Child {\n  ' + field + '\n}\n', encoding='utf8')
                evidence = audit.named_evidence(self.root, refs, ['Child.7'])
                self.assertEqual(0, evidence['all_match'])
                self.assertEqual({'first': 1, 'second': 0}, evidence['matches'])
                self.assertEqual({'Child.7': ['second']}, evidence['gaps'])

    def test_missing_schemas_and_stub_numbers_never_count_as_named_evidence(self):
        refs = {'first': self.root, 'missing': self.root / 'not-there'}
        evidence = audit.named_evidence(self.root, refs, ['Reply.50000', 'Missing.7', 'Child.7'])
        self.assertEqual(0, evidence['all_match'])
        self.assertEqual({'first': 1, 'missing': 0}, evidence['matches'])
        self.assertEqual(['first', 'missing'], evidence['gaps']['Reply.50000'])
        self.assertEqual(['first', 'missing'], evidence['gaps']['Missing.7'])
        self.assertEqual(0, audit.named_evidence(self.root, {}, ['Child.7'])['all_match'])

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
