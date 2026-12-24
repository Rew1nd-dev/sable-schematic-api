# Create: Aviate 0.1.0-beta 适配计划与执行记录

目标是复制能独立工作的结构。蓝图记录构造条件，不持久化约束句柄、运行时实体引用、线网缓存、旧 strand 或已计算的动力和张力。既不移动原件，也不把副本连回原件。不改变蓝图版本。

## 数据归属与阶段

| 批次 | 对象 | 方案与验收 |
|---|---|---|
| 0 | 环境 | 隔离 GameTest，验证实际加载的 Aviate、Sable、Simulated、Create 版本和可选依赖边界。 |
| 1 | VirtualCableSpools、VirtualHoseConnectors | 以真实支撑方块为锚，另存模块偏移、层级、状态、安装和玩家配置。允许模块位于方块 AABB 外；不复制整个 SavedData。验证平移、多层与缺失宿主。 |
| 2 | 机械线、柔性线、钢琴线、撑杆、普通/小线盘、挂钩、发动机供油和散热管路 | 独立保存端点和边。保留线材、Strung、Slack、两端 Seat，软管双方端口、方向与物品。先创建全部端点，再按端点整批恢复。验证多跳、跨体、多次粘贴、外连裁剪与无残留。 |
| 3 | cable_bearing、simulated_cable_bearing、WingSplits | 普通轴承迁移已有 ControlledContraption 的目标，不重复 assemble。模拟轴承记录子体、宿主锚点、plate、局部偏移，由 Aviate 重挂虚拟轴承。验证子体指向、副本隔离与运动实体。 |
| 4 | 机身结构、代理、Spacer、蒙皮、DashPanels 控制/仪表/座位 | 映射 Controller、AirframeProxyCells、SpacerConnections、CoveredSpacers 与配对颜色、CopycatSpacerCovers.Pos。迁移一对多目标、数据源、seat_anchor 及来源基准，防止二次位移。验证跨体及缺失目标。 |
| 5 | 喷漆、可选 RFE 挂载 | 按实际保存方块收集 Chunk Attachment / GunMounts.Data，通过原生接口放回。验证宿主归属、可选模组缺席和完整回归。 |

## 生命周期和约束

- 保存时用 BlueprintSaveSession 的 frame、blockRef、subLevelRef 建立局部引用。区分世界坐标、plot 存储坐标与局部偏移。复用 BlueprintRefTags；只有两端都属于蓝图才保留连接。
- 载入时 Mapper 先剥离 sidecar 接管的旧引用。onPlaceAfterBlockEntities 时所有子体已分配，先创建虚拟模块，再导入完整邻接表和轴承关联。restoreSchematicLinks 会替换列表，不可逐边调用。端点缺失时双方共同跳过。
- 普通 Contraption 由 Create 实体流程生成。onPlaceAfterBlocks 已在实体和世界更新之后，但仍早于 FINALIZE。同步与增量放置共用事件；增量放置须考虑跳过的宿主、材料及中途失败。
- 只恢复声明式关系。CablePower、WireTension、WireHold、WireStrut、Struts.Lock、VirtualSwivelBearing、VirtualMechanicalBearing 交由 Aviate 自身重建。发动机轴与螺旋桨、发动机控制段、涡桨主从依赖邻接；AirfoilTwin/Plan 使用相对值，频率保留原配置。
- 参考 AviateSchematics.collectParts/place、AssemblyMoves、SimulatedCableBearingRuntime.swivel 与 Photomancy 的 SwivelBearingBlueprintEvent。不能直接使用 Create 蓝图的单一平移量处理跨体关系。

## 当前运行方式

按 [开发依赖清单](../README.zh-CN.md#构建前置条件) 准备 `libs/`，执行 `./gradlew.bat runGameTestServer`。Aviate 与前置默认参加本地运行。日志在 `build/gametest/logs/latest.log`，无需额外参数。早期独立测试配置已移除。

测试统一放在 `src/test/java/dev/rew1nd/sableschematicapi/`：

- `compat/aviate/`：AviateGameTests、BearingMotionGameTests。
- `compat/create/`：CreateLinkGameTests、CreateMaterialGameTests。CreateLinkMapperTest 仍由 JUnit 运行。
- `gametest/BlueprintGameTestFixtures.java`：同步测试用 try-with-resources 管理实例。跨 tick 测试在结束或断言失败时关闭实例。涉及物理子体的用例应使用独立 batch。

## 执行记录

- 计划阶段：核对上述源码和两个放置器；工作区已有预制胶卷、物理管理器、版本变动，不纳入本次提交。Aviate 声明的 NeoForge、Sable、Offroad 下限高于仓库默认值，优先走独立测试配置。
- 阶段 0：最初使用独立测试配置启动，1/1 GameTest 通过。修复首次构建枚举嵌套 jar 时机，兼容 Sable 新旧 ticket 读取接口。后续统一到默认开发环境。
- 阶段 1：2/2 GameTest 通过。真实 Sable 单方块子体上的虚拟挂钩在 AABB 外，经 exportSelected、NBT 和同步放置后保留安装角度。使用原生 pasteSchematic；只保存宿主存在的模块。
- 阶段 2：4/4 GameTest 通过。跨体真实线盘、三体 Hose Hook 双端口级联、方向和外连清理通过。单份边记录端口/层级，按端点提交完整列表；其它材质走同一序列化路径，未对每种张力和供油行为作实机断言。
- 阶段 3：6/6 GameTest 通过。模拟轴承测试使用实际端点和构造出的子体关系，检查父锚点、AABB 外 plate、分割位置、未复制子体；普通轴承覆盖引用往返。未验证转动中的实体和长期物理驱动。Create ControllerRelative 保留相对值。
- 阶段 4：7/7 GameTest 通过。真实 plot 上构造机身、蒙皮和面板标签，验证跨体目标映射、外连删除与配对颜色不串位。未覆盖面板实际通电交互。
- 阶段 5：初次回归在 Sable 卸载序列化时空指针，取消测试副本固定远端坐标、改为测试区内放置后 9/9 GameTest 通过。真实喷漆像素独立；RFE 缺席，仅验证挂载配置清理，不声称已验证装有 RFE 的实际挂载。挂载只保留配置，弹药不复制。
- 补充回归：Sable 卸载异常再次出现，排除仅调整坐标即可解决的假设；测试改为 finally 清理子体。同一 tick 内连续清理/分配时曾出现 empty plot bounds，改为每例独立 batch 后连续两次 11/11 GameTest 通过。这是测试隔离，不是对 Sable 卸载问题的修复。验证叠放线盘分层、跳过宿主、直列发动机和散热器端口连续复制两次、原件隔离，以及原生 tick 后 swivel 的子体 ID。发动机入口按原生方式装配，测试检查端口拓扑，不测流量。
- 当时的默认版本（NeoForge 21.1.228、Sable 2.0.0、Aeronautics 1.3.0）离线 build 通过，41/41 JUnit 通过，发布 jar 未包含测试类或第三方 jar。发布包运行无需安装 Aviate。

## 轴承运动回归

两例都用原生 assembleNow 装配朝上的轴承和橡木楼梯转子，装配稳定后再接机械线（模拟轴承预先接线的夹具在通电前已失去连接）。通过 exportSelected、NBT 往返和 SableBlueprintPlacer 创建副本，不重装副本。固定底座、保留加载票；Aviate 在无人世界会跳过虚拟模块 tick，故使用 NeoForge FakePlayer，避免原版测试玩家登录触发 KubeJS 客户端同步。

- mechanicalMotion：跟踪副本的同一个 ControlledContraptionEntity，检查楼梯、锚点、位置和实体角度。曾复现轴承有 32 RPM、转子只转 9.6° 就停止更新：Create 6.0.10 的 Anchor 为整数数组，旧映射只识别 XYZ 复合标签，转子绕相距 2048 格的原件坐标运动。新导出保留原生数组格式，按宿主局部坐标保存并标记；放置时还原到目标 plot。未标记的旧数组不猜测原点，已受影响的蓝图应从原结构重新保存。
- simulatedMotion：从实际分离的子体读取姿态，用父体旋转的逆乘子体旋转，测量子体 X 轴绕父体 Y 轴的转角，同时检查是否倾覆。未直接写入马达以外的驱动或角度。
- 共同验收：先断电观察 5 tick，只对副本马达输入 4 级信号。等待 7 tick 后连续测量三个 5 tick 窗口，要求轴承为 32 RPM，每窗转角 48°（容差 6°，处理 ±180° 跨界），原件角度变化小于 3°。
- 剩余验证：保存时已在旋转的结构、长期物理驱动、实际 RFE、面板通电、跨 tick 生存建造和材料扣除。当前未新增虚拟模块、连线及挂载的独立材料报价，不能据此判定生存造价完整。
- 轴承运动阶段验证：13/13 Aviate GameTest、41/41 JUnit 和默认版本离线 build 通过。

## 开发环境与测试整理

- 阶段 1：默认环境切换到 NeoForge 21.1.248、Sable 2.0.6 和 Aeronautics 套件 1.3.3。Aviate 及必需前置随 libs 加载，不提交 jar；发布元数据仍以 NeoForge 21.1.228 为下限，Aviate 可选。保留旧测试开关仅用于加载测试类，未覆盖依赖版本，服务器启动及 17/17 GameTest 通过。
- 阶段 2：取消临时开关，迁入 src/test/java。按文件名和 gametest 辅助包划分源码集，只有 GameTest 服务器组合加载 main 和 gameTest。无额外属性执行 test runGameTestServer，46/46 JUnit、17/17 GameTest 通过；JUnit 使用控制台日志，原有 logs 文件哈希未变。
- 阶段 3：Create 仪表和显示链接迁至 CreateLinkGameTests。提取按用例管理的 BlueprintGameTestFixtures，共享子体创建、NBT 往返、UUID 映射、加载票、静态锁定和 FakePlayer 生命周期；保留 Aviate 专用装配与采样。17/17 GameTest 通过，包含普通及模拟轴承持续转动与原件隔离。
- 阶段 4：同步中英文 README，移除过期命令。默认 build、prepareClientRun、prepareServerRun 成功，检查发布 jar 与 sources jar 均未包含测试、JUnit 日志配置或第三方 jar。实际启动验证使用 GameTest 服务器，未单独进入客户端或普通服务端。

## 飞机复制与 plot 复用回归

环境：Aviate 0.1.0-beta、Sable 2.0.6。前三阶段各自通过 compileGameTestJava 后提交，第四阶段统一运行 test runGameTestServer --offline --console=plain。最终用临时 Gradle init 脚本将 GameTest 目录指向全新世界，46/46 JUnit、26/26 GameTest 通过。未修改通用 Placer、蓝图版本或 Mixin；未做完整飞行、客户端或生存材料扣费测试。

1. 质量：AFTER_PLACE 仅对实际加载了 AviateWeight 的机体执行 buildMassTracker，后续合并由原 FINALIZE 处理。混合结构检查发动机 2 倍、Create Copycat 0.3 倍的质量、质心与惯性张量，另有未加权兄弟机体对照。
2. 软管：普通虚拟接头按 SUPPORT 保存，旧引用通过 host + offset 还原接头格再推导支撑。支撑缺失则跳过；只有有缺块诊断且覆盖格仍为空才允许原生还原。首轮发现等待 35 tick 后负偏移格未自动实体化，改为恢复双向链接后按 UUID 和索引复核并调用 Aviate restoreAt，35 tick 后验证连接仍双向可达。
3. 索引：仅在本次目标 plot 检查占位，排除实体、世界、活跃或身份不明的端口；用 abandon 逐个释放挡住查询的旧条目。最初同 tick 重放触发空 plot 边界，改为删除后间隔 3 tick，并用连续机架避免拆分。本例两次复用同格，空发动机和空端口起步，40 tick 补满 1000 mB。
4. 线盘：仅增加验证。普通及模拟轴承在复用后持续转动，分层及跨体连接可按 UUID 定位，Create 轴输入输出均为 32 RPM。未调用会拆线和掉落物品的 remove。

以下为引入兼容 Mixin 前的对照结果：

- shaftReuse：同一存储位置仅北侧有轴，复用前 shaftSide 为 north，复用后 byPos 仍指向被删除的 UUID，atCell 含旧条目，shaftSide 变成 south。没有复现停转。
- hoseWest：出油端位于 plot 中心以西一格。两端链接正常，hasChunkAt=true，但 Aviate SableCompat.hostChunkLoaded=false，40 tick 后仍为 0 mB。该版本按相对中心的块偏移右移 4 位，忽略中心位于区块内部的 8 格偏移。长机架对照将出油端移到中心以东一格，供油正常。没有修改 Aviate 的区块检查。

## Aviate 查询兼容 Mixin

两阶段分别通过 compileGameTestJava、processResources 和差异检查后提交。独立配置 sable_schematic_api.aviate.mixins.json 通过 NeoForge requiredMods 仅在安装 create_aviate 时加载。两处注入都使用精确方法签名和 require=0，不做版本或字节码检查，也不改原有客户端 Mixin 的强制要求。

1. 4930219：只修正 CableShaftKinetics.spoolSpace 的返回值。保留原有 null 和已加载机体结果；旧 UUID 已失效且当前 plot 所有者在该格有有效线盘时才切换 UUID。不清理 byPos、atCell 或存档。复用前后及运行中均断言轴向为 NORTH，输入输出均为 32 RPM。
2. a14c9ee：仅将 SableCompat.hostChunkLoaded 中用于相减的中心方块换为中心区块的起点。作用于 Aviate 调用该方法的结构，不限蓝图副本。X/Z 边界对照实际区块加载状态，并验证未加载区块、未知 UUID 和世界分支。西侧出油端与复用后的发动机均在 40 tick 后达到 1000 mB。

统一验证：临时 Gradle init 脚本隔离测试目录。排除 Aviate 运行时 jar 和直接引用它的测试类后，NeoForge 明确跳过配置，Create 链接 GameTest 1/1 通过。恢复全部依赖后，全新世界执行 test jar runGameTestServer，JUnit 46/46、GameTest 27/27 通过，发布 jar 含两个 Mixin 和独立配置，不含 GameTest 类。未验证客户端或完整飞行。

升级 Aviate 时需重跑 shaftReuse、aviateChunkBounds 和 hoseWest。若上游保留同一注入点但已自行修正区块偏移，可能重复换算；应移除相应补丁后复测。
