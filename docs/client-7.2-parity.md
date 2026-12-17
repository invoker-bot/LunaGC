# 以 7.1 为基线核对 7.2

以 7.1 中实际引用的命令和已有业务规则为回归范围，保留 7.2 已验证的进场顺序、角色实体、任务条件、背包容量和重连逻辑。7.1 里未实现的玩法、仅有枚举值的命令和未完成的资源脚本不计入已支持功能。两种协议分别构建，共用业务逻辑。日常运行只更新一个 `lunagc` 服务。

## 命令范围

从[进场回归](client-7.2-rejoin.md)的 296 个命令扩至 722 个。按当前源码中引用、且在 7.1 具有正编号的名称统计，共 649 个，其中 639 个在 7.2 直接同名绑定。226 个处理器名称中有 224 个同名，另两个分别是个人资料和星陨难度选择。7.2 专有的消息也计入 722，两个统计的分母不同。

另按 7.2 启用的 `Req` 名称核对，228 个请求均有处理器引用，219 个有同名 `Rsp`。剩下 9 个中，区域搜索、家园组件、家具计数、作品列表和私聊沿用通知，动画哈希、实体强制同步、体力步进和圣遗物星标沿用 7.1 的空处理器。注册处理器只能证明有入口。检查工具会拦截没有处理器的请求，以及 Java 已引用却未在 7.2 启用的同名回复，即使该回复在 7.1 中为负编号。

| 7.1 名称 | 7.2 处理 |
| --- | --- |
| `GetAllUnlockProfileDataReq/Rsp` | `GetProfilePictureDataReq/Rsp`，21907 → 27386，复用头像解锁数据 |
| `AsterLittleInfoNotify`、`AsterMidInfoNotify`、`AsterMidCampInfoNotify` | `ActivityInfoNotify` 3191 的字段 13 中，`ActivityInfo` 字段 1143 承载活动详情。早期阶段用字段 1，中期用字段 2，中期营地列表用其字段 2。同步单个阶段要保留其他阶段，排除过期档期 |
| `WorldOwnerBlossomScheduleInfoNotify` | 仅日志过滤器引用 |
| `BeginCameraSceneLookNotify` | 无调用方，旧构造器没有载荷 |
| `WindSeedType1Notify` | 7.2 不启用客户端脚本下发 |
| `SelectAsterMidDifficultyReq/Rsp` | 7.1 保留。7.2 尚未找到可核实的请求和回复，未注册。活动快照可同步，不能据此认定难度选择可用 |

本轮的命令核对工具将最后一对列入 `unconfirmed`，将 `AvatarChangeElementTypeRsp` 列入 `provisional`。前者没有可用编号，后者按静态证据启用但未实测。已有进场阶段的推定和未建模字段见[原始记录](client-7.2-rejoin.md)，没有计入本轮新增的推定项。

## 核对依据

[固定参考版本](client-7.2-references.md)包括三份同源服务端、OSREL 7.2 协议和资源。三份同源实现可能共用错误。国服客户端与[进场核对](client-7.2-rejoin.md)中的 SHA-256 一致。通过 REA 复核 PE 节表和构建标识，再按相对映像基址的地址检查本机收发逻辑。下表保留复核线索，不包含客户端代码、存档或登录信息。

| 入口 | 核对与约束 |
| --- | --- |
| 令牌和版本 | 24604 请求字段 1300，27808 回复字段 1745。回复在 LunaGC 参考中名为 `_client_version`，另两份同号同型但名称混淆。在 KCP 测试核对来回值 |
| 小道具 | `AllWidgetDataNotify` 1743 和 `WidgetGadgetAllDataNotify` 6583 分别发送道具数据和场景装置，避免把空装置列表发成第二份道具快照 |
| 重复编号 | OSREL 有重复编号。当前用到的 1017 按发送端 `0x1121e380` 与编号读取函数 `0xa75bee0` 指向的同一类，选取 `HDPGCNCMACO`。其他未复核的歧义由检查工具报错 |
| 战斗与技能 | 外层命令和内层字节串分别核对。分发点 `0x14c936b0`。类型 16 的写入点 `0x123546a0` 使用字段 4、5、9，类型 22 的布尔值从 7.1 的 1 移到 7.2 的 6。未知字段仅转发，不触发材料销毁或掉落。类型 25 的特殊能量在 5，类型 107 在 5、6、12、13，类型 136 的角色在 12 |
| 旅行者与神像 | 9279 区域字段 7、场景字段 10。按与传送点解锁 20494 → 6339 相邻的注册顺序和接收分支，**推定** 27121 结果字段 8。尚无实机应答佐证。场景不符、队伍索引无效或缺失角色时拒绝，不创建替补角色 |
| 百货奇货 | `0x133b2910` 调用 `0xed70710` 发送 9914，`0xed732f0` 处理 29329。两端均取活动类型 1205、详情分支 14。交付状态写入详情字段 1，重连后继续可见。领奖为 23930 → 28712 |
| 未归的熄星 | 活动接收注册点 `0xed59db0`。仅按三个无符号整数和一个结果码筛出的 28712 已归属百货奇货，5599 与 20834 的三个字段可追到 `ActivityInfo` 的 1131 → 11 → 15，即 `GamblingChessVoteRecord` 的投票数、阵营、对局。星陨在 1143，不能复用这组编号 |
| 本地商店 | 7780 → 27370。按 `0xc68db70`、`0x8983950`、`0x11216520` 和写入点 `0xca39f40` 区分商品字段 4、11、9、2。只接受已支持的单一商品，拒绝模糊组合，未接入实际支付 |
| 千音雅集 | 开始 21030 → 24922，结算 9855 → 21579。写入点 `0x91f74c0` 的分数、完成度、曲谱、玩家分别是 2、7、14、9。结束类型 1218，全连 1290，判定数组 1468。接收点 `0x906bd10` 读取新纪录 6、奖励 11 |
| 存档兼容 | 保留 7.1 装备弹药记录，区分存储数据和网络字段。旧章节缺失子任务时按原任务条件补查。不会用任务补查跳过前置条件、距离校验或重发已领的奖励 |

字段号与编码类型仅能排除部分错误。相同编码的字段仍可能有不同业务含义。未确定的商品货币标量使用已验证的物品成本列表，缺少可核对来源的可选数据保持未设置。不能用编号读取函数或单次登录证明每个页面可用。

## 复核步骤

日常可以先运行 `task protocol:check`。它只需要 Python、Git 和已初始化的固定参考仓库，会运行审计工具的单元测试和命令覆盖检查，不启动游戏、数据库或服务。可用 `task protocol:check -- --client "C:/path/to/YuanShen.exe"` 增加本机编号核对，或用 `task protocol:check -- --strict` 检查已知疑点。下列完整回归还覆盖存档、进场和实际收发字段。

1. 按[参考仓库说明](client-7.2-references.md)初始化固定版本，准备与项目一致的 `resources`。配置 `LUNAGC_TEST_MONGO_URI` 和 `LUNAGC_TEST_MONGO_SECONDARY_URI` 指向隔离的测试 MongoDB，避免测试连接现有游戏存档。若环境中另设 `LUNAGC_MONGO_URI`，先移除或改到测试实例。
2. 在仓库根目录执行下面的命令。客户端路径仅用于只读核对，可省略整个 `--client` 参数。字段检查读取同一次 7.2 构建产生的 KCP 报告。
3. 运行 `python tools/audit_client_72_parity.py --strict` 可将已列出的未确定和推定项也视作失败。保留上述疑点时，严格模式预期返回 1。普通模式仍会拦截新增遗漏、未审核的启用项、无效编号和冲突。

```powershell
.\gradlew.bat '-PskipHandbook=1' test serverSmokeTest
.\gradlew.bat '-PclientProtocol=7.2.0' '-PskipHandbook=1' test serverSmokeTest clientSceneSmokeTest
python -m unittest discover -s tools -p 'test_audit_client_72*.py'
python tools/audit_client_72.py
python tools/audit_client_72_wire.py
python tools/audit_client_72_rejoin.py --client "$env:LOCALAPPDATA/hoyo/hk4e/versions/current/YuanShen.exe"
python tools/audit_client_72_parity.py --client "$env:LOCALAPPDATA/hoyo/hk4e/versions/current/YuanShen.exe"
```

## 后续版本

- 先固定上一版已验证的基线和新版参考提交，分别记录新增、删除、改名、合并和未启用的路由。核对具体构建后再更新客户端摘要和节区范围。
- 先写回归测试，覆盖处理器分发、回包字段、失败返回、重复请求与重连。检查字段类型、单值或列表、嵌套消息、内层字节串、枚举值和跨版本存档。保留旧协议的测试。
- 两版构建和隔离测试通过后，核对目标账号存档备份。在项目根目录执行 `task serve` 更新现有 Compose，检查健康、启动日志、镜像和持久化卷。再通过隐藏的 Anode 会话以真实客户端核实登录、进场、移动、跳跃和背包。每项操作单独用画面或服务端状态佐证，标明未走到的功能。
