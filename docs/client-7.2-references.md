# 7.2 客户端兼容性对照

## 使用方式

`references/` 只用于核对源码、字段和资源 ID。Git 链接固定到下表的提交，各项设置了 `update = none`。普通递归拉取会跳过它们。Gradle、运行镜像和 CI 仍只使用本仓库的源码与 `resources/`。在已有运行资源的工作区显式拉取后，可以离线重复核对。

```sh
git submodule update --init --checkout --depth 1 -- references
python tools/audit_client_72.py
```

资源参考仓库较大。只需要对照服务端源码时，可以在最后一个参数处改用 `references/LunaGC references/AstaPS references/Grasscutter`。脚本需要五项全部就绪，工作树干净且与索引中的提交一致。它只读本地文件，不运行参考项目的构建脚本。保持 `debug/` 和 `task refs:sync` 的探索性检出独立。

| 固定参考 | 核对内容 | 适用边界 |
| --- | --- | --- |
| [capyb2222/LunaGC_7.2.0 · 6db5c8c](https://github.com/capyb2222/LunaGC_7.2.0/tree/6db5c8c8a43da63bf00ae8b6c34ed941363ed21a) | 同源服务端的场景边界、队伍、传送及消息定义 | 7.2.0 分支，保留本服现有存档和任务策略 |
| [capyb2222/genshin-protocol · 5f8aab0](https://github.com/capyb2222/genshin-protocol/tree/5f8aab00bfefac3c174157e691928fd39f47368e/7.2.0) | OSRELWin7.2.0 命令号和字段类型 | 名称混淆，客户端版本和平台范围见文件头 |
| [MeChen618/AstaPS · 3d77593](https://github.com/MeChen618/AstaPS/tree/3d77593b41f752f458fb7250e2f88609984ec793) | 已有 7.2 协议映射的来源、场景标签、属性和已知缺口 | GPL-3.0，包含兼容占位字段 |
| [propanisen/Grasscutter · v7.2.0-30](https://github.com/propanisen/Grasscutter/tree/be09ec6853cd551ca70f0f4a1acf8b57ee517ebe) | 剧情进度与场景初始化的交互 | GPL-3.0，与 AstaPS 有大量共用实现，不能算两次独立实测 |
| [MeChen618/AstaPS-Resource · f2800e3](https://github.com/MeChen618/AstaPS-Resource/tree/f2800e32599f32cde76ae0b4b93ea30b75651e59) | [7.2 增量](https://github.com/MeChen618/AstaPS-Resource/blob/f2800e32599f32cde76ae0b4b93ea30b75651e59/docs/runtime-7.2-update.md)、角色表、场景点位和边界 | 保留 7.2 数据，后续的 228a5c3 已经含有 7.3 配置 |

前两项的固定版本没有顶层授权文件，仅作为公共接口资料核对。其他仓库的授权范围以各自声明为准。此处只保存 Git 链接。更新时先检查提交、目标客户端版本和差异，再更新对应链接，避免直接跟随远端分支。

## 7.1 到 7.2 的差异

以 LunaGC `72729342` 和资源 `dac2a9d43` 为基线。下列统计描述该基线，当前工作树的数值由脚本重新计算。

- **命令号**。基线启用 86 项，全部不同于 7.1 的同名编号，全部能在 OSRELWin7.2.0 中找到。同名同号的分别有 85 项（LunaGC）和 83 项（AstaPS、Grasscutter）。例如 27330 的本地名是 `AvatarSelectionDataNotify`，AstaPS 称为 `CraftingAvatarDataNotify`。未启用的消息中另有 1,265 项在三套服务端同名同号且出现在 OSREL 中。这个交集适合排查缺包，不能据此批量打开旧处理器。
- **进场快照**。`SceneDataNotify` 从 29381 改为 3377。7.2 的场景 ID 在字段 7，字段 3 是长度编码的边界子消息，场景标签在 11。基线的手写编码仍把 ID 作为整数写到 3，客户端按新定义会读到场景 0。进场、世界列表和场景快照都需要使用目标场景的标签，避免后一个空列表清掉前面的状态。
- **地图和边界**。世界区域列表（字段 693）沿用 `WorldAreaConfigData.areaID1`。场景边界子消息的字段 10 则来自 `LimitRegionExcelConfigData`，按场景和类型筛选，再按顺序和 ID 排序。两份资源对场景 3 的五个边界编号一致。公开实现对边界和开放状态 47、48 的处理有分歧，应通过实机观察判断，不能用解锁全部任务或神像来验证。
- **运行资源**。角色表由本地 167 个 ID 对应到参考中的 169 个，后者多出 10000136 和 10000137。大世界点位分别为 1,707 和 1,819 个，其中本地独有 34 个，参考独有 146 个。参考仓库所说的 99 个新增点位是相对它自己的基线。直接覆盖会丢失本地点位，合并还需复核[已有的秘境区块修复](DUNGEON_CHALLENGE_ENTRY_2026-10-16.md)。

## 字段差异与处理方式

在 `17950ba4` 上，`scene-fields.properties` 的 407 项映射涉及 125 个消息，其中 32 项仍使用 50000 以上的兼容编号。脚本只统计明确列入这个文件的覆盖项。排除任一方编号达到 20000 的项后，有 354 项可对照 7.1 基础声明，全部改号。三个参考服务端各有 360 项同名可比字段。AstaPS 和剧情分支均与本地一致，同源 LunaGC 有以下五处分歧。

| 字段 | 本地、AstaPS、剧情分支 | 同源 LunaGC |
| --- | ---: | ---: |
| `GetScenePointRsp.unhide_point_list` | 9 | 14 |
| `MapLayerInfo._unlock_map_layer_group_list` | 1 | 7 |
| `MapLayerInfo._unlock_map_layer_list` | 7 | 1 |
| `PlayerEnterSceneNotify._dungeon_difficulty_type` | 941 | 5 |
| `PlayerEnterSceneNotify.prev_scene_id` | 5 | 941 |

这些字段有相同或相近的编码类型，单凭字段类型和同源项目数量无法确认具体含义。暂不改号。应分别测试点位隐藏与重新显示、地图楼层和楼层组、跨场景传送与秘境难度。

已核对的嵌套消息也需要更新。世界位置通知 486 的外层玩家列表在字段 4，内层场景 ID 和玩家位置从 4、10 改为 3、13。角色资料和场景角色中的模型配置仍位于 26、21，原先构造消息时没有赋值。本地 167 个角色配置都有五个资源哈希，其中 93 个本地模型路径哈希超过有符号 64 位上限，需保留无符号数的原始位。场景加载时还要检查委托开放状态 4510，避免新角色在出生点因远处的怪物死亡获得进度。

## 验证边界

脚本比对 ID 和同名声明，不判断消息体、业务含义和画面。实际编码由 `AvatarSceneProtocolTest` 与独立 MongoDB 上的 `clientSceneSmokeTest` 核对。真实客户端还需分别确认角色显示、移动、跳跃和背包打开。
