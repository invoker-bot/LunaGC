# 7.2 协议说明

[固定参考子模块与版本差异](../../../docs/client-7.2-references.md)列出了源码、命令号和场景资源的核对方式。运行服务无需下载这些参考仓库。

[按 7.1 功能核对 7.2](../../../docs/client-7.2-parity.md)列出了处理器覆盖、协议差异和未确认的命令。运行 `python tools/audit_client_72_parity.py` 可以从当前源码重新计算覆盖范围。

`task serve` 从仓库根目录的 `compose.yaml` 构建并启动 `lunagc`，默认使用 7.2.0 协议。HTTP 使用 `8088`，游戏使用 `22101/udp`，本机 GM 入口为 `http://localhost/gm`。

如需切回 7.1.0，在 `.env` 中设置 `LUNAGC_CLIENT_PROTOCOL=7.1.0` 后重跑 `task serve`。两个版本共用 `lunagc` 的 MongoDB 和服务状态卷，每次只运行一个版本。

GitHub Actions 分别运行 7.2.0 和 7.1.0 回归。推送和拉取请求运行精选用例，手动触发工作流运行全量回归。两版都运行 Dispatch 冒烟测试，7.2.0 还会运行 KCP 进场测试。只有默认分支推送且两版都通过时，才会把已校验版本和协议编号的 `LunaGC-7.2.0.jar` 发布到 [latest](https://github.com/invoker-bot/LunaGC/releases/latest)。7.1.0 只用于兼容性回归。

Gradle、`task build:jar` 和 Docker 默认构建 7.2.0。下面两条命令任选一条，都会在仓库根目录生成 `LunaGC-7.2.0.jar`。7.2 的生成源码和测试结果位于 `build/client-7.2.0/`。

```sh
./gradlew -PskipHandbook=1 jar
task build:jar
```

当前映射覆盖登录、场景、队伍、角色培养、装备、战斗、背包、合成、家园、多人和部分活动。进场沿用 `EnterSceneReady`、`SceneInitFinish`、`EnterSceneDone`、`PostEnterScene` 的处理顺序。包号和字段号以固定的公开协议快照为参考，未确认字段保留在兼容编号。 [AstaPS 协议快照](https://github.com/MeChen618/AstaPS/tree/3d77593b41f752f458fb7250e2f88609984ec793/src/main/proto) · [字段缺口记录](https://github.com/MeChen618/AstaPS/blob/3d77593b41f752f458fb7250e2f88609984ec793/docs/protocol-7.2-gaps.md)

下列命令使用 `LUNAGC_TEST_MONGO_URI` 指定的独立测试数据库和当前资源，启动本机服务，通过 KCP 登录，核对首登角色、装备和场景握手。

```sh
./gradlew -PskipHandbook=1 clientSceneSmokeTest
```

在[隔离测试数据库](../../../docs/client-7.2-parity.md)上显式选择 7.1.0 运行兼容性回归。此参数只对本次 Gradle 调用生效。

```sh
./gradlew '-PclientProtocol=7.1.0' -PskipHandbook=1 test serverSmokeTest
```

当前使用 `resources` 的 `dac2a9d43`。后续合入资源要保留 [20 个普通秘境的区块修复](../../../docs/DUNGEON_CHALLENGE_ENTRY_2026-10-16.md#资源区块修复)。真实 7.2 客户端的进场、画面和操作要单独验证。
