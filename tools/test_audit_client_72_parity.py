import unittest

from audit_client_72 import ROOT, active_profile, opcodes
from audit_client_72_parity import (
    compare_surface, getter_commands, profile_errors, references_in, review, source_inventory,
)


class ClientParityTest(unittest.TestCase):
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

    def test_bad_bindings_fail_before_a_live_session(self):
        base = {'A': 1, 'B': 2, 'C': 3}
        self.assertFalse(profile_errors(base, {'A': 22, 'B': 21}))
        for bad in ({'A': 1, 'B': 1}, {'A': 0}, {'B': 32768}, {'Unknown': 12}):
            self.assertTrue(profile_errors(base, bad))
        self.assertTrue(profile_errors(base, {'A': 21}, {22}))
        self.assertTrue(profile_errors(base, {'A': 21}, {21}, {22}))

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
