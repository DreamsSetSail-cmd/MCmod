# Echoes of Oblivion — 技术实现说明

> 面向接手者 / 维护者的完整技术手册。读完本文你应该能：独立构建、运行、验证、
> 修改任意系统，并知道每个设计决策背后的取舍与踩过的坑。
>
> 配套文档：`README.md`（概览）、`ASSETS.md`（素材）、`CREDITS.md`（授权）、
> `docs/story-bible.md`（叙事设计）、`PUBLISHING.md`（发布）。

---

## 1. 技术栈与工程约束

| 项 | 值 | 说明 |
| --- | --- | --- |
| Minecraft | 1.20.6 | |
| Forge | 50.2.10 | `mods.toml` 声明 `[50,)` |
| Java | 21 | `build.gradle` 用 toolchain 固定，不要依赖本机 JDK 版本 |
| Gradle | 9.3.1（wrapper） | 发行包走华为云镜像 |
| ForgeGradle | `[7.0.3,8)` | 会自动下载并**反编译** Minecraft |
| 映射 | `official`（Mojang 官方名） | 用官方名写代码，不要用 MCP 名 |
| 模组 ID | `echoesofoblivion` | 包名 `com.clion.echoesofoblivion`（历史遗留，与 group 一致即可） |

### 1.1 首次构建很慢，这是正常的

ForgeGradle 需要下载 Minecraft 并反编译，**首次约 5~10 分钟**。上游日志里
`Minecraft Maven has finished, took 0:17` 只是最后一步，别被它误导。

### 1.2 两个非标准配置，都有原因

```properties
net.minecraftforge.gradle.merge-source-sets=true   # 编译产物落在 build/sourceSets/main
org.gradle.caching=false                            # 见下
```

**为什么关掉构建缓存**：本机曾出现 `compileJava FROM-CACHE` 却**没有还原 class 输出**的情况——
`BUILD SUCCESSFUL`，但 jar 从 380 KB 掉到 260 KB 且**一个 `.class` 都没有**。
`merge-source-sets` 改变了产物目录，缓存恢复与它交互不良。这是个**静默坏产物**，
比多花几十秒严重得多。**如果你要重新开启缓存，务必在每次构建后确认 jar 里有 55 个 class。**

---

## 2. 目录结构

```
├── src/main/java/com/clion/echoesofoblivion/
│   ├── EchoesOfOblivionMod.java      主类：注册 7 个 DeferredRegister + 总线订阅 + 配置
│   ├── Config.java                   ForgeConfigSpec（COMMON / CLIENT 两个 spec）
│   ├── ConfigHelper.java             配置读取的安全包装（见 §6.1）
│   ├── CorruptionEventHandler.java   侵蚀值推进与同步（服务端）
│   ├── MirrorChunkHandler.java       镜像区块扩散、重力闪烁、感染区亡魂
│   ├── block/
│   │   ├── ModBlocks.java            方块与方块实体注册
│   │   ├── MemoryCrystalBlock.java   记忆水晶（客户端发包）
│   │   ├── UnstablePortalBlock.java  无碰撞传送门，进入即传送
│   │   ├── ApparatusCoreBlock.java   仪器核心：启动后永久静默一片区域（v2.6.0）
│   │   └── entity/MemoryCrystalBlockEntity.java
│   ├── item/
│   │   ├── ModItems.java             物品注册（42 件）
│   │   ├── CorridorKeyItem.java      点燃传送门（含 2×3 门框校验）
│   │   ├── EyeOfSilenceItem.java     Boss 召唤凭证
│   │   ├── ResonanceForkItem.java    三种仪式（v2.0.0）
│   │   ├── ExcavationShovelItem.java 取样记忆水晶 + 开启被封残片
│   │   ├── MemoryVialItem.java       降侵蚀，代价是烧掉最近一段记忆
│   │   ├── StabilizerItem.java       90 秒免疫重力闪烁（含静态计时表）
│   │   ├── MemoryBladeItem.java      对亡魂追加伤害、对聚合体 0 伤害
│   │   ├── ShatterStaffItem.java     射线检测 + 落点范围驱散
│   │   ├── ResearcherLanternItem.java 持有期间侵蚀增长减半
│   │   ├── MemoryScrollItem.java     打开记忆图鉴
│   │   ├── RuinsCompassItem.java     螺旋区块扫描找水晶
│   │   └── LoreFragmentItem.java     13 段残片（含 Kind 分类与阅读界面）
│   ├── entity/
│   │   ├── ModEntities.java          实体注册 + 属性（@EventBusSubscriber 自动挂载）
│   │   ├── PhantomEntity.java        亡魂
│   │   ├── MirrorEntity.java         镜中的你（不透明渲染）
│   │   └── SilentAggregateEntity.java Boss：免疫、恐惧光环、稳定性
│   ├── memory/
│   │   ├── MemoryRegistry.java       5 段记忆的静态目录（单一事实来源）
│   │   ├── MemoryEntry.java          记忆 record（id/键/线索/颜色/连接线索）
│   │   ├── MemoryProgression.java    进度里程碑的世界联动
│   │   ├── PlayerMemoryData.java     SavedData：按 UUID 分桶的进度容器
│   │   └── PlayerProgress.java       单玩家进度 + 侵蚀值 + forget()（焚烧用）
│   ├── network/
│   │   ├── ModNetwork.java           ChannelBuilder + 14 个包的注册
│   │   └── packets/                  9 个 CustomPacketPayload
│   ├── server/
│   │   ├── ServerPacketHandler.java  水晶交互判定 + 进度同步
│   │   ├── BossCombat.java           记忆攻击、恐惧光环、召唤、终结结算
│   │   ├── BossAura.java             恐惧光环的渲染/侵蚀副作用
│   │   ├── MemoryBurn.java           记忆焚烧：按主题施加效果（潜行 + R）
│   │   └── RitualScheduler.java      仪式的延迟任务队列（静态总线订阅者）
│   ├── world/
│   │   ├── ModWorldGen.java          ResourceKey + 自定义 Feature 注册
│   │   ├── RealityData.java          镜像区块的 SavedData
│   │   ├── SilenceData.java           静默区块的 SavedData（v2.6.0，不可撤回）
│   │   ├── WorldBalance.java          两场缺席的版图判定（v3.2.0，纯函数分类）
│   │   ├── CorridorTeleportHelper.java 双向传送与落点铺设
│   │   ├── Rituals.java              三种仪式的效果实现
│   │   ├── RuinPileFeature.java      废墟地物
│   │   └── MonumentFeature.java      纪念碑（残片的放置来源）
│   ├── sound/ModSounds.java          11 个 SoundEvent
│   ├── datagen/                      GatherDataEvent + 两个 provider
│   └── client/                       所有仅客户端代码
│       ├── ClientData.java           客户端状态缓存（无逻辑权威）
│       ├── ClientPacketHandler.java  包处理（DistExecutor 隔离后调用）
│       ├── ClientTickHandler.java    每 tick 与登录/登出
│       ├── ClientScreenEffects.java  传送全屏过渡（直绘）
│       ├── CorruptionVisuals.java    侵蚀雾效（ViewportEvent）
│       ├── PhantomFlashes.java       纯客户端幻影闪现
│       ├── ShapeRenderer.java        自绘彩色立方体工具
│       ├── PhantomRenderer.java      亡魂渲染（自绘几何）
│       ├── SilentAggregateRenderer.java Boss 渲染（核心 + 符文环）
│       └── screen/MemoryVisionScreen.java 幻境屏幕
├── src/main/resources/
│   ├── META-INF/mods.toml            模组元数据（作者、MIT、依赖）
│   ├── assets/echoesofoblivion/      贴图、音效、sounds.json、21 个语言文件
│   └── data/echoesofoblivion/        维度、群系、地物、配方、战利品表、gameTest 结构
├── src/generated/resources/          datagen 输出（唯一来源，勿手改）
├── tools/                            开发工具（见 §8）
└── docs/                             设计与翻译规格
```

---

## 3. 核心系统实现

### 3.1 注册体系

主类构造中统一挂载 7 个 `DeferredRegister`（方块、方块实体、物品、实体、创造标签页、
音效、世界生成 Feature），外加配置注册与网络通道注册。

**实体属性**用 `@Mod.EventBusSubscriber(bus = MOD)` 自动挂载，
**不要**再在主类里手动 `modBus.addListener(ModEntities::registerAttributes)`——那会双重注册。

### 3.2 网络层（14 个包，id 0~13）

```java
public static final SimpleChannel CHANNEL = ChannelBuilder
    .named(EchoesOfOblivionMod.id("main"))
    .networkProtocolVersion(2)
    .clientAcceptedVersions(Channel.VersionTest.exact(2))
    .serverAcceptedVersions(Channel.VersionTest.exact(2))
    .simpleChannel();
```

| ID | 包 | 方向 | 内容 |
| --- | --- | --- | --- |
| 0 | `MemoryCrystalUsePacket` | C2S | 方块坐标（**只有坐标**） |
| 1 | `MemoryVisionPacket` | S2C | 记忆索引 + 是否首次 |
| 2 | `MemorySyncPacket` | S2C | 进度位掩码 + 线索 CSV |
| 3 | `CorruptionUpdatePacket` | S2C | 侵蚀值 + 比例 |
| 4 | `ShadowSyncPacket` | S2C | 影子状态码 |
| 5 | `RealityShiftPacket` | S2C | 区块 long 列表 + 是否增量 + 阶段 |
| 6 | `PortalTravelPacket` | S2C | 传送反馈 |
| 7 | `RenderStatePacket` | S2C | 通用表现指令（kind 区分） |
| 8 | `MemoryAttackPacket` | C2S | 记忆索引 |

#### 三条必须遵守的规则

**规则一：包类里禁止出现客户端类型。**
旧代码在包里直接 `import net.minecraft.client.Minecraft`，服务端加载时抛
`NoClassDefFoundError`——**服务端必崩**。正确写法：

```java
public static void handle(MemoryVisionPacket packet, CustomPayloadEvent.Context context) {
    context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
        () -> () -> ClientPacketHandler.openVision(packet.memoryIndex(), packet.firstTime())));
    context.setPacketHandled(true);
}
```

`DistExecutor.unsafeRunWhenOn` 的 lambda 只在对应分发端被求值，因此那个 `ClientPacketHandler`
引用在服务端永远不会被解析。

**规则二：编解码必须用 `FriendlyByteBuf`，不是 `RegistryFriendlyByteBuf`。**
`SimpleChannel.messageBuilder` 默认 `BUF = FriendlyByteBuf`，用错类型会编译失败：

```
不兼容的类型: StreamCodec<RegistryFriendlyByteBuf, X>无法转换为StreamCodec<FriendlyByteBuf, X>
```

**规则三：注册用 `.codec(...)` 而不是分别 `.encoder()` + `.decoder()`。**
编码解码来自同一个 `StreamCodec`，**从结构上排除字段顺序不一致的静默错误**。

### 3.3 进度与侵蚀值（服务端权威）

```
PlayerMemoryData (SavedData, 锚定主世界)
   └─ Map<UUID, PlayerProgress>
          ├─ Set<Integer> collected      已见证的记忆索引
          ├─ Set<String>  clues          已获得线索
          └─ int corruption              侵蚀值 0~100
```

- 存储锚点固定为**主世界**：玩家进度与所在维度无关。
- 读取容错：损坏的 UUID 条目跳过，保证存档可升级。
- `markDirty()` 必须在任何修改后调用，否则不写盘。

**侵蚀值只有一个权威来源**（就是这个 `corruption`）。
旧代码同时维护 `persistentData["echoes_corruption"]` 和 `SavedData` 两套数值，
而客户端界面用的那个**根本没有来源**，永远显示 0。**不要再引入第二套数值。**

### 3.4 记忆系统

```
MemoryRegistry（静态目录，5 条）
   ├─ MemoryEntry { id, titleKey, contentKey, clueKey, clue, color, connectedClues }
   └─ 查询：byIndex / byId / byClue / indexOf
```

**水晶给哪条记忆是确定性推导的**，不是随机的：

```java
public static int crystalMemoryIndex(BlockPos pos) {
    int hash = pos.getX() * 73856093 ^ pos.getY() * 19349663 ^ pos.getZ() * 83492791;
    hash ^= hash >>> 13; hash *= 0x5bd1e995; hash ^= hash >>> 15;
    return Math.floorMod(hash, MemoryRegistry.size());
}
```

用固定混合函数而非 `Random` 的原因：同一坐标在任何时候、任何客户端都得到同一条记忆，
**玩家可以在地图上记住哪块水晶讲了什么**。若该记忆已见证，沿环形向后找一条未见证的，
保证玩家总能获得新内容（`ServerPacketHandler.onCrystalUse`）。

**服务端校验**（缺一不可）：方块确实是记忆水晶 → 玩家距离 ≤ 6 格 → 命中冷却。

### 3.5 维度与传送

**维度用超平坦生成器，不用噪声。**

```json
{ "type": "echoesofoblivion:silent_corridor",
  "generator": { "type": "minecraft:flat",
    "settings": { "layers": [ 基岩1 / 深板岩4 / 黑石1 ], "lakes": false, "features": true,
                  "biome": "echoesofoblivion:silent_biome" },
    "biome_source": { "type": "minecraft:fixed", "biome": "echoesofoblivion:silent_biome" } } }
```

选择理由：噪声设置（`noise_settings`）需要完整的密度函数图，**写错一个字段就崩服**；
超平坦只有 layers 数组，不可能写错，且「走廊」本来就是个平坦空间。

**传送必须按 `coordinate_scale` 换算**（本维度为 2.0）：

```java
// 主世界 → 走廊：坐标除以 2；走廊 → 主世界：乘以 2
```

落点带 ±12 格随机偏移（不稳定感），并调用 `buildLandingPad` 铺 3×3 落脚平台，
避免掉进虚空或被埋进方块。

### 3.6 镜像区块（现实坍缩）

```
RealityData (SavedData)
   ├─ Set<Long> infected      区块的 ChunkPos.asLong 编码
   ├─ int phase               0~3，由感染规模推导
   └─ spreadFrom(player)      以玩家为中心、密度随距离衰减地扩散
```

- 上限 `MAX_INFECTED = 4096`，防止存档无限膨胀。
- 只在主世界推进，只在服务端。
- 客户端通过 `RealityShiftPacket` 接收**增量**（`add=true`）或**全量**（登录/跨维度）。

区块内效果（`MirrorChunkHandler.applyInfectedEffects`）：
重力闪烁（改 `deltaMovement` + `hurtMarked`）、反向粒子（`REVERSE_PORTAL`、负速度 `END_ROD`）、
亡魂成形（有总量上限，避免刷爆）。

### 3.7 Boss 战

**免疫**：

```java
@Override
public boolean hurt(DamageSource source, float amount) {
    if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
    // 播放无效化反馈，返回 false
    return false;
}
```

放行 `BYPASSES_INVULNERABILITY` 是必要的——否则 `/kill` 和虚空伤害也无效，
Boss 会变成无法清除的实体。

**稳定性取代生命值**：`MAX_STABILITY = 100`，阶段在 ≤60 / ≤30 时推进到 1 / 2。
`reduceStability()` 返回**是否被击败**，由调用方决定结算，实体自身不 `discard`。

**记忆攻击**（`BossCombat.onMemoryAttack`）四道校验：
① 索引合法 ② 玩家已收集该记忆（防作弊）③ 范围内有 Boss（≤48 格）④ 本场战斗未用过
（用 `persistentData["echoes_boss_used_<i>"]` 标记）。

伤害：基础 12，**共鸣（连接线索齐备）翻倍**。

**召唤三条件**（缺一不可）：见证全部 5 段 + 身处感染区块 + 手持寂静之眼。

### 3.8 v2.0.0 的四个新系统

#### 记忆焚烧（`server/MemoryBurn.java`）

潜行 + 记忆攻击键触发。`MemoryAttackPacket` 的潜行分支转发到这里，
非潜行分支仍归 `BossCombat`——**两条路径共用一个按键**，靠潜行状态分流。

```java
progress.forget(memoryIndex);   // 不可逆
data.markDirty();
ServerPacketHandler.syncProgress(player, progress);   // 图鉴当 tick 变回划痕
```

效果按**记忆索引**分发，不按数值配置：

| 索引 | 主题 | 效果 |
| --- | --- | --- |
| 0, 3 | 仪器的光 | `discard()` 半径 24 内全部亡魂 |
| 1, 2 | 桥与静默介质 | `setSilent(true)` + `setNoAi(true)` 30 秒，**不驱散** |
| 4 | 说出来的话 | 清 3x3 区块感染 + 侵蚀压回 50 |

**静默分支的易错点**：恢复时必须过滤 `isRemoved()`。
实体在被定身的 30 秒里完全可能被别的原因移除，对已移除实体调用
`setSilent` 会抛异常。

`forget()` **刻意不移除线索**——线索是「你已经理解了这件事」的痕迹，
与记得它的来源是两回事。

#### 三种仪式（`item/ResonanceForkItem.java` + `world/Rituals.java`）

音叉右键执行当前仪式，潜行右键切换。材料检查与扣除在 `ResonanceForkItem`，
效果实现在 `Rituals`，**延迟效果**（如 Descent 的 30 秒静音结束）交给
`RitualScheduler`。

`RitualScheduler` 必须在主类里**以类对象显式注册**：

```java
MinecraftForge.EVENT_BUS.register(com.clion.echoesofoblivion.server.RitualScheduler.class);
```

静态 `@SubscribeEvent` 方法不会因为类被「用到」就自动挂载——
不注册的话队列永远不会被 tick，仪式效果看起来像没生效。

#### 残片（`item/LoreFragmentItem.java` + `client/screen/FragmentScreen.java`）

13 段残片各有独立的**注册名**（`fragment_<id>`），共用一个类，靠构造参数带 `id` 与 `Kind`。
这样物品栏里能显示不同的名字与图标，而不需要 12 个类。

`Kind` 枚举同时携带语言键后缀与提示颜色，并在 `isFoil()` 里区分：
私人信件与祈祷有附魔光效，因为它们是唯一「有个人」的两类。

**易错点**：物品注册名是 `fragment_<id>`，所以物品名键是
`item.echoesofoblivion.fragment_<id>`；而正文与标题是
`fragment.echoesofoblivion.<id>.title` / `.text`。**这是两套不同的命名**，
漏掉前者会让残片在物品栏里显示为原始键名（v2.0.0 修过这个缺陷）。

#### 残片龛（`block/FragmentNicheBlock.java`）

13 段残片在世界里的**唯一来源**。它存在的理由是一条推论：
**「没有配方」必须同时给出另一条获取途径**，否则这 12 件物品在生存模式下
完全不可得，整套叙事就是死的。

```java
// 按玩家背包里还没有的索引顺序发放
for (var entry : ModItems.fragments().entrySet()) {
    if (!carried.stream().anyMatch(s -> s.is(entry.getValue().get()))) {
        return new ItemStack(entry.getValue().get(), 1);
    }
}
```

三个刻意的决定：

1. **确定性发放，而不是随机**。13 段的集合上随机必然导致赠券收集者问题——
   玩家会反复拿到读过的段落而永远缺某一段。改成按缺失索引发放后，
   「顺序不可控」依然成立：**找到哪个龛才是不可控的那一部分**。
2. **按背包判定而不是进度存档**。丢掉的段落必须能再拿到；
   按进度判定会造成永久不可恢复的死锁。
3. **`noLootTable()`**。破坏它不给掉落——它是一次性的历史遗留物，
   不是一个可以搬回家的家具。

#### 稳定剂的静态计时表（`item/StabilizerItem.java`）

```java
private static final Map<UUID, Long> ACTIVE = new ConcurrentHashMap<>();
```

- 用**游戏刻**（`level.getGameTime()`）而不是墙钟：暂停、卡顿、重启都以世界时间为准。
- 用 **UUID** 而不是玩家实例：实例会在维度切换后被替换。
- 查询时**惰性清理**过期项（不需要额外的 tick 任务），
  另外在 `PlayerLoggedOutEvent` 里显式清理，避免长跑服务器上这张表无限增长。

`MirrorChunkHandler` 在施加重力闪烁前查询它——这是「新物品改变既有系统行为」
的最小侵入写法：既有系统只多一个条件判断，不需要知道物品的存在。

### 3.9 v2.1.0：错位的回响（客户端）

**这是本项目第一个纯客户端的新机制**，值得说明为什么。

#### 为什么放在客户端

`PlaySoundEvent` 是**客户端**事件，而「这个玩家听到了什么」本来就是客户端的知识。
放在客户端带来三个好处：

1. 不需要新增网络包。
2. 不需要在服务端为每个玩家维护一份声音缓冲。
3. 不会有「服务端播了但没到客户端」的不同步。

代价只是「是否在走廊里」要用客户端维度判断——完全可以接受，因为错的只是**表现**。

#### 一个必须先搞清楚的 API 细节

`SoundInstance` **没有**公开取回 `SoundEvent` 的方法：

```
SoundInstance.getLocation()      -> ResourceLocation   ✅
SoundInstance.getSoundEvent()    -> 不存在              ❌
```

`AbstractSoundInstance` 只在构造时**接收** `SoundEvent`，不保留可访问的字段。
因此缓冲里存的是 `ResourceLocation`，重放走
`SimpleSoundInstance(ResourceLocation, ...)` 的路径构造器。

这反而更通用：它同样能重放原版与其它模组的声音。

#### 延迟用 `SoundManager.playDelayed`

不要自己在客户端 tick 里维护倒计时队列——`playDelayed(instance, ticks)`
是引擎原生的，不会因为客户端卡顿而漂移。

#### 防止回声自我繁殖

重放的声音会再次经过 `PlaySoundEvent`。如果不拦，坏掉的声音会被当成新的原声记录，
于是**回声产生回声**，迅速淹没玩家。这里用一个 `replaying` 布尔标志在
`playDelayed` 前后夹住。一行代价换掉一个会毁掉体验的风险。

#### 回声为什么不能滚雪球

| 约束 | 值 | 理由 |
| --- | --- | --- |
| 缓冲容量 | 12 条 | 太久以前的声音重放出来，玩家认不出是自己的回声 |
| 最小记录距离 | 3 格 | 贴着你响的脚步重放只会像卡顿 |
| 排除音效 | 心跳、低语、幻境、腐化脉动 | 它们本来就是氛围，重放没有「出错」感 |
| 判定频率 | 每秒 1/26，最短间隔 20 秒 | 介质在腐坏，不是音响坏了 |

### 3.10 v2.2.0：见证顺序与矛盾碎片

#### 顺序必须单独存，而且必须能容错

这一版的核心机制是「按错误顺序见证记忆会浮现矛盾碎片」，它完全依赖**见证顺序**。
而 `PlayerProgress.collected` 是 `HashSet`——**不保留顺序**，且顺序一旦丢失
就无法重建。因此新增一个 `order` 列表。

它与 `collected` 冗余，但两者回答不同的问题：

| 字段 | 回答的问题 | 用于 |
| --- | --- | --- |
| `collected` | 知不知道 | **所有逻辑判定** |
| `order` | 什么时候知道的 | 仅叙事判定 |

判定入口只有 `witnessedBefore(earlier, later)` 一个方法，它把三种边界情况收在一起：

- 两段都见证过 → 比较位置。
- 顺序表里缺失（**老存档升级而来**）→ 返回 `false`，也就是**不判定**。
  错误的「你搞错了顺序」比缺失这句提示更糟。
- 任一段没见证过 → 返回 `false`。

**`forget()` 必须同时清顺序表。** 焚烧掉一段记忆后，它不再「曾经被知道」；
顺序表里留着它会让后续判定引用一段已经被消耗掉的记忆。

#### 「没说完的话」为什么放在渲染层

`her_last_note`（《最后一句完整的话》）的正文在幻境里永远少最后一句。
实现方式是在 `MemoryVisionScreen` 里**砍掉末行并抹去结尾标点**，
而不是改语言文件：

| 方案 | 代价 |
| --- | --- |
| 改 21 个语言文件的正文 | 任何一个漏改都会让细节只在部分语言成立；验证要逐语言比对 |
| 渲染层砍末行 | 一条规则，**所有语言同时成立** |

结尾标点也一起抹掉是刻意的：「话说到一半停下」和「说完一句但没有句号」
是两种不同的感觉，这一版要的是前者。

#### 矛盾碎片的渲染要求

它**必须像正文，不像系统提示**：渲染在正文之后、同样的字体、同样的抖动，
只有颜色略暗（灰紫 `0xC8B4D8`），左侧一个很细的 `│` 作区隔。

如果它看起来像 UI（「你收集顺序有误！」），整个效果就毁了——
玩家会把「顺序错了」理解成一个需要修正的机制，而不是**这段记录本身出了问题**。

#### 为什么只为三对写反馈

五段记忆有 120 种见证顺序。为全部排列写文案不值得（backlog 早已判定），
但更重要的是：**大多数逆序并没有意义**。先看到「建筑师」再看到「陨落」，
和反过来看，只是不同的入场角度，不是矛盾。

只有存在真正**信息落差**的几对才写。判定逻辑集中在 `Contradictions.REVERSALS`，
返回**第一个**命中的那一对——同时命中多对时只显示一句，
幻境里堆三句矛盾会让它从「不安」变成「吵闹」。

### 3.11 v2.3.0：名字碑（刻名与代价）

#### 代价挂在玩家身上，不挂在方块上

这是这一版唯一值得写进技术手册的设计决定。

刻名之后，**侵蚀增长加快 25%**，并周期性出现「关于你的记述」。
这两件事的判定依据是玩家自己的持久化标记：

```java
player.getPersistentData().getBoolean("echoes_inscribed")
```

而**不是**世界里还有没有那块碑。因此**砸掉碑不会撤销代价**。

理由不是省事，是必须如此：如果砸碑能撤销，玩家会得到一个「试了再退」
的安全阀，整个机制就退化成一次可回滚的实验。而这一版要说的恰恰是
**你写上去的东西不在这里，在你身上。**

#### 为什么用 `persistentData` 而不是 `PlayerProgress`

| 方案 | 代价 |
| --- | --- |
| 加进 `PlayerProgress` | 要改存档结构、写兼容逻辑，而它只需要回答一个是非问题 |
| `persistentData` | 跨维度、跨死亡保留，零存档兼容风险 |

碑上的方块实体（`NameSteleBlockEntity`）仍然保存 UUID、名字与时间，
用于追溯与调试——**但不进渲染**。

#### 「刻名不可见」是有意为之，不是没做完

客户端**收不到**那个名字字符串。没有任何渲染路径显示它。

如果它被显示出来（哪怕只在聊天栏回显一次），刻名就变成了
「我留下了痕迹」的满足感。而这一版的主题是相反的：

> 你把自己写进了那个文明的位置。这不是胜利，是接替。

代价是可见的（侵蚀加快、记述出现），收益是**零**。玩家会自己意识到
这一点——那比任何提示都有效。

#### 侵蚀倍率的叠加顺序

提灯与刻名走**同一条「净变化」通路**，顺序是**先提灯、后刻名**：

```java
int delta = progress.corruption() - beforeGain;          // 本秒的净增长
if (delta > 0 && ResearcherLanternItem.isCarried(player)) { ... }   // 提灯减半
if (delta > 0) {
    int afterLantern = progress.corruption() - beforeGain;          // 重新取值
    float inscription = NameSteleObservation.corruptionMultiplier(player);
    ...
}
```

**必须重新取值**：用提灯之前的 `delta` 当基数会把两者的叠加算重。
这是个很容易写错、且很难在游戏里察觉的地方（数值只是略大一点）。

### 3.12 v2.5.0：终局清点与空碑

#### 结算取代奖励

Boss 战原本在 `BossCombat.onBossDefeated()` 里**立刻**发放真理碎片。
v2.5.0 把那两行删掉，改成 `Reckoning.begin(player)`，发放被推迟到
清点队列的**最后一步**。

这是一个值得记住的模式：**把「结算」与「发放」拆开**，
于是可以在两者之间插入一段必须走完的叙事。
如果发放仍在前面，玩家拿到东西就会走开，清点变成可选内容。

#### 队列用 tick 记、用秒驱动

清点挂在既有的每秒侵蚀 tick 上（同一个 tick 已经驱动合唱渗出与刻名观测），
不新增调度点：

```java
int remaining = head.delayTicks() - 20;   // 每秒 tick 减 20
```

延迟以 **tick** 存在 `Step` 里（`LINE_INTERVAL = 40` 即 2 秒），
因为它需要与客户端表现对齐；而**推进**以秒进行，因为 tick 是每秒一次的。

写这段时容易犯的错：把 `LINE_INTERVAL` 直接当秒数用。那样队列会走得慢 20 倍。

#### 留档读的是「历史」，不是「当前进度」

清点要列出你**烧掉过**的记忆。但烧掉的记忆**已经不在 `PlayerProgress.collected` 里**——
那正是「烧掉」的含义。所以必须在烧的那一刻单独留档：

```java
Reckoning.recordBurn(player, memoryIndex);      // MemoryBurn 里调用
Reckoning.recordInscription(serverPlayer);      // NameSteleBlock 里调用
```

两者都放玩家的 `persistentData`（`echoes_burned` 整数数组、`echoes_inscribed_count` 计数）。

**刻名只记数量，不记名字。** 这不是省事，是必须的：
名字一旦留档就有被渲染出来的风险，而 v2.3.0 的全部设计建立在
「刻上去的名字永远不会被显示」之上。清点时那句「名册上多了一个名字」
读的就是这个计数，而不是名字本身。

#### 「什么都没烧」是主路径，不是边界情况

`burned.length == 0` 与 `inscribed == 0` 时各自显示一条**中性的账目**
（「已焚烧：无。」），而不是跳过。

理由：**多数玩家不会烧记忆**。如果这条路径在实现上被当成边界情况而写坏
（少一步、提前 return、空数组导致异常），多数玩家就看不到结局。
gameTest `reckoningAndEmptyPlaqueAreSound` 专门覆盖了这一点。

#### 空碑的放置

`placeEmptyPlaque()` 按「正前方、右前、左前、右、左」的顺序尝试几个偏移，
取第一个「脚下是实心、自己可替换」的位置。

**顺序是刻意的**：不放在玩家背后（他会错过），也不放在脚下（会把他埋了）。
而且**不播任何音效、不给任何提示**——它应当在你回头时**已经在那里**。

#### 空碑与名字碑的视觉区分

| | 名字碑 | 空碑 |
| --- | --- | --- |
| 石材 | 打磨过，有砖缝 | 粗糙，**没有砖缝** |
| 铭文区 | 一块明显的空白矩形 | **没有区域**，只有一道试过就停的凿痕 |
| 读起来是 | 一个等待 | **没有开始** |

两者的贴图由各自的生成脚本产出（`make_stele_texture.py` /
`make_empty_plaque_texture.py`），都在 `tools/` 下，用同一套 `Canvas` 图元。

---

### 3.13 v2.6.0：仪器与静默区

#### 「静默优先于污染」这条规则必须实现两次

这是 v2.6.0 最值得记的一件事，因为它是被 **gameTest 抓出来**的。

我在 `SilenceData` 的注释里写了「静默优先于污染」，但代码里**没有任何地方真的拦住它**。
第一个写「静默区块不能被重新感染」的断言，第一次运行就失败了。

缺口有两处，因为写入感染集合有两个入口：

| 入口 | 问题 |
| --- | --- |
| `infect(int, int)` | 完全不检查静默 |
| `spreadFrom(ServerPlayer)` | **绕开 `infect()`** 直接往集合里写 |

修复方式：

- `spreadFrom()` 在写入前检查静默。
- `infect()` 改为**必须传 `ServerLevel`**，内部检查静默；另留 `forceInfect()`
  给测试与调试，名字就写明它会绕过这道闸。

**为什么把 `level` 做成参数**：如果让调用方自己检查，任何一个新调用点忘记检查都会
静默破坏规则。做成参数后，绕过必须主动去调一个名字里带 `force` 的方法。

**教训**：注释不是契约，测试才是。这个项目此前有几条「文档写了但代码没实现」的先例，
而这一条是靠断言才发现的。

#### 为什么静默必须真的有用

如果静默区只是「没有声音」的氛围，这个机制就是装饰。所以它必须：

```java
// 静默优先于污染：把这片区域从感染集合里摘掉。
RealityData reality = RealityData.get(level);
reality.removeChunks(added);
```

那句 `removeChunks` 是整个机制的意义所在。恐怖之处不是仪器没用，而是**它有用**。

#### 但知识仍然要计价

静默只挡**自然侵蚀增长**（`CorruptionEventHandler` 里的 `corruptionGainRate`），
**不挡**「见证记忆 +6」（`ServerPacketHandler`）。

否则最优解会变成「先在静默区里刷满记忆再出来」——仪器就从
「一个需要代价的决定」退化成「一个最优流程」。

#### 扩散必须比感染慢得多

| | 感染扩散 | 静默扩散 |
| --- | --- | --- |
| 间隔 | `mirrorExpandInterval`（默认 300 秒） | 900 秒 |
| 每轮上限 | 按半径概率 | 6 个区块 |
| 采样 | 以玩家为中心 | 从已有静默区块随机抽 24 个源 |

静默扩散**只从已有的静默区块往外长**，所以它永远不会凭空出现——
玩家必须记得是自己按下的。

随机抽样 `SPREAD_SOURCES` 个源而不是全量扫描：静默区可能有上千个区块，
全量扫描既慢又没必要，而抽样让扩散速度与区域大小无关。

#### 网络：静默没有强度，也没有时间

`SilenceSyncPacket` 只承载「哪些区块是静的」。

客户端需要它的唯一理由是 `MisalignedEchoes` 里那一行：
静默区里不能有错位的回响。

协议版本因此从 2 升到 **3**——旧客户端连不上是对的，少了这个包它会继续播放回声。

---
### 3.14 v3.2.0：两场缺席与残片档案

#### 把「世界状态」做成纯函数

整个 3.x 的机制里只有一段逻辑**必须绝对正确**：把两个区块计数分类成主导权。
读错世界状态只是显示错，而分类错会让玩家拿到错的结局。

所以它是纯函数，且被逐个边界覆盖：

```java
public static Dominance classify(int infected, int silenced)
```

`snapshot(level)` 负责取数据，`classify` 负责判断。测试只调后者，
因此不需要构造一个被感染了 500 个区块的世界。

**为什么要有 `MIN_TERRITORY`**：静默区一激活就是约 28 个区块，而感染是慢慢爬的。
不设下限，第一台仪器会立刻让世界「静默主导」——而那时玩家其实什么都还没选。
下限是 24，正好卡在一次激活之下。

**为什么 `CONTESTED` 不能被硬归边**：40%~60% 之间两边都在长，谁也不让谁。
把它归到某一边，等于替玩家宣布了一个他还没做出的决定。

#### 结局快照必须在 Boss 倒下的那一刻

```java
WorldBalance.Snapshot balance = WorldBalance.snapshot(level);  // Reckoning.begin 里
```

清点是分步执行的，走完要好几十秒。如果在那之后才取世界状态，
玩家可以在清点期间跑去激活一台仪器来改结局——这一版就会从
「你做过什么」变成「你最后做了什么」。

#### 已读残片为什么用位掩码

13 段残片，固定的一小组：

| 方案 | 评价 |
| --- | --- |
| 字符串列表 | 载荷更大，且需要处理「部分同步」的中间态 |
| **int 位掩码** | 最小载荷；天然是**完整状态**，重复/乱序/并发都无害 |

代价是**位序必须两端一致**。位序取 `ModItems.fragments()` 的迭代顺序
（一个 `LinkedHashMap`，注册顺序），服务端编码、客户端解码都走它。

这个约定不会自己报错：两端顺序一旦不一致，档案只会静默显示错误的已读状态。
因此有 `fragmentMaskMatchesRegistryOrder` 这个断言——它检查第 0 段落在第 0 位、
最后一段落在最高位、重复读不改变掩码。

#### 档案为什么放在自绘界面里，用 TAB 而不是按钮

`MemoryCodexScreen` 是**纯自绘**的：它不调用 `super.render`，
因此原版的 `Button` 根本不会被画出来。加按钮需要重做渲染骨架。

一个按键能达到同样效果，且不破坏既有版面。TAB 在主提示**上方**单独一行，
因为主提示在某些语言里很长，挤一起会重叠。

#### 「读过」与「拥有」

档案记录的是「读过」，不是「拥有」。这不是实现方便，是设计：

- 残片可以被丢进箱子；
- 静默区里的龛会拒绝发放（v2.6.0）；
- 而「读过」不可逆。

一个文明留下的记录，其意义从来不在纸张上。

---
## 4. 渲染实现（Forge 1.20.6 的特殊情况）

### 4.1 GUI 覆层体系已被移除

**这是本项目最重要的技术发现。** 以下类在 Forge 50.2.10 的 jar 里**逐个核实均不存在**
（源码里只剩注释掉的声明）：

`IGuiOverlay`、`ForgeGui`、`RegisterGuiOverlaysEvent`、`RenderGuiEvent`

若照旧教程写覆层，会直接编译失败。因此：

| 需求 | 实际实现 |
| --- | --- |
| 全屏过渡（传送渐隐） | `RenderLevelStageEvent.Stage.AFTER_LEVEL` + `RenderSystem` 直绘四边形 |
| 侵蚀压迫感 | `ViewportEvent.ComputeFogColor` + `RenderFog` 改雾色与雾距 |
| 幻境屏幕 | 继承 `Screen`（这个没问题） |

**直绘的关键细节**（`ClientScreenEffects.drawFullscreenQuad`）：

- 用 `RenderSystem.getModelViewMatrix()` 的副本作变换，**不要**用 `event.getPoseStack().last().pose()`——
  后者在本环境返回类型不一致（会报 `找不到符号: 方法 last()`）。
- 顶点写在相机附近（z = -0.1）并临时关深度测试，避免被地形裁掉。
- 用 `Tesselator.getInstance().getBuilder()` + `buffer.begin(...)` + `Tesselator.end()`——
  本环境的 API 是这一套（**不是** 1.20.5+ 的 `begin(...)` 返回 `MeshData`）。

### 4.2 实体用几何体而非模型

`ShapeRenderer` 直接向 `VertexConsumer` 输出彩色立方体，因此亡魂与聚合体
**不需要模型文件与贴图**就能显示。

```java
consumer.vertex(pose.pose(), x, y, z)
    .color(argb).uv(0, 0)
    .overlayCoords(OverlayTexture.NO_OVERLAY)
    .uv2(LightTexture.FULL_BRIGHT)
    .normal(pose, nx, ny, nz)
    .endVertex();
```

渲染类型用 `RenderType.lightning()`——**加法混合、不采样贴图**，
因此没有贴图也能正常工作，视觉上接近「灵体发光」。

**升级为正式模型的路线**：新建 `ModelLayerLocation`，在
`EntityRenderersEvent.RegisterLayerDefinitions` 注册 `LayerDefinition`，
再把渲染器改为继承 `MobRenderer<T, M>`；届时才需要 `textures/entity/*.png` 按标准 UV 绘制。

### 4.3 TickEvent 的正确用法

1.20.6 起 `TickEvent.Phase` 与 `TickEvent(Phase)` 构造器标记 `forRemoval`。
**用子类**：

```java
@SubscribeEvent
public static void onClientTick(TickEvent.ClientTickEvent.Post event) { ... }   // ✅
@SubscribeEvent
public void onPlayerTick(TickEvent.PlayerTickEvent.Post event) { ... }          // ✅
```

不要写 `event.phase != TickEvent.Phase.END`。

### 4.4 渲染器不要每帧新建 Random

`PhantomRenderer` / `SilentAggregateRenderer` 把 `RandomSource` 作为**实例字段**，
而不是在 `render()` 里 `new Random()`。

---

## 5. 数据与资源

### 5.1 datagen 是唯一来源

方块状态与物品模型由代码生成，**`src/main/resources` 下的手写副本已删除**，
避免两处来源漂移。

```bash
./gradlew runData     # 输出到 src/generated/resources/
```

| Provider | 产物 |
| --- | --- |
| `ModBlockStateProvider` | `blockstates/*.json`、`models/block/memory_crystal.json`、`models/item/memory_crystal.json` |
| `ModItemModelProvider` | 其余 7 个 `models/item/*.json` |

`ExistingFileHelper` 由 `--existing src/main/resources` 初始化，因此
**引用了不存在的贴图时 datagen 会直接报错**——这是加新方块时最有用的一层保护。

> `processResources { exclude '.cache/**' }` 是必需的：datagen 会在输出目录写
> `.cache/` 作为增量标记，不排除就会打进 jar。

### 5.2 语言文件与校验

21 个语言文件，每个 59 个键。**修改后必须运行**：

```bash
python tools/check_lang.py
```

它校验：JSON 合法性、键集合与 `en_us` 完全一致、
`%s` / `%%` 占位符数量一致、记忆正文的字面量 `\n` 数量一致、`◈` 标记存在。

**为什么这个脚本是必需的**：翻译时把 `%s` 改成别的、或漏掉 `%%`，
客户端会在**运行时**崩溃（`UnknownFormatConversionException`），
而编译期完全看不出来。

### 5.3 音效必须是 Ogg Vorbis

**Minecraft 的 `SoundManager` 把事件路径硬编码为 `.ogg`。**
即使 `SoundEngine` 能解码 wav，`SoundManager` 也找不到它——实测放 wav 会留下
11 条 `File ... does not exist` 警告且**音效完全不播放**。

所以流程是：`SoundSynth.java` 生成 wav → ffmpeg 转 ogg → 放入 sounds 目录。

### 5.4 贴图由代码生成

`tools/make_textures.py` 用**纯 Python 标准库**手写 PNG（`zlib` + `struct`），
不依赖 Pillow。9 张 16×16 像素画。

**经验**：第一版全用字符网格手绘，走廊之钥的匙杆只有 1 像素宽、真理碎片糊成一条线、
虚空余烬被画布裁切。**16×16 下手绘网格精度不够**——对称图形（圆环、多边形）
应当用几何图元生成。脚本里为此实现了 `polygon` / `circle` / `ring` / `rect`。

---

## 6. 踩过的坑（按严重程度排序）

### 6.1 配置读取早于配置加载 → 抛异常

`ForgeConfigSpec.ConfigValue.get()` 在配置**尚未加载**时抛 `IllegalStateException`。
配置是在服务器加载配置阶段才就绪的，而 `runGameTestServer` 的世界 tick 更早。

**处理**：`ConfigHelper` 采取「先查 `isLoaded()`、再兜 `RuntimeException`」的双保险，
回退值显式写成与注册时相同的默认值。

> **排查记录**：最开始我以为是自己的配置读取有问题，加探针打出完整堆栈后发现
> 真正的来源是 `ForgeHooks.isLivingOnLadder` ——**Forge 自己的代码**。
> 详见 §7.2。`ConfigHelper` 作为防御性改动保留，但它不是那次崩溃的根因。

### 6.2 服务端加载客户端类 → 必崩

见 §3.2 规则一。**任何 `client` 包之外的代码都不得 `import` 客户端类型。**

### 6.3 客户端/服务端判断写反 → 核心链路断开

`MemoryCrystalBlock` 原本写的是 `if (level.isClientSide) return SUCCESS;`——
客户端直接返回、**从不发包**，于是整个记忆收集链路是断的。

正确方向：**客户端发包，服务端判定**。

### 6.4 数据包方向反转

`sendToServer` 原本用 `PacketDistributor.SERVER`，且由**服务端**调用。
正确：客户端 `CHANNEL.send(payload, PacketDistributor.SERVER.noArg())`。

### 6.5 维度数据缺字段 → 加载即崩

原 `noise_settings` 用旧版数值格式、缺 `vegetation` 字段；`dimension_type` 缺
`bed_works`/`has_raids`/`piglin_safe`/`respawn_anchor_works`；群系用了 1.20.6 已改名的
`precipitation`（现为 `has_precipitation` 布尔值）。

### 6.6 群系静默回退到平原

维度 JSON 的 flat `settings` 缺 `biome` 字段时，日志只给一条
`Unknown biome, defaulting to plains`，**不报错**——但水晶与废墟都不会生成。
**看到这条日志必须立刻修。**

### 6.7 构建缓存产生缺少 class 的坏 jar

见 §1.2。

### 6.8 Windows 不记录可执行位 → CI 失败

`git` 在 Windows 上不记录 POSIX 可执行位，Linux runner 报
`./gradlew: Permission denied`（exit 126）。

**处理**：`git update-index --chmod=+x gradlew`（索引模式 `100644` → `100755`），
同时 workflow 里改用 `bash gradlew`，双保险。

### 6.9 CI 上 gameTest 偶发不退出（v2.1.0 已定性）

**现象**：打 tag 那次的 `Run game tests` 挂了很久，而同一 commit 在主分支上很快通过。
**本机曾反复跑从未复现**（多次全过），一度只能加超时兜底。

**v2.1.0 定性的结果**：不是死锁，是**资源饥饿**。这台机器只有 4 个逻辑核，
当有残留的 Gradle daemon 或上一次被杀掉一半的测试服务器还在占 CPU 时，
测试服务器拿不到时间片、tick 严重落后，于是**进度条打印本身变成主要负载**
（一次运行累计 14 万行、9.7 MB 日志），形成正反馈。

清理掉残留 java 进程后，同一个提交 **17 秒跑完**。

另外 `--no-daemon` 会显著加剧这个问题：CI 里 Build 步骤用 `--no-daemon` 没问题，
但 gameTest 步骤用了它就会卡在进度条上，去掉后 10 秒跑完。
详见 §7.2 的「gameTest 会假挂起」。

### 6.10 `useItemOn` 的返回值类型在 1.20.5+ 变了

写「手持某物品右键方块」的交互时，容易照旧教程写成：

```java
@Override
protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                     BlockPos pos, Player player, InteractionHand hand,
                                     BlockHitResult hitResult) { ... }
```

**这在 1.20.6 编译不过**，报「方法不会覆盖或实现超类型的方法」。正确签名是：

```java
@Override
protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                                         BlockPos pos, Player player, InteractionHand hand,
                                         BlockHitResult hitResult) { ... }
```

要点：

- 返回类型是 `net.minecraft.world.ItemInteractionResult`，**不是** `InteractionResult`。
- 「我不管，交给默认处理」对应的常量是
  `ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION`
  （而不是 `InteractionResult.PASS`）。
- 不带物品的交互仍然是 `useWithoutItem`，返回 `InteractionResult`。
  两者签名不同，不要混淆。

用 `javap` 直接确认签名是最快的方式（本项目的惯例，见 §1 的注意事项）：

```powershell
javap -classpath <forge jar> net.minecraft.world.level.block.state.BlockBehaviour |
  Select-String useItemOn
```

---

## 7. 验证体系

### 7.1 六种命令，按成本递增

| 命令 | 覆盖范围 | 耗时 |
| --- | --- | --- |
| `gradlew compileJava` | 编译正确性 | ~20s |
| `python tools/check_lang.py` | 21 个语言文件的一致性 + **漏译检测** | ~1s |
| `gradlew build` | 编译 + 打包（含 datagen 产物） | ~1min |
| `gradlew runGameTestServer` | 服务端逻辑（15 项断言） | ~3min |
| `gradlew runData` | datagen provider 输出 | ~2min |
| `gradlew runServer` | 数据包加载、维度注册 | ~2min |
| `gradlew runClient` | 资源解析、渲染路径、音效 | ~5min |

**`runClient` 是覆盖面最广的一环**：它真实加载全部资源，
因此音效缺失、模型不可解析、渲染器抛异常都在这一步暴露。

### 7.2 gameTest 的环境限制（重要）

`gametest/BossGameTests.java` **刻意不调用 `entity.tick()`**，也不用 `helper.spawn()`。

原因：在 Forge 50.2.10 的测试服务器里，**任何会移动的 `LivingEntity` 在 tick 时都会抛异常**：

```
ForgeConfigSpec$ConfigValue.get
  <- ForgeHooks.isLivingOnLadder      （Forge 自己的代码）
  <- LivingEntity.onClimbable
  <- LivingEntity.tick
```

`ForgeHooks.isLivingOnLadder` 读取 `ForgeConfig.SERVER`，而**测试服务器不加载服务端配置**。
这是环境限制，与模组无关，真机不会发生。

因此测试只覆盖不依赖 tick 的逻辑：武器免疫、稳定性阶段推进、记忆库一致性、
方块放置、残片注册表一致性、属性注册。**凡是需要实体真正跑 tick 的行为，只能靠 `runClient` 实机验证。**

#### gameTest 会**假挂起**：先查是不是 CPU 被抢光了

这一条是 v2.1.0 花了很久才定性的，值得单独写下来。

**症状**：`runGameTestServer` 不退出，测试进度条 `[     ]` 无限重复，
`run/logs/latest.log` 每秒涨十几 MB（一次运行能到 10 MB 以上），
日志里偶尔出现：

```
Can't keep up! Is the server overloaded? Running 18575ms or 371 ticks behind
```

**看起来像**：测试死锁、新代码引入了阻塞、Forge 的 gameTest 框架有问题。

**实际原因**：这台机器只有 **4 个逻辑核**。当有残留的 Gradle daemon 或上一次
被杀掉一半的测试服务器进程还在占用 CPU 时，测试服务器拿不到时间片，
tick 严重落后——于是**进度条打印本身变成了主要负载**，
服务器更跟不上，形成正反馈。测试并没有死锁，它只是跑不动。

**所以步骤是**：

```powershell
# 1. 先看有没有残留的 java 进程
Get-Process java | Select-Object Id, CPU, WorkingSet64

# 2. 全部结束，再清掉上一次的运行目录（会话锁会阻止服务器启动）
Get-Process java | Stop-Process -Force
Remove-Item -Recurse -Force run\world, run\logs

# 3. 重新跑
.\gradlew.bat runGameTestServer --console=plain
```

清理之后同一次提交是 **17 秒跑完 7 项测试全绿**。

**同一个坑在 CI 上表现为 tag 运行失败、分支运行成功**——两次是同一个 commit，
差别只是 runner 当时的负载。CI 侧的缓解措施是不要把输出管进很慢的消费者，
并且**不要加 `--no-daemon`**（见 `.github/workflows/build.yml` 的注释）。

**教训**：在 4 核机器上，凡是「奇怪地卡住」的 Gradle 任务，
**先把残留 java 进程清一遍**，再开始怀疑代码。这比读日志快得多。

**gameTest 结构**：`@GameTest(template = "echoesofoblivion:empty")` 会去找
`data/echoesofoblivion/structures/empty.nbt`。原版没有 `minecraft:empty` 这个结构，
所以本项目自备一个——由 `tools/make_empty_structure.py` 生成
（纯 Python 手写 NBT + gzip，因为 Minecraft 侧用 `NbtIo.readCompressed` 读取）。

### 7.3 可以忽略的日志噪声

- `Missing sound for event: minecraft:item.goat_horn.play` —— 原版 1.20.6 自身缺的乐器音效
- `Assets URL ... uses unexpected schema` —— ForgeGradle 开发环境类路径提示
- `Ignoring duplicate module on SecureModuleFinder` —— LWJGL 多平台原生库
- `Configuration conflict: there is more than one oshi.properties` —— 依赖重复
- `[removal] ... has been deprecated` —— 见 §9.1

---

## 8. 开发工具（`tools/`）

| 文件 | 用途 |
| --- | --- |
| `SoundSynth.java` | 生成 8 个音效 wav（JDK `javax.sound`，无外部依赖） |
| `make_textures.py` | 生成 9 张像素画 PNG（纯标准库手写 PNG） |
| `make_empty_structure.py` | 生成 gameTest 用的空结构 NBT（纯标准库手写 NBT + gzip） |
| `check_lang.py` | 校验 21 个语言文件（**改语言后必跑**） |
| `cc0-assets/` | 已验证授权的 CC0 备用素材（含来源记录） |

**这三个生成器都不参与打包**，`build.gradle` 只纳入 `src/main/java`、
`src/main/resources`、`src/generated/resources`。

---

## 9. 已知技术债

### 9.1 三处 `forRemoval` 弃用调用

`EchoesOfOblivionMod.java` 第 31 / 48 / 49 行：

```java
FMLJavaModLoadingContext.get().getModEventBus();   // 31
ModLoadingContext.get().registerConfig(COMMON, Config.COMMON_SPEC);   // 48
ModLoadingContext.get().registerConfig(CLIENT, Config.CLIENT_SPEC);   // 49
```

**目前只是警告，编译与运行都正常。** 我尝试过迁移但没能确认 1.20.6 的稳定替代：
`ModLoadingContext.getActiveContainer()` 可用，但 `ModContainer` 上**没有**
`registerConfig`（只有 `addConfig(ModConfig)`，需要先手搓 `ModConfig` 实例）；
而且 FML 的 sources jar 里没有这些类的源码可供核对签名。

**建议**：等升级到 1.21.x 时一并处理；或在有源码的环境里核对
`ModLoadingContext` 的 `@Deprecated` 注解指向哪个方法。

### 9.2 实体贴图未使用

`textures/entity/phantom.png`（32×64）与 `silent_aggregate.png`（64×64）
仍是色块。因为自绘几何渲染**不采样它们**，所以不影响观感；
升级为 `MobRenderer` + 正式模型时才需要补上。

### 9.3 废墟的环境叙事（v2.1.0 / v2.3.0 已解决）

`RuinPileFeature` 在 v2.1.0 重写为**布局语法**（轴向生长、成段塌陷、等距柱列），
并在轴线端点放**残片龛**；`MonumentFeature` 的纪念碑现在生成**名字碑**
（`name_stele`，v2.3.0 可刻名）。

原条目担心的「名字碑没有落地」已经不存在。真正没做的只剩「桥墩」一类更细的
环境叙事物，而它们的价值低于成本。

### 9.4 共鸣只有提示，没有第二段文本

`PlayerProgress.isResonant()` 已实现判定，但幻境屏幕只显示一行「回响共鸣」提示。
**这是叙事上最值得补的一块**：目前玩家无法在游戏内拼出记忆之间的因果链。
（v2.0.0 起陆续加入的 13 段残片从侧面缓解了这一点——历史因果现在可以靠收集拼出来，
但**记忆之间**的共鸣文本仍然只有一行。）
方案与文案草案见 `docs/story-bible.md` §7.1。

### 9.5 ~~记忆卷轴是普通物品~~（已解决）

`memory_scroll` 已实现为记忆图鉴界面（`MemoryCodexScreen`），
支持阅读已见证的记忆、查看划掉的条目与侵蚀状态。

### 9.7 大多数语言把 corruption 与 infection 合并成了一个词

英文里这是**两个不同的机制**：

| 概念 | 含义 | 示例键 |
| --- | --- | --- |
| `corruption` | 玩家身上的侵蚀值 0~100 | `memory_vial.desc`：Relieves %s corruption |
| `infected` / `infection` | 镜像区块的地块状态 | `boss.need_infected`：This place is not yet infected |

而 21 个语言里，**只有 ru / uk 严格区分**（порча / заражено、псування / заражене）。
其余多数语言在两条线上用了同一个词根：

- `de_de`：Verderbnis / verderbt
- `ja_jp`：穢れ / 穢れて
- `ko_kr`：오염
- `fr_fr`：corruption / corrompu
- `es_es`：corrupción / corrompido

**这不是 v3.2.0 引入的**，而是从 v1.x 起逐步固化的历史译法。v3.2.0 的
`reckoning.tally` 沿用了各语言**既有的主导用词**，因此新键在每种语言内部是自洽的。

**如果要修**：需要为每个语言引入一对区分词（例如日语「穢れ」保留给侵蚀值，
地块状态改用「汚染」），并**同时**改动所有既有键，否则会造成新旧不一致。
这是一次独立的本地化工程，应当与内容版本分开做。

**已经记录在案**，而不是假装不存在：玩家在 v3.2.0 的清点里看到「已感染 / 已静默」
两个数字时，如果他的语言共用了一个词，他会把感染理解成另一种侵蚀——
语义上不算错（两者确实相关），但模糊了「地块」与「自身」的区别。
### 9.6 残片龛的发放依赖背包状态

`FragmentNicheBlock.takeNextFragment()` 靠**遍历背包**判断玩家还没有哪一段。
这在单次交互里是 O(12)，完全不是问题；但它有一个语义特性值得记住：
**玩家把残片存进箱子后，可以去下一个龛再拿一段**。

这是刻意的取舍——按进度存档判定会让丢掉的段落永久不可恢复，
而「丢了就能再拿」的坏处只是玩家可以多拿几份重复的文本。
两者相比，前者是死锁，后者只是冗余。

---

## 10. 修改指南（常见任务）

### 加一段新记忆

1. `MemoryRegistry.MEMORIES` 增加 `MemoryEntry`（索引即 ID，**不要插在中间**——
   进度位掩码按索引存储，插中间会让老存档错位）。
2. 语言文件为 21 个语言各加 3 个键（title / content / clue），跑 `check_lang.py`。
3. 若需要新的连接线索，同步更新其它条目的 `connectedClues`。
4. 注意 `MemorySyncPacket` 用 **32 位掩码**，因此记忆总数**上限 32**。

### 加一个新方块

1. `ModBlocks` 注册，`ModItems` 注册对应 `BlockItem`。
2. 在 `ModBlockStateProvider.registerStatesAndModels()` 加一行
   （`simpleBlockWithItem` 最省事）。
3. 贴图放到 `textures/block/`，**跑 `gradlew runData` 验证贴图存在**
   （不存在会直接报错，这正是想要的）。
4. 语言文件加 `block.echoesofoblivion.<name>`。

### 改侵蚀值曲线

`Config.corruptionGainRate`（自然增长/秒）；走廊内的额外增长在
`CorruptionEventHandler.onPlayerTick` 里硬编码为 +2；收集记忆的惩罚在
`ServerPacketHandler.onCrystalUse` 里为 +6；Boss 光环在
`SilentAggregateEntity.applyFearAura`（近 4 / 远 2）。

**改完记得同步 `PlayerProgress.MAX_CORRUPTION` 的假设**——
影子状态阈值（20/40/60/80）与雾的起始点（`CorruptionVisuals.FOG_ONSET = 0.35`）
都按 0~100 设计。

### 发布新版本

```bash
# 1. 改 build.gradle 的 version（格式 <模组版本>-mc<MC版本>-<加载器>）
# 2. 同步 mods.toml 的 version
# 3. 更新 CHANGELOG.md
git commit -am "..."
git tag v1.1.0-mc1.20.6-forge
git push origin main --tags
```

推 tag 后 `.github/workflows/build.yml` 会自动构建、跑测试、创建 Release 并附上 jar。
详见 `PUBLISHING.md`。
