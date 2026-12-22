"""Verify 7.2 rejoin declarations and optionally the local CN client command getters."""
import argparse
import hashlib
import json
import mmap
import re
import struct

from audit_client_72 import REFS, active_profile, verify_checkouts
from audit_client_72_wire import BUILD, command_index, fields, messages, shape, value_type
from extract_client_type_names import pe_file_offset

CN_SHA256 = '8b014f64b5dc12fbc476e0c362b053abfdd7a1378cd282e4ad81057621dbd6b5'
# Local name -> command, OSREL message, getter RVA in the SHA-bound CN executable.
# Getter presence and field compatibility do not independently establish request/response pairing.
BINDINGS = {
    'EnterTransPointRegionNotify': (25959, 'FDHBGLMMEDB', 0x14502990),
    'ExitTransPointRegionNotify': (3410, 'MPIHPIMBEID', 0xFEC5990),
    'GetMapMarkTipsReq': (20856, 'DDPNBJCCEDF', 0x1366A960),
    'GetMapMarkTipsRsp': (25684, 'AGLOAOLMOMF', 0xB11FD00),
    'GetCityReputationMapInfoReq': (29401, 'CBNDHNALGMM', 0x11B2A630),
    'GetCityReputationMapInfoRsp': (27248, 'NKCGIJMDMKG', 0xA0D7E10),
    # This verifies the entity-ID field and command only. The semantic label is provisional.
    'EntityAiKillSelfNotify': (9194, 'NBMBGBAGHHO', 0x132EC3D0),
    'SceneEntityDrownReq': (1724, 'MDBEHGEKCLI', 0x1308A370),
    'SceneEntityDrownRsp': (21549, 'LEKPEKHGAGM', 0x1179AEC0),
    'GetBeyondArchiveListReq': (2280, 'EIFFLJMLMBA', 0x11E14370),
    'BeyondArchiveListNotify': (22036, 'DEHMDGFBMEK', 0xEAE66C0),
    'ObstacleModifyNotify': (2330, 'DEHKFKBGCCI', 0x1034C8C0),
    'GetSceneStateIdsReq': (3486, 'MINFOKMEOJC', 0x8616B30),
    'GetSceneStateIdsRsp': (9029, 'PPKPAHADMDB', 0xC6D7E00),
    'GetMultistagePlayInfoReq': (5863, 'JOLFONBCHEC', 0x11677CD0),
    'GetMultistagePlayInfoRsp': (23086, 'HPOIEBEAPDA', 0xBF7D5B0),
    'FrameSyncRejoinReq': (7253, 'NKKCCGBIIGF', 0x10EC5380),
    'FrameSyncRejoinRsp': (29292, 'CLNDMOFCDKK', 0x129703C0),
    'InvestigationItemQueryReq': (9469, 'LNPNAAMKGKE', 0x78FD950),
    'InvestigationItemQueryRsp': (6381, 'KMEAJJLHOGE', 0x11702690),
    'InvestigationItemListNotify': (7240, 'JMIJDMCHLBG', 0x9C62290),
    'BeyondCosmeticDataNotify': (6288, 'PLAMDHLIDCC', 0xAE2BD30),
    'BeyondAddCosmeticNotify': (20286, 'HDIBEMPAOKK', 0x12CB7680),
    'MusicGameBookAllDataNotify': (7274, 'GHGHDJMOCDO', 0x8262300),
    'TeamHexenzirkelChangeNotify': (25838, 'GOCCIJNCONH', 0xA72C770),
    'WorldWatcherAllDataNotify': (932, 'LALNBPOJCMA', 0x9DAC3E0),
    'BeyondHandbookDataNotify': (5579, 'JBGKGJKJJLM', 0xC002600),
    'WorldWatcherInfoUpdateNotify': (6688, 'PPNLPHIIFON', 0x142C6CF0),
    'ToTheMoonPingReq': (6151, 'AGALAJOAIGE', 0xBD12DB0),
    'ToTheMoonPingRsp': (6112, 'HKHFANDBJKJ', 0x836DFD0),
    'PathfindingPingReq': (2343, 'FPJKHKFPIGB', 0xEE35090),
    'PathfindingPingRsp': (2359, 'MKINEJLIPJM', 0xFE9A260),
    'ServerDisconnectClientNotify': (94, 'KEGHLEHMMBB', 0xCC8A1D0),
    'UseItemReq': (2122, 'OFDFMPGKDJD', 0x127BBEA0),
    'UseItemRsp': (24995, 'HBDNEMFBMFL', 0xD6FAB30),
    'MusicGameBookSaveSettingsReq': (29756, 'AIBNLCCCDDP', 0xD4E8270),
    'MusicGameBookSaveSettingsRsp': (5760, 'FDOPEFGNEIO', 0x12B11C10),
    'MusicGameBookSaveModsReq': (7286, 'FLAHOMEGMCJ', 0x11384D40),
    'MusicGameBookSaveModsRsp': (23352, 'AKNEFLCBIDP', 0x9A24530),
    'MusicGameThemeUnlockNotify': (2563, 'IGEGOJFIEPN', 0xBFAEAB0),
}


def bind(profile, raw, bindings):
    commands = command_index(raw, profile.values())
    result = {}
    for name, (command, reference, _) in bindings.items():
        if profile.get(name) != command or commands.get(command) != reference:
            raise ValueError(f'Command or snapshot changed for {name} ({command})')
        result[name] = reference
    return result


def is_getter(data, command):
    return data == b'\x66\xb8' + struct.pack('<H', command) + b'\xc3'


def verify_getters(path):
    with open(path, 'rb') as source, mmap.mmap(source.fileno(), 0, access=mmap.ACCESS_READ) as image:
        if hashlib.sha256(image).hexdigest() != CN_SHA256:
            raise ValueError('This audit only supports the documented CN 7.2 executable')
        for name, (command, _, rva) in BINDINGS.items():
            offset = pe_file_offset(image, 0x140000000 + rva, 5)
            if not is_getter(image[offset:offset + 5], command):
                raise ValueError(f'Unexpected command getter for {name}')
    return len(BINDINGS)


def verify_enums(shape_proto, raw):
    """Check the values behind the two enum aliases used by the rejoin profile."""
    def read(text, name):
        text = re.sub(r'//[^\n]*|/\*.*?\*/', '', text, flags=re.S)
        bodies = re.findall(rf'\benum\s+{name}\s*\{{([^{{}}]*)\}}', text)
        if len(bodies) != 1:
            raise ValueError(f'Expected one enum {name}')
        return {k.removeprefix(name + '_'): int(v)
                for k, v in re.findall(r'(\w+)\s*=\s*(-?\d+)\s*;', bodies[0])}

    shapes = {'OBSTACLE_SHAPE_CAPSULE': 0, 'OBSTACLE_SHAPE_BOX': 1}
    if read(shape_proto, 'ShapeType') != shapes or read(raw, 'POFFMIJFHNB') != shapes:
        raise ValueError('Unexpected obstacle shape values')
    if read(raw, 'LGBAAILOFOG') != {'UNFINISHED': 0, 'FINISHED': 1, 'TAKEN_REWARD': 2}:
        raise ValueError('Unexpected handbook reward states')
    return 2


def check_layouts(bindings, local, remote, omitted=None):
    """Check all bound declarations, including branches absent from empty login snapshots."""
    checked = 0
    pending = list(bindings.items())
    seen = set()
    while pending:
        name, ref = pending.pop()
        if (name, ref) in seen:
            continue
        seen.add((name, ref))
        if name not in local or ref not in remote:
            raise ValueError(f'Message missing for {name} / {ref}')
        left = fields(local[name])
        right = fields(remote[ref])
        if not left and right:
            raise ValueError(f'Expected an empty {name}, found fields in {ref}')
        if omitted is not None and right.keys() - left.keys():
            omitted[name] = sorted(right.keys() - left.keys())

        def lookup(child):
            return local.get(name + '.' + child, local.get(child))

        for tag, (kind, repeated) in left.items():
            if tag >= 50000:
                continue
            if tag not in right:
                raise ValueError(f'{name}.{tag} missing in {ref}')
            other, many = right[tag]
            if repeated != many or shape(kind, lookup) != shape(other, remote.get):
                raise ValueError(f'{name}.{tag} does not match {ref}.{tag}')
            # A varint carrying a negative obstacle ID is not interchangeable with uint32.
            if kind.startswith('map<') and kind.split(',')[0].strip() != other.split(',')[0].strip():
                raise ValueError(f'Unexpected map key type for {name}.{tag}')
            checked += 1
            if value_type(other) in remote:
                child = value_type(kind)
                scoped = name + '.' + child
                pending.append((scoped if scoped in local else child, value_type(other)))
            elif value_type(kind) != value_type(other) and (
                name, tag, value_type(kind), value_type(other)
            ) not in {
                ('WorldWatcherInfo', 2, 'uint32', 'LGBAAILOFOG'),
                ('ObstacleInfo', 4, 'ShapeType', 'POFFMIJFHNB'),
            }:
                raise ValueError(f'Unexpected scalar type for {name}.{tag}: {kind} vs {other}')
    return checked


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--client', help='Optional path to the matching YuanShen.exe (read only)')
    args = parser.parse_args()
    verify_checkouts()
    raw = (REFS / 'genshin-protocol/7.2.0/OSRELWin7.2.0.proto').read_text(encoding='utf8')
    bindings = bind(active_profile(), raw, BINDINGS)
    directory = BUILD / 'generated/client-protocol/proto'
    if not directory.is_dir():
        raise SystemExit('Run the 7.2 prepareClientProtocol task first')
    local = {}
    for path in directory.glob('*.proto'):
        local.update(messages(path.read_text(encoding='utf-8-sig')))
    for prefix in ('Pathfinding', 'ToTheMoon'):
        # The two handlers enforce an empty payload and share a single response definition.
        local[prefix + 'PingReq'] = ''
        local[prefix + 'PingRsp'] = local['NavigationPingRsp']
    omitted = {}
    print(json.dumps({
        'commands': len(bindings),
        'bound_fields': check_layouts(bindings, local, messages(raw), omitted),
        'verified_enums': verify_enums((directory / 'ShapeType.proto').read_text(encoding='utf-8-sig'), raw),
        'unmodeled_fields': dict(sorted(omitted.items())),
        'cn_getters': verify_getters(args.client) if args.client else None,
    }, indent=2))


if __name__ == '__main__':
    main()
