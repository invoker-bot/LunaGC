"""Import every published event session, including reruns and unmatched history.

Only factual names, dates, versions, categories and source links are imported.
Gameplay/resource bindings remain separate from historical catalogue coverage.
Use --source tools/data/activity-history-source.json for a reproducible offline import.
"""
import argparse
import datetime as dt
import hashlib
import json
import pathlib
import re
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
WIKI_API = "https://wiki.biligame.com/ys/api.php"
SOURCE_QUERY = "[[分类:活动]]|?名称|?开始描述|?结束描述|?所属版本|?类别"


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "LunaGC activity catalogue importer"})
    with urllib.request.urlopen(request, timeout=45) as response:
        return response.read().decode("utf-8")


def fetch_source(fetcher=fetch):
    rows, offset = [], 0
    while True:
        params = {"action": "ask", "query": SOURCE_QUERY + f"|limit=500|offset={offset}", "format": "json"}
        response = json.loads(fetcher(WIKI_API + "?" + urllib.parse.urlencode(params)))
        rows.extend(response["query"]["results"].values())
        following = response.get("query-continue-offset")
        if following is None:
            break
        if following <= offset:
            raise ValueError("Activity source pagination did not advance")
        offset = following
    return rows


def normalized(name):
    return re.sub(r"[\W_]", "", name).replace("活动", "")


def series_name(name):
    # Candidate hints only: never assign the first run's ID based on a stripped title.
    return re.sub(r"第[零〇一二三四五六七八九十百两\d]+期$", "", normalized(name))


def source_page(url):
    if url.startswith("http"):
        return urllib.parse.unquote(urllib.parse.urlparse(url).path.partition("/ys/")[2])
    return url


def timestamp(value):
    match = re.fullmatch(r"(\d{4})/(\d\d)/(\d\d) (\d\d):(\d\d)(?::(\d\d))?", value.strip())
    if not match:
        date_only = re.match(r"(\d{4})/(\d\d)/(\d\d) .*(?:更新后|版本)", value.strip())
        return dt.date(*map(int, date_only.groups())).isoformat() if date_only else None
    return dt.datetime(*[int(part or 0) for part in match.groups()], tzinfo=dt.timezone(dt.timedelta(hours=8))).isoformat()


def build_catalogue(source_rows, resource_rows, names, type_ids, bindings=None, previous=None):
    bindings, previous = bindings or {}, previous or []
    resources = {row["activityId"]: row for row in resource_rows}
    by_name = {}
    for row in resource_rows:
        name = names.get(str(row.get("nameTextMapHash")), "")
        if name:
            by_name.setdefault(normalized(name), []).append(row["activityId"])
    old_keys = {source_page(row["sourceUrl"]): row["key"] for row in previous if row.get("sourceUrl")}
    sessions, seen_pages, review = {}, {}, []
    for source in source_rows:
        props = source["printouts"]
        page = source.get("fulltext") or source_page(source["fullurl"])
        name = next(iter(props.get("名称", [])), page)
        explicit = bindings.get(page)
        exact = by_name.get(normalized(name), [])
        candidates = sorted(set(exact or by_name.get(normalized(series_name(name)), [])))
        if explicit is not None:
            activity_id = explicit["activityId"] if isinstance(explicit, dict) else explicit
            if activity_id not in resources:
                raise ValueError(f"Binding for {page} references missing activity {activity_id}")
            match_kind = "bound"
        elif len(exact) == 1:
            activity_id, match_kind = exact[0], "exact-title"
        else:
            activity_id, match_kind = 0, "ambiguous" if candidates else "unmatched"
        resource = resources.get(activity_id)
        begin_description = next(iter(props.get("开始描述", [])), "")
        end_description = next(iter(props.get("结束描述", [])), "")
        begin, end = timestamp(begin_description), timestamp(end_description)
        identity = old_keys.get(page) or (
            f"{activity_id}-{begin[:10]}" if activity_id and begin else
            "history-" + hashlib.sha256(page.encode("utf-8")).hexdigest()[:20])
        row = {
            "key": identity, "activityId": activity_id,
            "activityType": type_ids.get(resource["activityType"], 0) if resource else 0,
            "typeName": resource["activityType"] if resource else "",
            "name": name, "sourcePage": page,
            "version": next(iter(props.get("所属版本", [])), ""),
            "categories": props.get("类别", []),
            "officialBeginTime": begin or "", "officialEndTime": end or "",
            "officialBeginDescription": begin_description, "officialEndDescription": end_description,
            "sourceUrl": source["fullurl"], "resourceMatch": match_kind,
            "candidateActivityIds": candidates,
            "scheduleId": activity_id * 1000 + 1 if activity_id else 0,
        }
        if identity in sessions and sessions[identity]["sourcePage"] != page:
            raise ValueError(f"Distinct historical sessions share key {identity}")
        if page in seen_pages and seen_pages[page] != row:
            raise ValueError(f"Conflicting source rows for {page}")
        seen_pages[page] = row
        sessions[identity] = row
        if not activity_id or not begin or not end:
            review.append({"sourcePage": page, "resourceMatch": match_kind,
                           "candidateActivityIds": candidates, "datesKnown": bool(begin and end)})
    entries = sorted(sessions.values(), key=lambda row: (row["officialBeginTime"] or "9999", row["sourcePage"]))
    bound_ids = {row["activityId"] for row in entries if row["activityId"]}
    for resource in resource_rows:
        activity_id = resource["activityId"]
        if activity_id in bound_ids:
            continue
        entries.append({
            "key": f"resource-{activity_id}", "activityId": activity_id,
            "activityType": type_ids.get(resource["activityType"], 0), "typeName": resource["activityType"],
            "name": names.get(str(resource.get("nameTextMapHash")), f"活动 #{activity_id}"),
            "sourcePage": "", "categories": [], "version": "",
            "officialBeginTime": "", "officialEndTime": "", "sourceUrl": "",
            "resourceMatch": "resource-only", "candidateActivityIds": [], "scheduleId": activity_id * 1000 + 1,
        })
    source_pages = {source.get("fulltext") or source_page(source["fullurl"]) for source in source_rows}
    imported_pages = {row["sourcePage"] for row in entries if row["sourcePage"]}
    if source_pages != imported_pages:
        raise ValueError("Source coverage mismatch: historical sessions were omitted")
    return entries, {
        "sourceSessions": len(source_pages), "importedSessions": len(imported_pages),
        "datedSessions": sum(bool(row["officialBeginTime"] and row["officialEndTime"]) for row in sessions.values()),
        "boundSessions": sum(row["activityId"] > 0 for row in sessions.values()),
        "unboundSessions": sum(row["activityId"] == 0 for row in sessions.values()),
        "resourceOnlyEntries": len(entries) - len(sessions), "catalogueEntries": len(entries),
        "resourceRecords": len(resources), "uncoveredSourcePages": sorted(source_pages - imported_pages),
        "review": review,
    }


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--resources", type=pathlib.Path, default=ROOT / "resources")
    parser.add_argument("--source", type=pathlib.Path, help="Offline source snapshot")
    parser.add_argument("--snapshot", type=pathlib.Path, help="Save factual source rows")
    parser.add_argument("--types", type=pathlib.Path, help="Optional local NewActivityType.cs snapshot")
    parser.add_argument("--bindings", type=pathlib.Path, default=ROOT / "tools/data/activity-history-bindings.json")
    parser.add_argument("--output", type=pathlib.Path, default=ROOT / "src/main/resources/defaults/data/ActivityHistory.json")
    parser.add_argument("--report", type=pathlib.Path, default=ROOT / "docs/data/activity-history-coverage.json")
    args = parser.parse_args()
    resource_rows = json.loads((args.resources / "ExcelBinOutput/NewActivityExcelConfigData.json").read_text(encoding="utf-8"))
    names = json.loads((args.resources / "TextMap/TextMapCHS.json").read_text(encoding="utf-8"))
    previous = json.loads(args.output.read_text(encoding="utf-8")) if args.output.exists() else []
    type_ids = {row["typeName"]: row["activityType"] for row in previous if row.get("typeName") and row.get("activityType")}
    if args.types:
        type_ids.update({name: int(value) for name, value in re.findall(r"(NEW_ACTIVITY_\w+)\s*=\s*(\d+)", args.types.read_text(encoding="utf-8-sig"))})
    server_types = (ROOT / "src/main/java/emu/grasscutter/game/props/ActivityType.java").read_text(encoding="utf-8")
    type_ids.update({name: int(value) for name, value in re.findall(r"(NEW_ACTIVITY_\w+)\((\d+)\)", server_types)})
    bindings = json.loads(args.bindings.read_text(encoding="utf-8")) if args.bindings.exists() else {}
    source_rows = json.loads(args.source.read_text(encoding="utf-8")) if args.source else fetch_source()
    source_rows = [{"fulltext": row["fulltext"], "fullurl": row["fullurl"],
                    "printouts": {key: row["printouts"].get(key, []) for key in ["名称", "开始描述", "结束描述", "所属版本", "类别"]}}
                   for row in source_rows]
    entries, report = build_catalogue(source_rows, resource_rows, names, type_ids, bindings, previous)
    report.update(sourceUrl="https://wiki.biligame.com/ys/活动一览", sourceQuery=SOURCE_QUERY,
                  sourceSha256=hashlib.sha256(json.dumps(source_rows, sort_keys=True, ensure_ascii=False).encode("utf-8")).hexdigest())
    if args.snapshot:
        write_json(args.snapshot, source_rows)
    write_json(args.output, entries)
    write_json(args.report, report)
    print(json.dumps({key: value for key, value in report.items() if key != "review"}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
