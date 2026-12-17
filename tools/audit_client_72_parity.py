"""Compare the 7.1 server's live opcode references with the 7.2 build profile."""
import argparse
from collections import Counter
import hashlib
import json
import mmap
import re
import struct

from audit_client_72 import PROFILE, REFS, ROOT, active_profile, opcodes, verify_checkouts
from audit_client_72_rejoin import CN_SHA256
from audit_client_72_wire import command_index
from extract_client_type_names import pe_file_offset


# Require the whole replacement, not just a matching number in another namespace.
PROFILE_PAIR = ('GetProfilePictureDataReq', 'GetProfilePictureDataRsp')
REPLACEMENTS = {
    'GetAllUnlockProfileDataReq': PROFILE_PAIR,
    'GetAllUnlockProfileDataRsp': PROFILE_PAIR,
    'AsterLittleInfoNotify': ('ActivityInfoNotify',),
    'AsterMidInfoNotify': ('ActivityInfoNotify',),
    'AsterMidCampInfoNotify': ('ActivityInfoNotify',),
}
UNCONFIRMED = {'SelectAsterMidDifficultyReq', 'SelectAsterMidDifficultyRsp'}
INACTIVE = {
    'WorldOwnerBlossomScheduleInfoNotify': 'logging filter only',
    'BeginCameraSceneLookNotify': 'unused constructor with no payload',
    'WindSeedType1Notify': 'client script transport disabled in the 7.2 profile',
}
# The CN registration and reader agree, but the response has no independent name yet.
PROVISIONAL = {'AvatarChangeElementTypeRsp': 27121}


def references_in(source):
    """Ignore commented handlers, string examples and annotations on outbound packets."""
    source = re.sub(r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'',
                    ' ', source, flags=re.S)
    commands = set(re.findall(r'\bPacketOpcodes\s*\.\s*(\w+)', source)) - {'class'}
    handlers = set(re.findall(
        r'@Opcodes\s*\(\s*(?:value\s*=\s*)?PacketOpcodes\s*\.\s*(\w+)', source))
    if not re.search(r'\bclass\s+\w+\s+extends\s+(?:[\w.]+\.)?PacketHandler\b', source):
        handlers.clear()
    return commands, handlers


def source_inventory(root):
    used, handlers = set(), set()
    for path in (root / 'src/main/java').rglob('*.java'):
        if path.name == 'PacketOpcodes.java':
            continue
        source = path.read_text(encoding='utf-8-sig')
        if 'PacketOpcodes' in source:
            names, routes = references_in(source)
            used.update(names)
            handlers.update(routes)
    return used, handlers


def compare_surface(base, target, used, handlers):
    baseline = {key for key in used if base.get(key, 0) > 0}
    enabled = {key for key, value in target.items() if value > 0}
    missing = baseline - enabled
    return {'baseline': len(baseline), 'covered': len(baseline & enabled),
            'handlers': len(handlers & baseline), 'missing_handlers': sorted(missing & handlers),
            'missing': sorted(missing)}


def request_routes(target, used, handlers):
    """Check new 7.2 requests too. A reply may have been inactive in 7.1."""
    active = {name for name, number in target.items() if number > 0}
    requests = {name for name in active if name.endswith('Req')}
    unmatched = {name for name in requests if name[:-3] + 'Rsp' not in active}
    # Several requests are answered with a notification or have no reply by design.
    # Require the matching Rsp only when the Java implementation references it.
    return {
        'requests': len(requests),
        'same_name_pairs': len(requests - unmatched),
        'without_same_name_reply': sorted(unmatched),
        'missing_handlers': sorted(requests - handlers),
        'missing_replies': sorted({name[:-3] + 'Rsp' for name in unmatched} & used),
    }


def review(result, target, handlers):
    missing = set(result['missing'])
    active = {key for key, value in target.items() if value > 0}
    replaced = {name: via for name, via in REPLACEMENTS.items()
                if name in missing and set(via) <= active
                and all(key in handlers for key in via if key.endswith('Req'))}
    return {
        'replacements': replaced,
        'inactive': {name: reason for name, reason in INACTIVE.items() if name in missing},
        'unconfirmed': sorted(missing & UNCONFIRMED),
        'provisional': {name: target[name] for name in PROVISIONAL if name in active},
        'unexpected_missing': sorted(missing - replaced.keys() - INACTIVE.keys() - UNCONFIRMED),
        'unexpectedly_enabled': sorted(active & (INACTIVE.keys() | UNCONFIRMED)),
    }


def getter_commands(image, start, end):
    """Presence of a literal command getter is not proof of its message semantics."""
    pattern = re.compile(rb'\x66\xb8(..)\xc3', re.S)
    return {struct.unpack('<H', match[1])[0] for match in pattern.finditer(image, start, end)}


def client_commands(path):
    with open(path, 'rb') as source, mmap.mmap(source.fileno(), 0, access=mmap.ACCESS_READ) as image:
        if hashlib.sha256(image).hexdigest() != CN_SHA256:
            raise ValueError('Different client build. Review its sections and protocol before use.')
        # il2cpp range for the SHA-bound CN 7.2 executable, independently checked with REA.
        size = 0x136A2C00
        start = pe_file_offset(image, 0x146D2B000, size)
        return getter_commands(image, start, start + size)


def profile_errors(base, target, commands=None, getters=None):
    errors = []
    if not target:
        errors.append('Empty profile')
    for key, code in target.items():
        if key == 'NONE' or key not in base or not 0 < code <= 32767:
            errors.append(f'Invalid binding {key}={code}')
        if commands is not None and code not in commands:
            errors.append(f'Missing OSREL command {key}={code}')
        if getters is not None and code not in getters:
            errors.append(f'Missing CN getter {key}={code}')
        if key in PROVISIONAL and PROVISIONAL[key] != code:
            errors.append(f'Review changed provisional binding {key}={code}')
    for code, count in Counter(target.values()).items():
        if count > 1:
            errors.append(f'Duplicate command {code}')
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--client', help='Optional read-only check against the pinned CN executable')
    parser.add_argument('--strict', action='store_true',
                        help='Also fail for acknowledged unconfirmed or provisional mappings')
    args = parser.parse_args()
    verify_checkouts()
    target, base = active_profile(), opcodes(ROOT)
    raw = (REFS / 'genshin-protocol/7.2.0/OSRELWin7.2.0.proto').read_text(encoding='utf8')
    commands = command_index(raw, target.values())
    getters = client_commands(args.client) if args.client else None
    errors = profile_errors(base, target, commands, getters)
    lines = (PROFILE / 'opcodes.properties').read_text(encoding='utf-8-sig').splitlines()
    entries = [line for line in lines if line.strip() and not line.lstrip().startswith('#')]
    if len(entries) != len(target):
        errors.append('Malformed or duplicate name in opcodes.properties')
    used, handlers = source_inventory(ROOT)
    result = compare_surface(base, target, used, handlers)
    routes = request_routes(target, used, handlers)
    decision = review(result, target, handlers)
    unused = sorted(target.keys() - used)
    if unused:
        errors.append('Active command absent from Java. Check packet constructors for a wrong ID.')
    print(json.dumps({
        'profile': len(target), 'osrel_commands': len(commands),
        'cn_getters': len(set(target.values()) & getters) if getters is not None else None,
        'profile_without_java_reference': unused,
        'surface': result, 'request_routes': routes, 'review': decision, 'errors': errors,
    }, indent=2))
    return int(bool(errors or routes['missing_handlers'] or routes['missing_replies']
                    or decision['unexpected_missing'] or decision['unexpectedly_enabled']
                    or args.strict and (decision['unconfirmed'] or decision['provisional'])))


if __name__ == '__main__':
    raise SystemExit(main())
