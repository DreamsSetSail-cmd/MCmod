# mc/1.21.1 移植状态：**已尝试，被环境阻塞**

本分支是 1.21.1 目标的移植工作区。它**不是**一个可用的发布分支，
也不应被合并进 `main`。

## 已完成

- `gradle.properties`：`mc_version=1.21.1`、`forge_version=1.21.1-52.1.2`
- `mods.toml`：`versionRange="[1.21,1.21.2)"`
- 确认 Forge 1.21.1 的稳定版本为 **52.1.2**（maven 元数据可读）
- 确认 ForgeGradle **7.0.41** 能装配 1.21.1 的 mavenizer 任务

## 阻塞点（环境，非代码）

`maven.minecraftforge.net` 在这台机器上**可读元数据、不可下制品**：

| 请求 | 结果 |
| --- | --- |
| `maven-metadata.xml` | ✅ 8.4s 成功 |
| `forge-1.21.1-52.1.2.pom` | ❌ 25s 超时，0 字节 |
| `forge-1.21.1-52.1.2-userdev.jar` | ❌ 120s 超时 |

已用镜像（bmclapi）把 5 个直接制品补齐进 mavenizer 缓存并通过 SHA1 校验
（userdev / sources / universal / installer / pom），错误因此从
「下载挂起」推进到：

```
IllegalArgumentException: Invalid Patcher Dependency:
  net.minecraftforge:forge:1.21.1-52.1.2:userdev - Error reading config
```

原因：userdev 的 `config.json` 还声明了 **39 个间接依赖**，其中最关键的
`de.oceanlabs.mcp:mcp_config:1.21.1-20240808.132146@zip` 与
`net.minecraftforge:binarypatcher:1.2.0:fatjar` 同样位于该主机。

mcmaven 没有暴露可配置的镜像仓库（扫描其 jar 未发现 `mcmaven.*` 系统属性，
FG 也未提供 `repos` 覆盖），因此无法把它指向镜像。

## 恢复移植的两种办法

1. **在网络允许的环境里做**（推荐）：任何能正常下载 Forge 制品的机器上，
   本分支只需 `./gradlew build` 就会进入正常的编译错误循环。
2. **离线预热**：把上述 39 个坐标从镜像逐个下载到 mavenizer 缓存
   （路径形如
   `~/.gradle/caches/minecraftforge/forgegradle/mavenizer/caches/maven/<Repo>/<group>/<artifact>/<version>/`），
   并保证 `.sha1` 与官方一致。工作量大但可自动化。

## 下一步（按顺序）

1. 让工具链能解析 1.21.1 的 userdev → 跑 `gradlew compileJava`。
2. 处理编译错误，按 `docs/version-support.md` §5「墙 A」的清单：
   入口类构造、配置注册、`DistExecutor`、`SavedData.Factory`。
3. 通过 §6 的四项验证之后，才可以在 README 里声明支持 1.21.1。