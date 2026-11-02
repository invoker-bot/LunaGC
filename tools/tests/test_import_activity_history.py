import importlib.util
import json
from pathlib import Path
import unittest
from urllib.parse import parse_qs, urlparse


ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location("activity_history", ROOT / "tools/import_activity_history.py")
IMPORTER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(IMPORTER)


def source(title, begin="2020/10/26 04:00", end="2020/11/02 03:59", version="1.0"):
    return {"fulltext": title, "fullurl": "https://wiki.biligame.com/ys/" + title,
            "printouts": {"名称": [title], "开始描述": [begin], "结束描述": [end],
                          "所属版本": [version], "类别": ["常规活动"]}}


class ActivityHistoryImportTest(unittest.TestCase):
    def catalogue(self, sources, resources=None, names=None, **kwargs):
        return IMPORTER.build_catalogue(
            sources, resources or [{"activityId": 5003, "activityType": "SALESMAN", "nameTextMapHash": 1}],
            names or {"1": "百货奇货"}, {"SALESMAN": 2}, **kwargs)

    def test_every_rerun_survives_without_reusing_first_run_resource(self):
        entries, report = self.catalogue([
            source("百货奇货"), source("百货奇货·第二期", version="1.2"),
            source("百货奇货·第九期", version="4.3"), source("网页活动", "版本期间", "结束时间待定")])
        self.assertEqual(4, report["importedSessions"])
        self.assertEqual(1, report["boundSessions"])
        self.assertEqual(3, report["unboundSessions"])
        self.assertEqual([], report["uncoveredSourcePages"])
        self.assertEqual(4, len({row["key"] for row in entries}))
        second = next(row for row in entries if row["sourcePage"].endswith("第二期"))
        self.assertEqual(0, second["activityId"])
        self.assertEqual("ambiguous", second["resourceMatch"])
        self.assertEqual([5003], second["candidateActivityIds"])
        self.assertTrue(any(row["officialBeginDescription"] == "版本期间" for row in entries))

    def test_ambiguous_title_is_only_bound_with_explicit_evidence(self):
        resources = [{"activityId": n, "activityType": "SALESMAN", "nameTextMapHash": 1} for n in [5003, 5012]]
        entries, report = self.catalogue([source("百货奇货")], resources=resources)
        self.assertEqual(0, entries[0]["activityId"])
        self.assertEqual([5003, 5012], entries[0]["candidateActivityIds"])
        self.assertEqual(2, report["resourceOnlyEntries"])
        entries, _ = self.catalogue([source("百货奇货")], resources=resources,
                                    bindings={"百货奇货": {"activityId": 5003, "basis": "verified"}})
        self.assertEqual(5003, entries[0]["activityId"])
        with self.assertRaisesRegex(ValueError, "missing activity"):
            self.catalogue([source("百货奇货")], bindings={"百货奇货": 99999})

    def test_quoted_historical_rerun_title_still_retains_resource_candidates(self):
        entries, _ = self.catalogue([source("「百货奇货·第二期」")])
        self.assertEqual(0, entries[0]["activityId"])
        self.assertEqual([5003], entries[0]["candidateActivityIds"])

    def test_existing_schedule_key_and_unbound_key_survive_reordering(self):
        sources = [source("百货奇货"), source("百货奇货·第二期")]
        previous = [{"key": "saved-first-key", "sourceUrl": sources[0]["fullurl"]}]
        entries, _ = self.catalogue(sources, previous=previous)
        reversed_entries, _ = self.catalogue(list(reversed(sources)), previous=previous)
        self.assertEqual(entries, reversed_entries)
        self.assertEqual("saved-first-key", entries[0]["key"])

    def test_conflicting_page_or_key_is_rejected_instead_of_dropping_a_session(self):
        with self.assertRaisesRegex(ValueError, "Conflicting source"):
            self.catalogue([source("百货奇货"), source("百货奇货", version="9.9")])
        with self.assertRaisesRegex(ValueError, "Distinct historical sessions"):
            self.catalogue([source("百货奇货"), source("百货奇货·第二期")],
                           bindings={"百货奇货·第二期": 5003})

    def test_pagination_reads_later_pages_and_rejects_stalled_cursor(self):
        offsets = []

        def fetcher(url):
            query = parse_qs(urlparse(url).query)["query"][0]
            offset = int(query.rsplit("offset=", 1)[1])
            offsets.append(offset)
            return json.dumps({"query": {"results": {str(offset): source(str(offset))}},
                               **({"query-continue-offset": 500} if offset == 0 else {})})

        self.assertEqual(2, len(IMPORTER.fetch_source(fetcher)))
        self.assertEqual([0, 500], offsets)
        with self.assertRaisesRegex(ValueError, "did not advance"):
            IMPORTER.fetch_source(lambda _: '{"query":{"results":{}},"query-continue-offset":0}')

    def test_bundled_snapshot_covers_every_source_session_and_resource_record(self):
        read = lambda path: json.loads((ROOT / path).read_text(encoding="utf-8"))
        sources = read("tools/data/activity-history-source.json")
        catalogue = read("src/main/resources/defaults/data/ActivityHistory.json")
        report = read("docs/data/activity-history-coverage.json")
        historical = [row for row in catalogue if row["sourceUrl"]]
        self.assertEqual({row["fulltext"] for row in sources}, {row["sourcePage"] for row in historical})
        self.assertEqual(report["sourceSessions"], len(historical))
        self.assertEqual(529, len(historical))
        self.assertEqual(401, len({row["activityId"] for row in catalogue if row["activityId"] > 0}))
        self.assertEqual(len(catalogue), len({row["key"] for row in catalogue}))
        self.assertEqual(report["boundSessions"], sum(row["activityId"] > 0 for row in historical))
        self.assertTrue(all(row["activityType"] == 0 and row["scheduleId"] == 0
                            for row in historical if row["activityId"] == 0))


if __name__ == "__main__":
    unittest.main()
