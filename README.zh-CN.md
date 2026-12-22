# Sable Photomancy

语言：[English](README.md) | 简体中文

**Capture form. Preserve memory. Project reality.**

Sable Photomancy 是一个围绕“用相机捕获建筑、以胶卷保存形态、再将蓝图投影回世界”构建的独立蓝图模组。它同时提供蓝图编辑、材料处理、放置工具，以及面向 Sable 子世界和受支持机械结构的兼容扩展。

当前公开 API 仍在演进，暂不承诺长期二进制兼容性。

## 功能

- 保存并加载 Sable sub-level 蓝图。
- 保存方块、方块实体、普通实体和 Create contraption entity。
- 提供 block mapper、entity mapper 和 global blueprint event 三类兼容扩展点。
- 提供 OP 命令保存/加载蓝图。
- 提供 LDLib2 驱动的 `sable_schematic_api:blueprint_tool` 游戏内工具。
- Create 兼容：
  - remap contraption entity 的 `Contraption.Anchor`。
  - 通过 sidecar 保存并恢复 Super Glue。
- Simulated Project 兼容：
  - 保存并恢复 swivel-bearing 与 plate 的连接关系。
  - 保存并恢复 rope-winch / rope-connector 的 rope strand。
  - 跳过临时的 launched plunger entity，避免蓝图保存无效运行态。

## 版本与依赖

必要运行依赖：

- Minecraft `1.21.1`
- NeoForge `21.1.228+`
- Sable `1.1.3+`
- LDLib2 `2.2.17+`

可选兼容依赖：

- Create `6.0.10+`
- Simulated Project `1.1.3+`
- Create: Copycats+ `3.0.4+`
- Create: Aviate `0.1.0-beta+`
- Drive By Wire `0.2.7+`

只有安装对应可选 mod 时，相关兼容 mapper 和 event 才会注册。

## 使用

OP 命令：

```text
/sablebp save <pos> <radius> <name>
/sablebp load <name>
```

命令保存的蓝图位于世界目录下的 `sable_blueprints/<name>.nbt`。

游戏内工具：

```text
/give @p sable_schematic_api:blueprint_tool
```

- 手持工具左键依次选择 start / end。
- Shift + 左键清除当前选择和待加载蓝图。
- Tab 打开蓝图工具 UI。
- Save 会把选区导出为客户端本地 `Sable-Schematics/<name>.nbt`。
- 在 UI 中选择本地蓝图后，右键会把蓝图上传到服务器并放置到视线目标位置。

工具保存/加载同样要求玩家拥有 OP 权限，并且必须手持蓝图工具。

### 预制胶卷

`sable_schematic_api:premade_film` 用于数据包奖励和管理员工具，可免材料直接放置蓝图。它独立于相机、手稿、打印机、投影仪流程，没有配方，最多堆叠 64 个。物品只保存目标资源 ID，不保存蓝图内容。

正常导出蓝图后，将压缩的 `.nbt` 文件放进服务端数据包：

```text
data/example/sable_schematics/ships/frigate.nbt
```

启用数据包或执行 `/reload` 后，使用 OP 命令获取：

```mcfunction
/sablebp premade give example:ships/frigate
/give @s sable_schematic_api:premade_film[sable_schematic_api:premade_film_target="example:ships/frigate"]
```

- 主手右键在服务端视线目标处放置，使用玩家正常方块交互距离；看向空气时使用射线终点。复用当前 placement plan，将 basis 朝向归零并保留各 body 的相对姿态，同时保留旧蓝图的兼容路径。不做地形或碰撞扫描。
- 生存玩家无需 OP 即可使用已指定蓝图的胶卷。成功放置消耗一个，创造模式不消耗，冷却 20 tick。读取或校验失败不消耗；已生成 body、但带有可恢复放置警告时仍消耗一个。
- 创造模式且拥有 2 级 OP 权限时，潜行右键打开可搜索目录。选择或清空会修改整叠胶卷，收到服务端确认后关闭面板。刷新按钮只读取名称，实际放置时才读取蓝图内容。
- 资源 ID 是动态引用：替换文件并执行 `/reload` 会影响已有胶卷；删除资源后放置报错且不消耗。支持当前格式版本下的旧 `root_bounds` 和新 `canonical_bound` 蓝图。
- 服务端配置 `premadeFilm.maxBlueprintBytes` 默认限制压缩文件 16 MiB，`maxNbtBytes` 独立限制 NBT 内存计量预算 256 MiB。面板最多传输 4096 个 ID，且 ID 估算总量不超过 512 KiB；超限会提示错误而非截断，命令和放置仍可使用这些资源。

## 构建前置条件

- JDK 21。
- Git。
- Gradle wrapper 文件已随仓库提供，干净克隆后可直接使用 `./gradlew` 或 `./gradlew.bat`。
- Gradle 默认使用 NeoForge `21.1.248`、Sable `2.0.6` 和 Create `6.0.10-280`。将以下 jar 放进 `libs/`，每个模组只保留一个版本。Aeronautics 使用包含 Simulated 和 Offroad 的整合包，按下方文件名重命名。

```text
libs/create-aeronautics-1.3.3.jar
libs/create_aviate-0.1.0-beta.jar
libs/createdieselgenerators-1.21.1-1.3.15.jar
libs/dashpanels-2.1+neoforge1.21.1.jar
libs/struts-1.3.1.jar
libs/copycats.jar
libs/drivebywire-0.2.7.jar
```

`libs/` 根目录的 jar 同时用于编译和本地 `runClient`、`runServer`、`runGameTestServer`。只参与编译的兼容依赖放在 `compileOnlyLibs/`。两个目录中的 jar 均不打入发布包，玩家无需安装 Aviate 就能使用 Photomancy。

## 测试和构建

```powershell
./gradlew.bat test
./gradlew.bat runGameTestServer
./gradlew.bat build
```

`test` 运行 JUnit。`runGameTestServer` 在 `build/gametest/` 中运行 Minecraft 集成测试。`build` 包含 JUnit，不启动游戏。无需额外测试开关或依赖版本参数。

两类测试都放在 `src/test/java`。JUnit 使用 `*Test.java`，GameTest 使用 `*GameTests.java`，共享的游戏测试辅助类放在 `gametest` 包。详见 [Aviate 测试记录](docs/aviate-compat.md)。

生成 Javadoc：

```powershell
./gradlew.bat javadoc
```

## 开发者入口

公共 API 位于：

```text
dev.rew1nd.sableschematicapi.api.blueprint
```

主要扩展点：

- `SableBlueprintBlockMapper`：修改或清理方块实体 NBT，并在加载后恢复运行态。
- `SableBlueprintEntityMapper`：修改、跳过或恢复实体 NBT。
- `SableBlueprintEvent`：为跨方块、跨实体或外部管理器状态保存 global sidecar。
- `BlueprintSaveSession` / `BlueprintPlaceSession`：提供蓝图内部引用、sub-level UUID 映射、block pos 映射和 UUID 分配。

当前开发者文档优先维护在源码 Javadoc 中，避免草案阶段的外部文档与 API 漂移。

## 已知限制

- 当前蓝图主要保存 Sable sub-level 内部内容，不把普通 root world blocks 纳入同一引用映射。
- 旋转和镜像尚未作为公开能力承诺；现有 compat 主要按整体平移处理。
- Blueprint NBT 格式当前为 v1，不支持旧的 legacy plot payload。
- 可选 mod 的 compat 依赖对应版本的运行时 NBT / API 结构，后续可能随上游变化调整。

## 许可

除非另有说明，本仓库源码采用 [MIT License](LICENSE.md)。

你可以在 MIT License 条款下使用、复制、修改、分发、再许可本项目源码，或将本 mod 打包到 modpack 中。请不要冒充 Sable、Sable Photomancy 或其官方兼容版本。

第三方依赖和本地 `libs/` 中的 jar 不属于本项目源码许可覆盖范围，请遵循它们各自的许可证和发布条款。
