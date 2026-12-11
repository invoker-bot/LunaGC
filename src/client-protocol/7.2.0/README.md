# 7.2 协议预览

默认构建和 `task serve` 对应 7.1.0。7.2.0 通过独立构建参数启用，生成的 Java 源码和测试结果写入 `build/client-7.2.0/`。

```sh
./gradlew -PclientProtocol=7.2.0 -PskipHandbook=1 jar
```

产物为 `LunaGC-7.2.0.jar`。Docker 构建可传入 `--build-arg CLIENT_PROTOCOL=7.2.0`。运行预览时使用单独的 Compose 项目、端口和 MongoDB 数据卷。通过 `COMPOSE_PROJECT_NAME` 和 `COMPOSE_FILE` 可将 `task serve` 指向预览环境。

当前映射覆盖令牌、心跳、登录请求与应答、玩家与背包快照、队伍和场景实体。进场沿用 `EnterSceneReady`、`SceneInitFinish`、`EnterSceneDone`、`PostEnterScene` 的处理顺序。包号和字段号以固定的公开协议快照为参考，未确认字段保留在兼容编号。 [AstaPS 协议快照](https://github.com/MeChen618/AstaPS/tree/3d77593b41f752f458fb7250e2f88609984ec793/src/main/proto) · [字段缺口记录](https://github.com/MeChen618/AstaPS/blob/3d77593b41f752f458fb7250e2f88609984ec793/docs/protocol-7.2-gaps.md)

本机预览使用 HTTP `18072` 和 UDP `22172`。Compose 将它们映射到容器内的 `8088/tcp` 和 `22101/udp`，通过 `LUNAGC_PUBLIC_HTTP_PORT` 和 `LUNAGC_PUBLIC_GAME_PORT` 向客户端公布映射后的端口。

下列命令使用 `LUNAGC_TEST_MONGO_URI` 指定的独立测试数据库和当前资源，启动本机服务，通过 KCP 登录，核对首登角色、装备和场景握手。

```sh
./gradlew -PclientProtocol=7.2.0 -PskipHandbook=1 clientSceneSmokeTest
```

预览继续使用 `resources` 的 `dac2a9d43`。后续合入资源要保留 [20 个普通秘境的区块修复](../../../docs/DUNGEON_CHALLENGE_ENTRY_2026-10-16.md#资源区块修复)。真实 7.2 客户端的进场、画面和操作要单独验证。
