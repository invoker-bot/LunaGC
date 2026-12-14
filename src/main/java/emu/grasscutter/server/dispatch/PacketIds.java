package emu.grasscutter.server.dispatch;

/* Packet IDs for the dispatch server. */
public interface PacketIds {
    int LoginNotify = 1;
    int TokenValidateReq = 2;
    int TokenValidateRsp = 3;
    int GachaHistoryReq = 4;
    int GachaHistoryRsp = 5;
    // Keep the original 7.1 dispatch wire IDs across game profiles. The generated
    // placeholders for unsupported game commands change when mappings are added.
    int GmTalkReq = -157;
    int GmTalkRsp = 3904;
    int GetAccountReq = 6;
    int GetAccountRsp = 7;
    int GetPlayerFieldsReq = 8;
    int GetPlayerFieldsRsp = 9;
    int GetPlayerByAccountReq = 10;
    int GetPlayerByAccountRsp = 11;
    int ServerMessageNotify = 12;
    int AccountStorageReq = 13;
    int AccountStorageRsp = 14;
    int CredentialRevokeReq = 15;
    int CredentialRevokeRsp = 16;
}
