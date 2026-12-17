"""Compare field numbers used by the 7.2 KCP test with the pinned OSREL schema."""
import json
import re
from collections import defaultdict, deque
from pathlib import Path
from xml.etree import ElementTree

from audit_client_72 import REFS, ROOT, SERVERS, active_profile, verify_checkouts

BUILD = ROOT / 'build/client-7.2.0'
REPORT = BUILD / 'test-results/clientSceneSmokeTest/TEST-io.grasscutter.ClientSceneSmokeTest.xml'


def read_trace(report):
    """Read only the two metadata lines written by ClientWireFields."""
    suite = ElementTree.parse(report).getroot()
    if int(suite.get('tests', 0)) < 1 or any(
            int(suite.get(key, 0)) for key in ('failures', 'errors', 'skipped')):
        raise ValueError('Expected a passing clientSceneSmokeTest without skips')
    sent, tags = set(), {}
    for line in suite.findtext('system-out', '').splitlines():
        if match := re.fullmatch(r'KCP server commands \[([\d, ]+)\]', line):
            sent.update(map(int, match[1].split(',')))
        elif match := re.fullmatch(r'KCP fields ([\w.]+) \[([\d, ]+)\]', line):
            name = re.sub(r'^recovered\.p_\w+\.', '', match[1])
            # Map keys and values are checked in the parent map declaration.
            if '.' not in match[1] or not name.endswith('Entry'):
                tags.setdefault(name, set()).update(map(int, match[2].split(',')))
    if not sent or not tags:
        raise ValueError('No KCP command and field trace in report')
    return sent, tags


def messages(text):
    """Index message bodies with their enclosing names, including one-line empty requests."""
    result, scopes, blocks = {}, [], []
    tokens = r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\])*"|\bmessage\s+(\w+)\s*\{|[{}]'
    for match in re.finditer(tokens, text, re.S):
        if match[1]:
            scopes.append(match[1])
            blocks.append(match.end())
        elif match[0] == '{':
            blocks.append(None)
        elif match[0] == '}' and blocks:
            start = blocks.pop()
            if start is not None:
                result['.'.join(scopes)] = text[start:match.start()]
                scopes.pop()
    return result


def declarations(body):
    body = re.sub(r'//[^\n]*|/\*.*?\*/', '', body, flags=re.S)
    # Remove the innermost declarations first. Keep oneof arms.
    nested = r'\b(?:enum|message)\s+\w+\s*\{[^{}]*\}'
    while re.search(nested, body):
        body = re.sub(nested, '', body)
    return {int(tag): (name, kind, modifier == 'repeated')
            for modifier, kind, name, tag in re.findall(
                r'^[ \t]*(?:(repeated|optional)\s+)?(map<[^>\n]+>|[\w.]+)\s+(\w+)\s*=\s*(\d+)',
                body, re.M)}


def fields(body):
    return {tag: (kind, repeated)
            for tag, (_, kind, repeated) in declarations(body).items()}


def named_evidence(directory, references, unresolved):
    """Cross-check named schemas without upgrading evidence from an unreadable OSREL path."""
    cache = {}

    def declaration(root, name, tag):
        key = (root, name)
        if key not in cache:
            path = Path(root) / (name.split('.')[0] + '.proto')
            schema = messages(path.read_text(encoding='utf-8-sig')) if path.is_file() else {}
            cache[key] = declarations(schema.get(name, ''))
        return cache[key].get(tag)

    matches = dict.fromkeys(references, 0)
    gaps, unanimous = {}, 0
    for key in sorted(set(unresolved)):
        name, field = key.rsplit('.', 1)
        tag = int(field)
        expected = declaration(directory, name, tag) if 0 < tag < 20000 else None
        for source, root in references.items():
            if expected is not None and declaration(root, name, tag) == expected:
                matches[source] += 1
            else:
                gaps.setdefault(key, []).append(source)
        if references and key not in gaps:
            unanimous += 1
    return {'all_match': unanimous, 'matches': matches, 'gaps': gaps}


def shape(kind, lookup):
    """Check encoding categories. Same-width scalars can have different meanings."""
    if kind.startswith('map<'):
        key, value = kind[4:-1].split(',')
        return ('map', shape(key.strip(), lookup), shape(value.strip(), lookup))
    if kind in ('bytes', 'string'):
        return 'bytes'
    if kind in ('fixed64', 'sfixed64', 'double'):
        return '64-bit'
    if kind in ('fixed32', 'sfixed32', 'float'):
        return '32-bit'
    return 'message' if lookup(kind.split('.')[-1]) is not None else 'varint'


def value_type(kind):
    return kind.split(',')[-1].rstrip('>').strip().split('.')[-1]


def command_index(raw, selected):
    """Choose only reviewed layouts when a numeric command is not unique in the dump."""
    choices = defaultdict(set)
    selected = set(selected)
    for code, name in re.findall(r'^// CmdId: (\d+) [^\n]*\nmessage (\w+)', raw, re.M):
        if int(code) in selected:
            choices[int(code)].add(name)
    commands = {}
    for code, names in choices.items():
        if len(names) == 1:
            commands[code] = next(iter(names))
        elif code == 1017 and names == {'HDPGCNCMACO', 'NCJGOJMOPHB'}:
            # EnterSceneDoneReq. CN sender 0x1121e380 references the class of the
            # 0xa75bee0 getter. Its uint32 serializer in the OSREL dump is unresolved.
            commands[code] = 'HDPGCNCMACO'
        else:
            raise ValueError(f'Ambiguous command {code}: {sorted(names)}')
    return commands


def compare_wire(directory, profile, raw, sent, tags):
    remote = messages(raw)
    commands = command_index(raw, sent)
    schema = {}

    def local(name):
        if name not in schema:
            path = Path(directory) / (name + '.proto')
            schema[name] = None
            if path.is_file():
                schema.update(messages(path.read_text(encoding='utf-8-sig')))
        return schema[name]

    def resolve(scope, child, index):
        while scope:
            candidate = scope + '.' + child
            if candidate in index:
                return candidate
            scope = scope.rpartition('.')[0]
        return child

    queue = deque((name, commands[op]) for name, op in profile.items()
                  if op in commands and op in sent)
    seen, checked, errors = set(), set(), set()
    observed = {f'{name}.{tag}' for name, values in tags.items() for tag in values}
    for name, values in tags.items():
        errors.update(f'{name}.{n}: placeholder' for n in values if n >= 50000)
    while queue:
        name, ref = queue.popleft()
        if (name, ref) in seen or local(name) is None or ref not in remote:
            continue
        seen.add((name, ref))
        left, right = fields(local(name)), fields(remote[ref])
        for n in tags.get(name, set()) & left.keys():
            key = f'{name}.{n}'
            if n not in right:
                if 'unresolved' not in remote[ref] and 'virtualized' not in remote[ref]:
                    errors.add(f'{key}: absent in {ref}')
                continue
            a, repeated = left[n]
            b, other_repeated = right[n]
            left_shape = shape(a, lambda kind: local(resolve(name, kind, schema)))
            right_shape = shape(b, lambda kind: remote.get(resolve(ref, kind, remote)))
            if repeated != other_repeated or left_shape != right_shape:
                errors.add(f'{key}: incompatible {a} vs {b} or different cardinality')
                continue
            checked.add(key)
            child = resolve(ref, value_type(b), remote)
            if child in remote:
                queue.append((resolve(name, value_type(a), schema), child))
    if not checked and not errors:
        raise ValueError('No observed fields match the current profile and generated schemas')
    return {'commands': len(sent), 'messages': len(tags), 'observed': len(observed),
            'checked': len(checked), 'unresolved': sorted(observed - checked),
            'mismatches': sorted(errors)}


def main():
    verify_checkouts()
    directory = BUILD / 'generated/client-protocol/proto'
    if not directory.is_dir() or not REPORT.is_file():
        raise SystemExit('Run the 7.2 clientSceneSmokeTest first')
    raw = (REFS / 'genshin-protocol/7.2.0/OSRELWin7.2.0.proto').read_text(encoding='utf8')
    result = compare_wire(directory, active_profile(), raw, *read_trace(REPORT))
    references = {name: REFS / name / 'src/main/proto' for name in SERVERS}
    result['named_evidence'] = named_evidence(directory, references, result['unresolved'])
    print(json.dumps(result, indent=2))
    return int(bool(result['mismatches']))


if __name__ == '__main__':
    raise SystemExit(main())
