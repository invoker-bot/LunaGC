import unittest

from audit_client_72 import ROOT, active_profile, opcodes
from audit_client_72_parity import (
    compare_surface, compiled_profile, getter_commands, profile_errors, references_in, request_routes, review,
    source_inventory,
)


class ClientParityTest(unittest.TestCase):
    BUILD = 'public static final java.lang.String VERSION = "7.2.0";\n'
    BINDINGS = ('public static final int NONE = 0;\n'
                'public static final int LegacyReq = -1;\n'
                'public static final int NewReq = 5;\n')

    def test_compiled_profile_only_counts_enabled_constants(self):
        self.assertEqual({'NewReq': 5}, compiled_profile(self.BUILD + self.BINDINGS))

    def test_compiled_profile_rejects_a_wrong_or_missing_build_version(self):
        for header in ('', self.BUILD.replace('7.2.0', '7.1.0')):
            with self.assertRaises(ValueError):
                compiled_profile(header + self.BINDINGS)

    def test_compiled_profile_rejects_missing_or_repeated_constants(self):
        for body in ('', self.BINDINGS * 2):
            with self.assertRaises(ValueError):
                compiled_profile(self.BUILD + body)

    def test_compiled_profile_detects_renumbered_missing_and_extra_commands(self):
        base, target = {'NewReq': -2}, {'NewReq': 5}
        self.assertFalse(profile_errors(base, target, compiled=target))
        for build in ({}, {'NewReq': 6}, {'NewReq': 5, 'LegacyReq': 7}):
            self.assertTrue(profile_errors(base, target, compiled=build))

    def test_only_executable_references_count(self):
        source = '''
            // @Opcodes(PacketOpcodes.ObsoleteReq)
            /* new BasePacket(PacketOpcodes.OldRsp) */
            String sample = "PacketOpcodes.DebugOnly";
            @Opcodes(value = PacketOpcodes.ClaimReq)
            class HandlerClaimReq extends PacketHandler {
                void handle() { send(new BasePacket(PacketOpcodes.ClaimRsp)); }
            }
        '''
        self.assertEqual(({'ClaimReq', 'ClaimRsp'}, {'ClaimReq'}), references_in(source))

    def test_names_must_survive_renumbering_even_if_the_counts_match(self):
        result = compare_surface(
            {'FirstReq': 3, 'SecondRsp': 4, 'Unused': 5, 'Future': -6},
            {'FirstReq': 7, 'Future': 4}, {'FirstReq', 'SecondRsp', 'Future'}, {'FirstReq'})
        self.assertEqual(['SecondRsp'], result['missing'])
        self.assertEqual([], result['missing_handlers'])
        self.assertEqual(2, result['baseline'])
        self.assertEqual(1, result['covered'])

    def test_an_annotated_response_packet_is_not_a_handler(self):
        source = '@Opcodes(PacketOpcodes.AnswerRsp) class Answer extends BasePacket {}'
        self.assertEqual(({'AnswerRsp'}, set()), references_in(source))

    def test_an_outbound_or_logging_reference_cannot_replace_a_request_handler(self):
        enabled = {'ClaimReq': 10, 'ClaimRsp': 20}
        routes = request_routes(enabled, set(enabled), {'ClaimRsp'})
        self.assertEqual(['ClaimReq'], routes['missing_handlers'])

    def test_a_referenced_reply_is_required_even_if_the_old_profile_disabled_it(self):
        req, rsp = 'AvatarChangeElementTypeReq', 'AvatarChangeElementTypeRsp'
        used = {req, rsp}
        for target in ({req: 9279}, {req: 9279, rsp: -86}):
            self.assertEqual([rsp], request_routes(target, used, {req})['missing_replies'])
        routes = request_routes({req: 9279, rsp: 27121}, used, {req})
        self.assertEqual([], routes['missing_replies'])
        self.assertEqual(1, routes['same_name_pairs'])

    def test_a_notification_reply_does_not_require_a_fictitious_rsp(self):
        enabled = {'GetRegionSearchReq': 1, 'RegionSearchNotify': 2}
        routes = request_routes(enabled, set(enabled), {'GetRegionSearchReq'})
        self.assertEqual([], routes['missing_handlers'])
        self.assertEqual([], routes['missing_replies'])
        self.assertEqual(['GetRegionSearchReq'], routes['without_same_name_reply'])

    def test_bad_bindings_fail_before_a_live_session(self):
        base = {'A': 1, 'B': 2, 'C': 3}
        self.assertFalse(profile_errors(base, {'A': 22, 'B': 21}))
        for bad in ({'A': 1, 'B': 1}, {'A': 0}, {'B': 32768}, {'Unknown': 12}):
            self.assertTrue(profile_errors(base, bad))
        self.assertTrue(profile_errors(base, {'A': 21}, {22}))
        self.assertTrue(profile_errors(base, {'A': 21}, {21}, {22}))

    def test_entity_report_keeps_its_provisional_name_and_cannot_be_silently_renumbered(self):
        name = 'EntityAiKillSelfNotify'
        rows = {name: 9194}
        self.assertEqual(rows, review({'missing': []}, rows, {name})['provisional'])
        self.assertTrue(profile_errors({name: -150}, {name: 9195}))

    def test_a_replacement_needs_a_real_handler_and_both_directions(self):
        old = 'GetAllUnlockProfileDataReq'
        current = 'GetProfilePictureDataReq'
        reply = 'GetProfilePictureDataRsp'
        active = {current: 21907, reply: 27386}
        base = {old: 4179}
        for target, handlers in ((active, {old}), ({current: 21907}, {old, current})):
            result = compare_surface(base, target, {old}, handlers)
            self.assertEqual([old], review(result, target, handlers)['unexpected_missing'])
        result = compare_surface(base, active, {old}, {old, current})
        self.assertFalse(review(result, active, {old, current})['unexpected_missing'])

    def test_getter_scan_respects_section_boundaries_and_return_instruction(self):
        sample = bytes.fromhex("66b80100c3 66b80200c3 66b8030090 66b80400c3")
        self.assertEqual({2}, getter_commands(sample, 5, 15))

    def test_game_profile_reports_all_baseline_exceptions(self):
        used, handlers = source_inventory(ROOT)
        base, target = opcodes(ROOT), active_profile()
        self.assertFalse(profile_errors(base, target))
        self.assertFalse(target.keys() - used, "Unreferenced profile commands can indicate a wrong sender")
        routes = request_routes(target, used, handlers)
        self.assertFalse(routes['missing_handlers'])
        self.assertFalse(routes['missing_replies'])
        self.assertNotIn('AvatarChangeElementTypeReq', routes['without_same_name_reply'])
        result = compare_surface(base, target, used, handlers)
        checked = review(result, target, handlers)
        self.assertFalse(checked['unexpected_missing'], checked)
        self.assertEqual({'SelectAsterMidDifficultyReq', 'SelectAsterMidDifficultyRsp'},
                         set(checked['unconfirmed']))
        self.assertFalse(checked['unexpectedly_enabled'])
        for disabled in ('WindSeedType1Notify', 'BeginCameraSceneLookNotify'):
            self.assertNotIn(disabled, target)
        self.assertNotIn('GetFriendShowAvatarInfoRsp', handlers)
        self.assertIn('MusicGameBookSettleReq', handlers)
        self.assertIn('AvatarChangeElementTypeReq', handlers)


if __name__ == '__main__':
    unittest.main()
