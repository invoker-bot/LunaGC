# 冒险之证第一章默认开启与即时刷新

## 现场原因

玩家冒险等阶为 11，手册总开关 1100 已为 1。第一章 10001 的资源要求等级为 1，额外引用 `OPEN_ADVENTURE_MANUAL_CITY_MENGDE`（1101）。该开关在实际加载资源中为 `defaultState=true`、`allowClientOpen=true`，且无前置条件；玩家存档没有显式记录 1101。

旧手册判断仅查玩家存档，把缺失值直接视为 0，因此在线状态只判定第二、三章（10002、10003）可用，第一章及其四个目标没有下发。这与截图中第一章带锁、第二三章无锁的表现一致。通用开关策略刻意不自动写入客户端开关，而手册没有读取该开关的资源默认值，造成两者不一致。

现场通过只读 JVM 管理代理核对加载后的资源、玩家开关和章节资格，没有修改开关或领奖记录。证据为 `debug/investigation-unlock-live-before.json`。

## 修改

- 手册判定优先采用玩家显式值；缺失时，只接受资源中明确默认开启且没有剩余前置条件的开关。
- 第一章可按资源正常开放；显式关闭、未开放手册入口、等级不足、未知条件、非默认或缺失资源仍保持关闭。
- 不伪造客户端开关请求、不批量解锁其他系统、不改协议编号。
- 手册总开关、城市开关及备战开关变化后立即刷新章节和目标；冒险等级变化后刷新达到等级的章节。
- 保留原有累计进度及领奖记录；已有可核实的区域、传送点等探索状态通过现有快照逻辑补算。没有记录的历史累计事件不会凭空补齐。

## 测试证据

先增加原始资源与真实通知入口的回归测试，再修改生产代码。第一批 12 项中 7 项失败，随后单独增加的等级变化回归也失败，均为章节漏发或缺少即时通知；其余为行为保持检查。修复后新增 **13 项**全部通过。

相关门禁覆盖章节/目标协议、进度与持久化、目标及整章奖励、宝箱、副本、功能开启策略、合成/加工/天赋事件与玩家事务锁，共 **12 套、254 项通过，0 失败、0 错误、0 跳过**。

扩大回归时，两处旧测试的 save-only Datastore 代理无法提供当前条件存档接口所需的 Mapper：`CompoundHandbookTest` 12 项、`InvestigationChapterRewardTest` 1 项失败。用修复前的部署 JAR（上一提交 47ca1c11）独立运行这两套测试，得到相同的 13 项失败。两处夹具已改用现有 `GuardedPlayerTestStore`；加工测试同时使用 `ObservedItemTestWrites` 保留原同步存档故障注入和确认顺序，所有原断言保留。测试只使用随机命名的独立 MongoDB。

证据保存在 Git 忽略目录 `debug/`：

- `investigation-unlock-red-results/`、`investigation-level-red-results/`。
- `investigation-fixture-baseline-retry-results/`（修复前部署产物对照）。
- `investigation-unlock-green-summary.json`、`investigation-unlock-green-results/`。

## 部署与验证范围

通过测试后执行 `task serve`，从源码和内置资源重建 Docker Compose 服务，保留 MongoDB 与服务状态卷。部署日志为 `debug/investigation-unlock-compose-deploy.log`。

- 实际运行镜像：`sha256:66ddb7b8f950f37e9b4ea9036c1c94d8ee7f6fb671a9c96e531e751bdfd8a019`。
- 实际运行 JAR SHA-256：`5babcdb4796a286a06b9fa6de73c5deff742fa175536ff4217a9620ee3a0e3b0`。
- 将测试运行 classpath 中的本地生产类全部替换为容器复制的实际 JAR，同一门禁再次 **12 套、254 项全部通过**；运行后校验容器 JAR 未被替换。
- 两个 Compose 服务健康，MongoDB 容器与原持久化挂载保留，重启策略仍为 `unless-stopped`。GM 返回 200，启动日志无 ERROR 匹配，无死锁，tick 持续增长。
- 在线角色仍为等级 11，开关 1101 仍未写入存档，但可用章节已从 `[10002,10003]` 恢复为 `[10001,10002,10003]`。第一章区域/传送点/神像目标补算为 1/3/1，既有目标 60005、60010、60016 的已领奖记录保持不变。未记录的宝箱累计没有虚构补发。
- 最终记录为 `debug/investigation-unlock-artifact-summary.json`、`debug/investigation-unlock-live-after.json`、`debug/investigation-unlock-runtime-accepted.json`。

相关测试日志仍含部分旧模拟存档夹具引起的异步 Mapper 错误；这些测试仅用于其业务行为断言，不作为实际数据库存档成功的证据。此次涉及的条件写入验证使用独立 MongoDB，部署启动日志及在线角色状态另行核对。

自动化和服务端数据核验不等同于原生游戏界面验收；用户重新打开冒险之证后可确认第一章显示。本次只作本地 Git 提交，不推送远程。
