# 相机导出区块级诊断

## 用途与操作

本诊断针对 Photomancy camera 导出期间的停滞。默认随服务器启动，在相机选出有效 SubLevel 后进入诊断会话；没有新增配置、命令或 mixin，不依赖 Taov Core。保留原来的 LevelAccelerator.getBlockState 与 level.getBlockEntity 读取调用和返回值处理，不加载额外区块，不绕过 C2ME，不把缺失数据当空气。

安装本次构建的 sable-photomancy jar 后重启服务器，照常对目标 SubLevel 使用相机。不要同时保留新旧两个 Photomancy jar。

单个读取/阶段持续至少 10 秒时，独立 daemon 每秒检查，直接输出到服务器工作目录：

```text
logs/photomancy-export/
  <UTC时间>-<会话UUID>-sample-1.txt
  <UTC时间>-<会话UUID>-sample-2.txt
  <UTC时间>-<会话UUID>-sample-3.txt
  <UTC时间>-<会话UUID>-finished.txt
  last-error.txt
```

每次相机操作最多三份现场，相邻采样至少五秒。超过阈值前已正常返回的读取不会生成现场；普通成功拍摄不写文件。已经采样的会话随后完成，或导出抛出异常时，异步写 finished；异常仍按原路径返回/抛出。finished 的 completed 表示调用正常返回，不承诺拍摄结果一定成功（例如 empty_capture、too_large 仍按原逻辑返回）。编码 IOException 标记 failed，同时仍返回原 encode_failed。

文件管理面板下载整个目录，并附上同一时段 Taov watchdog 的 threads-1/2/3 和 latest.log。用 UTC 时间、PID 和阶段关联；两个工具的会话 UUID 不相同。可分别标注“原配置”和“移除 C2ME”，使用相同存档副本、相同船与拍摄条件对照。

## 如何读报告

- header：会话 ID、PID、Photomancy 版本、维度、导出线程、最初选中的 SubLevel UUID 集合。
- stage / stageMs：当前操作及已经持续的时间。READ_BLOCK_STATE 表示原方块读取未返回；READ_BLOCK_ENTITY 表示 BlockEntity 读取；SAVE_BLOCK_CALLBACKS 包含 NBT 序列化和 mapper；ENCODE_BLUEPRINT 表示蓝图编码。PROBE_CHUNK 表示正在进行诊断用的驻留状态查询。
- location：SubLevel UUID、storageBounds、正在访问的存储方块 x/y/z、chunkX/chunkZ。这里是 Sable 存储坐标，不能当作船所在的世界坐标。
- chunkState：container 是否存在、inPlotGrid 是否处于 Sable 存储区、resident 是否已有区块、已有区块的实际类名。它是在进入该区块段时读取的状态，不是后台持续刷新，也不代表普通世界 ChunkHolder/Future 的状态。
- lastReadMs：最近一次已完成读取的耗时，不是当前等待耗时。两个读取使用相同字段，当前阶段用 stage 区分。
- Recent transitions：最近 32 条区块进入、区块段结束、阶段切换、慢读取完成（至少 100ms）等信息。原遍历顺序不变，同一个区块可能多次进入；段耗时不是某区块全部扫描的累计耗时。
- outcome：running、completed 或 failed。取样与读取完成可能并发，因此报告可能已展示完成后的状态；必须结合 outcome 和阶段判断。

优先关注：inPlotGrid=false（坐标/边界疑点）、inPlotGrid=true 且 resident=false（缺失存储区块）、resident=true 却卡在 READ_BLOCK_STATE（通用区块获取链或兼容接线疑点）。这些是排查线索，不直接证明 C2ME 或 Sable 有 bug。

## 线程、成本及边界

主线程不写诊断文件、不逐方块刷日志；逐操作发布不可变位置/阶段快照，有少量分配、nanoTime 和 ThreadLocal 开销，未做实机耗时测量。只在区块切换时额外查询 Sable container.inBounds/getChunk，已核对本地 Sable 的实现为 plot/holder 的驻留查找，不走普通世界加载，也不等待 Future。后台仅持有字符串、数字和不可变记录，不持有世界、船或区块对象。

daemon 在 ServerStarted 启动，ServerStopping 时 interrupt，不 join，不阻塞关服。诊断不使用同步日志后端；输出失败时 best effort 写 last-error.txt。JVM STW、进程冻结、OOM、磁盘卡死仍可能阻止取证。停止时未落盘的完成记录可能丢失。

近期事件有界为 32 条；待写完成会话队列有界为 32 项，极端高频或磁盘长时间阻塞可丢弃完成记录，已落盘现场不受影响。没有自动磁盘清理：每次异常拍摄至多三份现场及一份完成记录，排查结束后可手动归档/清理本目录。导出器中非相机会话只经过 ThreadLocal 空检查，不额外查询区块。跨线程的第三方保存回调不传播本 ThreadLocal 上下文。

## 执行记录与分叉

- 起点：E:/GitHub/sable-schematic-api，HEAD bb6e72a，开始时工作树干净。检查 README 和代码结构，目标仓库未发现 AGENTS.md。
- 已核实原现场：SableBlueprintExporter -> LevelAccelerator -> ServerChunkCache.getChunk -> managedBlock。诊断目标是补齐线程栈缺失的 SubLevel、存储坐标与驻留状态，不在此轮修复读路径。
- 阶段一：增加 camera scoped ThreadLocal、纯 Java ExportTrace 和独立后台输出；相机调用用 try/finally 释放，异常保留最后阶段，嵌套作用域恢复前一个上下文。
- 阶段二：原有方块/BlockEntity 读取前后加标记，保存回调与编码分开标记；区块切换只查询 Sable 驻留信息。未新增 mixin，未使用额外世界 getChunk/getChunkSource/join。
- 决定：固定 10 秒阈值、5 秒采样间隔、每会话最多三次；不新增配置系统。探测 RuntimeException 记为 probeFailed，继续原读取逻辑。
- 决定：不深入普通 ChunkHolder/C2ME Future，避免为了诊断增加加载/同步副作用；如本轮现场仍不足，再讨论更深层 instrument/mixin。
- 阶段三：补测试及本文档。首次 offline 构建因 Sable 2.0.0 未缓存失败；正常依赖解析成功，未调整版本配置，随后 offline 全回归成功。

验证命令：

```text
./gradlew.bat test jar --offline --no-configuration-cache --console=plain
```

结果：compileJava、jar 成功；17 项测试全部通过，其中新增 ExportTraceTest 8 项。覆盖未完成读取保留现场、完成后不误报该读取、SubLevel 切换和阶段区分、异常终止、10/15/20 秒采样限次、历史有界与快照不可变、实际文件写出与防覆盖、原读取调用和禁止世界加载接口的源码约束。源码约束测试只做静态检查，不等同于实机证明其他 mod 没有改写 Sable 接口。

本地构建日志：build/diagnostic-validation.log；JUnit XML：build/test-results/test/。这些构建产物不提交。未做真实服务器阻塞或 C2ME 移除对照，待用户实测。
