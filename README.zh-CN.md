<div align="center">

# NoctoFabric Core

**面向 Minecraft `26.4.1` 的高性能模块化 RPG 与开放世界核心**  
*NoctoFabricMod.json • Fabric `0.20.1` 兼容 • Java `25` (FFM API) • Rust 堆外引擎 • Gradle `9.8.0` Kotlin DSL*  
*开发者：**Noctolisium Team** • 核心许可证：**MIT***

[English](README.md) | [Русский](README.ru.md) | **简体中文**

</div>

---

## 项目简介

**NoctoFabric** 是由 **Noctolisium Team** 开发的 MIT 开源多模块 Minecraft `26.4.1` 核心，专为大型 RPG 服务器、超大型开放世界地图、响应式剧情/Boss 状态机以及动作战斗与抽卡项目打造。

- **最小化 Fabric 依赖 + 100% 兼容 Fabric 模组：** 仅保留 `fabric-loader` 作为轻量启动桥接层，确保与 Sodium、Iris、Lithium、C2ME、Distant Horizons、Voxy 等 Fabric 模组完全兼容；同时使用自研稳定底层（`NoctoLifecycle`、`NoctoClientLifecycle`、`NoctoNetChannel`、`NoctoStateEngine`、`NoctoModLoader`）。
- **原生 `NoctoFabricMod.json` 模组格式：** 面向 NoctoFabric 的模组直接使用 **`NoctoFabricMod.json`**（无需 `fabric.mod.json`），自动从 `mods/` 与 `nocto-mods/` 加载入口点与 Mixin。
- **严格的核心与内容模组边界：** NoctoFabric **仅**承载底层引擎系统（Rust FFM 堆外计算、战斗/反应/护盾/失衡、响应式状态与触发器引擎、4 人小队、100% 键盘键位管理、空间区域、极速传送、副本维度、区域保护、多核并行、超分与画面设置、数据库）。具体角色、Boss、武器、任务、贴图与卡池均由独立内容模组实现。
- **完整单机支持与独立 Windows 安装器：** 每存档自动隔离 SQLite、免作弊客户端命令、可选 PostgreSQL/Supabase、自动 Java 回退，并提供原生 Windows 安装器 `NoctoFabric-installer-0.2.0-alpha.exe`（支持 Modrinth App、客户端与服务端）。

---

## 模块结构

| 模块 | 职责 |
| :--- | :--- |
| **`nocto-api`** | 公共 API：`NoctoEventBus`（`@SubscribeEvent`）、原生加载器接口（`NoctoModManifest`、`NoctoModContext`、`NoctoModInitializer`、`NoctoClientModInitializer`、`NoctoServerModInitializer`）、响应式状态 API（`StateScope`、`StateMachineDefinition`、`StateTriggerRule`、`StateEvents`）、可插拔战斗公式、小队、组合键、空间区域、图形与存储接口。 |
| **`nocto-core`** | Minecraft `26.4.1` 核心实现：自研底层（`NoctoLifecycle`、`NoctoClientLifecycle`、`NoctoNetChannel`）、`NoctoModLoader`（`NoctoFabricMod.json`）、`NoctoStateEngine` + `NoctoStateNet`、`NoctoNativeBridge`（Java 25 FFM）、终末地战斗管线、药水效果等级上限提升至 `1_000_000`、F3 品牌标识 `NoctoFabric`、设置界面独立 **`NoctoFabric...`** 按钮（兼容 Sodium）、`NoctoZoneEngine`、`NoctoPartyEngine`、键盘/设置界面、`NoctoParallelEngine`、`NoctoUpscalerRuntime`、SQLite/PostgreSQL 与 `/nocto` 命令。 |
| **`nocto-native`** | 原生 **Rust** 堆外引擎（`nocto_core.dll` / `libnocto_core.so` / `libnocto_core.dylib`），通过 Java 25 FFM API 调用：零 GC 伤害与 CSPRNG 抽卡计算、3D 碰撞箱（OBB/锥体/圆环）、空间区域查询（`zone.rs`）、Halton(2,3) 抖动与超分 DLL 检测。 |
| **`nocto-agent`** | 内置 ASM 9.8 的独立 Fat-JAR（`-javaagent:nocto-agent.jar`），用于启动前字节码增强。 |
| **`nocto-bootstrap`** | 独立服务端引导程序，自动配置 Java 25 ZGC + Compact Object Headers 并挂载 `nocto-agent`。 |
| **`nocto-installer`** | 跨平台 Swing/CLI 安装器，支持 **Modrinth App**（`.mrpack` 导出与直接安装）、**客户端** 与 **服务端**。 |
| **`nocto-installer-exe`** | 零外部依赖的 Rust Windows 图形安装器（`dist/NoctoFabric-installer-0.2.0-alpha.exe`），内嵌安装器 JAR 并自动检测 Java 25。 |

---

## 核心系统特性

### 1. 原生模组加载器（`NoctoFabricMod.json` + `NoctoModLoader`）
- **无需 `fabric.mod.json`：** 原生 NoctoFabric 模组仅需在根目录提供 `NoctoFabricMod.json`（兼容 `noctofabricmod.json` 与 `noctofabric.mod.json`）。
- **启动前扫描（`preLaunch`）：** 自动扫描 `mods/` 和 `nocto-mods/`，将纯 NoctoFabric JAR 加入 Knot 类路径、注册 Mixin 并调用对应入口点。
- **全面兼容 Fabric：** Sodium、Fabric API 等常规 Fabric 模组正常运行；可通过 `/nocto mods` 查看已加载的原生模组。

### 2. 模块化响应式状态与触发器引擎（`NoctoStateEngine`）
- **作用域（`StateScope`）：** `WORLD`、`INSTANCE`、`PLAYER`、`ENTITY`。
- **剧情触发、环境切换与 Boss 阶段：** 基于 `NoctoEventBus.CORE` 事件驱动（无血量规则时零战斗开销，递归保护最大 8 层），支持环境标签切换、血量阈值转阶段以及 `config/noctofabric/state_triggers/*.json` 声明式规则。
- **异步持久化与同步：** 自动保存至 `<world>/data/noctofabric_states.json` 并通过 `NoctoStateNet` 同步至客户端。

### 3. 战斗、元素反应、护盾、失衡与上限解除（明日方舟：终末地模型）
- **伤害类型：** `PHYSICAL (0)`、Arts（`HEAT=10`、`ELECTRIC=11`、`CRYO=12`、`NATURE=13`）、`AETHER (20)`、`TRUE_DAMAGE (99)`。
- **原生 `26.4.1` 数据组件：** `noctofabric:combat_stats`、`damage_element`、`rarity_tier`、`flight_grant`。
- **解除原版上限：** 将 `/effect` 与 `MobEffectInstance` 的效果等级上限从 `255` 提升至 **`1_000_000`**，配合 `AttributeCapConfig` 解除属性限制。
- **分类型无敌帧、防误踢与策略 SPI：** 可配置 i-frames、冲刺/飞行防踢、可替换战斗公式与 `/reload` 热重载。

### 4. 4 人英雄小队、100% 可视化键盘、Rust 区域与超分图形
- **4 人小队（`Ctrl+P` / `/noctoparty`）：** 服务端权威切人、内置 HUD（支持第三方模组一行关闭）、可视化编队与数据库持久化。
- **100% ANSI 键盘管理（`Ctrl+K` / `/noctokeys`）：** 104 键布局、组合键（`Ctrl`/`Shift`/`Alt`）与冲突高亮。
- **Rust 3D 碰撞箱与空间区域：** `AABB`/`SPHERE`/`CYLINDER` 区域与 `<world>/data/noctofabric_zones.json` 原子保存。
- **图形、超分、动态光源与模组浏览器：** 通过 `NoctoScreenRegistry` 在选项界面的 `GridLayout` 中原生嵌入 **`NoctoFabric...`**（`F8` / `/noctoui`）与 **`Моды (N)...`**（`/noctomods`，经典双栏模组列表，同时展示 NoctoFabric 与 Fabric 模组），不劫持原版或 Sodium 视频设置；内置默认开启的零服务端开销**动态光源引擎**（`NoctoDynamicLightsEngine`）。
- **大规模内容、工厂网络、打击感与 Dev 调试：** `NoctoMachineEngine`（空闲 0 CPU 休眠）+ `NoctoNetworkGraph`、`NoctoWeaponRegistry`、`NoctoStructureStreamer`（1.5 ms/tick 分帧粘贴）、`NoctoScheduler`/`NoctoCooldowns`、`NoctoCombatFeel`（Hitstop/镜头震动/3D 预警圈）以及 `/noctodev`、`/nocto scale`、`/nocto feel`。
- **资源自动挂载、内存优化、EAR 与个人战利品箱：** `NoctoModResourcePackProvider`、`NoctoMemoryOptimizer`、远距生物 AI 降频（EAR，Boss/NPC 免疫）、3.5 格掉落物合并（`NoctoDropMergeEngine`）及每玩家独立战利品箱（`NoctoInstancedLootEngine`）。
- **声明式界面/按钮定制（`NoctoScreenRegistry`）与解锁加载过场动画（`NoctoLoadingCutsceneEngine`）：** 内容模组无需 Mixin 即可通过 `NoctoBuilders.screenButton()` / `screenModifier()` 在任意界面添加、隐藏或重命名按钮；默认保持 100% 原版加载界面，整合包或模组可通过 `NoctoBuilders.loadingCutscene()` 或 `config/noctofabric_loading_cutscene.json` 接管游戏启动（`LoadingOverlay`）及世界/维度加载过场动画。

---

## 常用命令与快捷键

| 命令 / 快捷键 | 说明 |
| :--- | :--- |
| `/nocto status` | 核心遥测：Rust FFM、数据库、GC、内存、护甲模式与多核统计。 |
| `/nocto mods` | 查看从 `NoctoFabricMod.json` 加载的原生模组列表。 |
| `/nocto state get\|set\|clear\|list\|env\|rules\|reload` | 管理响应式状态、环境标签与 JSON 触发规则。 |
| `/nocto profile` | 实时分维度 TPS/MSPT 性能分析器。 |
| `/nocto zone create\|remove\|list\|here\|save\|reload` | 管理 Rust 空间区域。 |
| `/noctoparty [ui\|set\|swap\|info]`（`Ctrl+P`） | 客户端 4 人小队界面与单人免作弊管理命令。 |
| `/noctokeys`（`Ctrl+K`） | 打开 100% ANSI 可视化键盘键位管理器。 |
| `/noctoui`（`F8` 或 `NoctoFabric...` 按钮） | 打开超分、粒子、图形、动态光源与 HUD 设置界面。 |
| `/noctomods`（`Моды (N)...` 按钮） | 打开双栏 NoctoFabric / Fabric 模组列表界面。 |
| `/noctocutscene [preview\|reload\|toggle]` | 预览、热重载 JSON 配置或开关加载过场动画。 |
| `/nocto skill` / `/nocto gacha` / `/nocto tp` / `/nocto instance` / `/nocto worldmode` | 技能树、抽卡、跨维传送、副本与地图保护测试命令。 |

---

## 从源码构建

### Windows CMD（一键构建）
```bat
cd /d D:\NoctoFabric
build-core.bat
```
自动编译 `nocto-native`（`nocto_core.dll`），使用 **Gradle 9.8.0 Kotlin DSL** 构建全部模块，并生成 `dist\NoctoFabric-installer-0.2.0-alpha.exe`。

### 手动构建（跨平台）
```bash
cd nocto-native && cargo build --release && cd ..
./gradlew build
```

---

## 开发者与许可证

- **开发者：** Noctolisium Team（`https://github.com/noctolisium-cell`、`noctolisium@gmail.com`）
- **核心许可证：** [MIT License](LICENSE)
