# 7.2 协议预览

默认构建和 `task serve` 对应 7.1.0。7.2.0 通过独立构建参数启用，生成的 Java 源码和测试结果写入 `build/client-7.2.0/`。

```sh
./gradlew -PclientProtocol=7.2.0 -PskipHandbook=1 jar
```

产物为 `LunaGC-7.2.0.jar`。Docker 构建可传入 `--build-arg CLIENT_PROTOCOL=7.2.0`。运行预览时使用单独的 Compose 项目、端口和 MongoDB 数据卷。通过 `COMPOSE_PROJECT_NAME` 和 `COMPOSE_FILE` 可将 `task serve` 指向预览环境。

当前映射覆盖令牌请求及应答、心跳请求及应答、登录请求及应答，以及初始玩家数据和属性通知。登录请求沿用现有会话准入处理。包号和字段号以固定的上游协议快照为参考，保留本仓库的处理器和生成类接口。 [AstaPS 协议快照](https://github.com/MeChen618/AstaPS/tree/3d77593b41f752f458fb7250e2f88609984ec793/src/main/proto) · [字段缺口记录](https://github.com/MeChen618/AstaPS/blob/3d77593b41f752f458fb7250e2f88609984ec793/docs/protocol-7.2-gaps.md)

进世界还需核对场景包的字段值编码、进场请求与回包，以及角色和背包初始化。预览继续使用当前 `resources` 提交 `dac2a9d43` 作为回归资源。合入 7.2 资源前需保留 [20 个普通秘境的区块修复](../../../docs/DUNGEON_CHALLENGE_ENTRY_2026-10-16.md#资源区块修复)，并在真实 7.2 客户端校验完整登录和进场。
