# 多版本支持

本文说明 Echoes of Oblivion 从 **Minecraft 1.20.6 到 1.21.9** 的支持范围、
技术边界，以及每个目标怎么做。

**核心结论先说**：一个 jar 不可能同时支持这段区间。这不是工作量问题，
而是 Minecraft 在这段区间里有**三次不兼容的 API 断裂**。行业做法是
**共享源码 + 每个目标一条分支**，本文把这套做法固定下来。

---

## 1. 为什么一个 jar 覆盖不了

| 断点 | Minecraft 版本 | 具体变化 | 对本模组的影响 |
| --- | --- | --- | --- |
| **组件化** | 1.20.5 | 物品 NBT 改为 `DataComponents`；`ItemInteractionResult` 拆分 | 本模组已按 1.20.6 写，已经在墙的这一侧 |
| **FML 重构** | 1.21 / 1.21.2 | `FMLJavaModLoadingContext`、`ModLoadingContext` 移除；`DistExecutor` 移除 | **每个入口类都要改** |
| **渲染管线重写** | 1.21.5 / 1.21.6 | `RenderType` → `RenderPipeline`；`GuiGraphics` 绘制路径变化；粒子与方块实体渲染调整 | **本模组的自绘几何与雾效正好在这一侧** |
| **FML 状态迁移** | 1.21.9 | NeoForge 21.9 起 FML 状态改由 `FMLLoader.getCurrent()` 访问；调试系统整体重构 | 需要新一代构建插件与重写调试钩子 |

一个 jar 面向单一 Minecraft 版本，这是 Forge 的模型本身决定的：
`mods.toml` 声明的是 `versionRange="[1.20.6,1.21)"` 这样的区间，
但 1.21 的类签名与 1.20.6 不兼容，区间写宽了只会在运行期 `NoSuchMethodError`。
**声明支持而实际不支持，比不声明更糟。**

---

## 2. 架构：共享源码 + 每目标一条分支

```
main                     只维护「当前最新已验证目标」的代码与文档
  ├── mc/1.21.1          ← 从 main 分叉，只改版本相关代码
  ├── mc/1.21.5          ← 渲染层重写，工作量最大
  └── mc/1.21.9          ← 需要新一代构建插件
```

规则：

1. **内容只在 main 上做**。功能、文案、语言键都进 main。
2. **分支只做移植**。移植分支不新增玩法，只做「让它在这个 MC 版本上编译并跑通」。
3. **移植完成后，内容从 main 反向合入**（`git merge main`），冲突通常集中在
   版本相关文件上。
4. **每个目标单独发版、单独打标签**：
   `v3.2.0-mc1.21.1-forge` 与 `v3.2.0-mc1.20.6-forge` 是两个不同的发布物。

这样做的代价是维护 N 条分支；收益是**每个发布物都真的在它声称的版本上工作**。

---

## 3. 构建参数化（已完成）

`build.gradle` 现在从 `gradle.properties` 读版本，不再硬编码：

```properties
# gradle.properties
mod_version=3.2.0
mc_version=1.20.6
forge_version=1.20.6-50.2.10
```

产物名由二者拼出：`echoes-of-oblivion-3.2.0-mc1.20.6-forge.jar`。

**在一个移植分支上，只改这三行**，然后开始处理编译错误。
也可以用命令行临时覆盖：

```bash
./gradlew build -Pmc_version=1.21.1 -Pforge_version=1.21.1-52.0.1
```

这样可以**在不改文件的情况下**验证某个工具链能否装配起来——
排查「是构建插件不支持，还是代码不兼容」时很有用。

---

## 4. 目标矩阵

状态图例：✅ 已验证（构建 + gameTest 通过） · 🟡 有移植路径，未验证 · ⛔ 需要重写

| 目标 | Forge | 状态 | 主要工作 |
| --- | --- | --- | --- |
| **1.20.6** | 50.2.10 | ✅ **当前发布目标** | — |
| 1.21.1 | 52.x | 🟡 | FML 重构：入口类、配置注册、`DistExecutor` |
| 1.21.4 | 55.x | 🟡 | 以上 + 物品模型 JSON 新格式（`models/item` 定义） |
| 1.21.5 | 56.x | ⛔ | 以上 + 渲染管线重写 |
| 1.21.9 | 8x.x | ⛔ | 以上 + 新一代构建插件 + 调试系统重构 |

**本文不会把任何一行标成 ✅，除非它真的跑过 `gradlew build` 与
`runGameTestServer`。** 这是本项目的发布纪律：见 §6。

---

## 5. 移植清单（按断裂墙分组）

### 墙 A：1.20.6 → 1.21.1

| 位置 | 现在 | 1.21.1 需要 |
| --- | --- | --- |
| `EchoesOfOblivionMod` 构造 | `FMLJavaModLoadingContext.get().getModEventBus()` | 构造函数注入 `IEventBus` / `ModContainer` |
| 配置注册 | `ModLoadingContext.get().registerConfig(...)` | `modContainer.registerConfig(...)` |
| 客户端分发 | `DistExecutor.unsafeRunWhenOn(...)` | `FMLEnvironment.dist == Dist.CLIENT` 或专用分发器 |
| 存档数据 | `SavedData.Factory<>(ctor, loader, DataFixTypes)` | 1.21.2+ 增加 `Codec` 参数 |
| 配方 | `result: {"id", "count"}` | 已是新格式，通常不用改 |
| 注册表 | `DeferredRegister` | 不变 |

本模组里 `DistExecutor` 出现在 **3 个包**（`MemoryVisionPacket`、
`RenderStatePacket`、`SilenceSyncPacket` 等），是墙 A 最集中的改动点。

### 墙 B：1.21.4 → 1.21.5 → 1.21.9（渲染）

| 位置 | 现在 | 新版本需要 |
| --- | --- | --- |
| `ShapeRenderer` / 实体自绘几何 | 直接构造顶点 + `RenderType` | `RenderPipeline` + 缓冲构建器 |
| `CorruptionVisuals`（雾） | `ViewportEvent.ComputeFogColor` | 检查事件与参数是否改名 |
| `ClientScreenEffects`（全屏淡入淡出） | `RenderLevelStageEvent` + `RenderSystem` | 渲染阶段枚举可能变化 |
| 粒子 | `level.sendParticles` | 不变，但粒子渲染器内部有调整 |
| 调试界面 | 无自定义 | 1.21.9 重构后如需自定义要按新 API |

这一墙的工作量占整个移植的 **70% 以上**，而且**没有捷径**：
渲染代码必须逐个对着新版本的 `javap` 签名重写。

---

## 6. 验证纪律（不可协商）

任何目标要在 README / 发布页里出现「支持」二字，必须先满足：

1. `./gradlew build` 成功，jar 里有全部 class（本仓库踩过「jar 缺 class」的坑）。
2. `./gradlew runGameTestServer` 输出 `All N required tests passed`。
3. `python tools/check_lang.py` 与 `check_lang_format.py` 均 exit 0。
4. `runClient` 至少启动一次，确认没有资源解析错误（渲染墙之后尤其必要）。

**为什么这么严**：这个项目已经出现过两次「看起来成功」的错误——
一次是 CI 的 gameTest 假绿（返回 0 但没有跑测试），
一次是构建缓存产生缺少 class 的坏 jar。多版本会把这些坑放大 N 倍，
因为每个目标都要重新验证一遍。

---

## 7. 发布命名

| 项 | 格式 | 例 |
| --- | --- | --- |
| jar | `echoes-of-oblivion-<mod>-mc<mc>-forge.jar` | `echoes-of-oblivion-3.2.0-mc1.21.1-forge.jar` |
| 标签 | `v<mod>-mc<mc>-forge` | `v3.2.0-mc1.21.1-forge` |
| 分支 | `mc/<mc>` | `mc/1.21.1` |

`mods.toml` 的 `modLoaderVersion` 与 `versionRange` 必须与目标一致，
**不能为了兼容旧客户端而放宽**。

---

## 8. 当前状态

| 项 | 状态 |
| --- | --- |
| 构建参数化 | ✅ 已完成 |
| 1.20.6 目标 | ✅ 已验证（构建 + 15 项 gameTest + 21 语言校验） |
| 1.21.1 目标 | 🟡 **已尝试，被环境阻塞**；分支 `mc/1.21.1` |
| 1.21.4 / 1.21.5 / 1.21.9 | ⛔ 需要渲染层重写 |

### 1.21.1 尝试记录（2026-12）

**不是工具链问题**：Forge 1.21.1 的稳定版本是 **52.1.2**，
ForgeGradle **7.0.41** 能正常装配它的 mavenizer 任务。

**阻塞点**：`maven.minecraftforge.net` 在开发机上**可读元数据、不可下制品**。

| 请求 | 结果 |
| --- | --- |
| `maven-metadata.xml` | ✅ 8.4s |
| `forge-1.21.1-52.1.2.pom` | ❌ 25s 超时，0 字节 |
| `forge-1.21.1-52.1.2-userdev.jar` | ❌ 120s 超时 |

已用镜像把 5 个直接制品补齐进 mavenizer 缓存并通过 SHA1 校验，
错误因此从「下载挂起」推进到：

```
IllegalArgumentException: Invalid Patcher Dependency:
  net.minecraftforge:forge:1.21.1-52.1.2:userdev - Error reading config
```

userdev 的 `config.json` 还声明了 **39 个间接依赖**（含
`de.oceanlabs.mcp:mcp_config:1.21.1-20240808.132146@zip` 与
`net.minecraftforge:binarypatcher:1.2.0:fatjar`），同样位于该主机。
mcmaven 未暴露镜像仓库配置，无法指向镜像。

**恢复条件**：在网络可下载 Forge 制品的环境里，`mc/1.21.1` 分支
直接 `./gradlew build` 就会进入正常的编译错误循环，然后按 §5「墙 A」清单改代码。

完整记录见分支上的 `PORT-1211-STATUS.md`。

**把话说清楚**：本文件的存在，是让「支持 1.21.9」从一句口号变成
**可以按步骤执行、也可以按步骤验收**的工程计划。
在对应分支通过 §6 的验证之前，README 不会声称支持那些版本——
包括 1.21.1，尽管它的配置已经写好。
