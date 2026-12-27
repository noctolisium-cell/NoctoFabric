# NoctoFabric Core

**High-Performance Modular RPG & Open-World Core for Minecraft `26.4.1`**  
*NoctoFabricMod.json • Fabric `0.20.1` Compat • Java `25` (FFM API) • Rust Off-Heap Engine • Gradle `9.8.0` Kotlin DSL*  
*Developed by **Noctolisium Team** • Core License: **MIT***  
*Public Maven: `https://noctolisium-cell.github.io/maven/`*

**English** | [Русский](README.ru.md) | [简体中文](README.zh-CN.md)

---

## Overview

**NoctoFabric** is a public-release, MIT-licensed, multi-module Minecraft `26.4.1` core by **Noctolisium Team** built for large-scale RPG servers, custom open-world maps, reactive story/boss state machines, and action-combat/gacha projects.

- **Zero `fabric-api` Dependency + 100% Fabric Mod Compatibility:** NoctoFabric runs entirely on its own standalone **`NoctoFabricAPI`** with zero `fabric-api` required, keeping `fabric-loader` only as a lightweight bootstrap layer so Sodium, Iris, Lithium, C2ME, Distant Horizons, and Voxy work out of the box.
- **Native `NoctoFabricMod.json` Format & Declarative `.noctopatch` Patches:** Content mods ship **`NoctoFabricMod.json`** (no `fabric.mod.json` required) and load automatically from `mods/` and `nocto-mods/` with entrypoints, Mixins, `assets/`/`data/`, and `.noctopatch` bytecode patches.
- **Vanilla Combat & Armor by Default:** Out of the box, `config/noctofabric.toml` keeps **vanilla damage** (`enable_core_damage_overhaul = false`, `remap_vanilla_damage_types = false`) and **vanilla armor** (`defense_mode = "vanilla_bridge"`) enabled so maps and vanilla worlds stay balanced until a modpack or mod opts into the RPG combat overhaul.
- **Full Singleplayer Support & Native Windows Installer:** Automatic per-world SQLite bypass, cheat-free client commands with native `26.4.1` Tab-completion, optional PostgreSQL/Supabase SPI, automatic Java fallback when the Rust DLL is absent, and a standalone Windows installer `dist/NoctoFabric-installer.exe` (Modrinth App, Client, Server).
- **Developer & Mapmaker Guide:** See [`docs/MODDING_GUIDE.md`](docs/MODDING_GUIDE.md).

---

## Modules

| Module | Role |
| :--- | :--- |
| **`nocto-loader`** | Standalone `NoctoFabricMod.json` manifest loader (entrypoints, dependency resolution, `accessWidener`, resources). |
| **`nocto-patch`** | Declarative ASM `.noctopatch` bytecode patch engine (inject fields/methods without writing Mixin classes). |
| **`nocto-api`** | Public API: `NoctoEventBus` (`@SubscribeEvent`), `NoctoBuilders`, native mod loader interfaces, reactive state API, pluggable combat formulas, party, keybinds, spatial zones, UI screen registry, graphics, and storage (`NoctoStorageProvider`). |
| **`nocto-core`** | Minecraft `26.4.1` core implementation on `NoctoFabricAPI` (zero `fabric-api`): `NoctoModLoader`, `NoctoStateEngine`, `NoctoNativeBridge` (Java 25 FFM), opt-in Endfield combat/reaction/defense pipelines (vanilla by default), `NoctoFabric` F3 brand, **`NoctoFabric...`** & **`Моды (N)...`** buttons in `OptionsScreen`, `NoctoZoneEngine`, `NoctoPartyEngine`, `NoctoKeyboardScreen`, `NoctoSettingsScreen`, `NoctoModsScreen`, `NoctoParallelEngine`, `NoctoUpscalerRuntime`, SQLite/PostgreSQL storage, and `/nocto` commands. |
| **`nocto-native`** | Native **Rust** off-heap library (`nocto_core.dll` / `libnocto_core.so` / `libnocto_core.dylib`) called via Java 25 FFM API: zero-GC damage & gacha CSPRNG math, 3D hitbox geometry queries (OBB, Cone, Ring), spatial zone point queries (`zone.rs`), Halton(2,3) jitter, and Win32 runtime DLL prober for upscalers. |
| **`nocto-agent`** | Standalone fat `-javaagent:nocto-agent.jar` with bundled ASM 9.8 for pre-launch bytecode instrumentation and `.noctopatch` execution. |
| **`nocto-bootstrap`** | Standalone dedicated server launcher that auto-configures Java 25 ZGC + Compact Object Headers (Project Lilliput) and attaches `nocto-agent`. |
| **`nocto-installer`** | Cross-platform Swing/CLI installer with **Modrinth App** (`.mrpack` export + direct profile install), **Client (Launcher)**, and **Server** tabs (installs core & agent into `noctofabric-core/`, keeping `mods/` clean). |
| **`nocto-installer-exe`** | Zero-crate Rust Windows GUI wrapper (`dist/NoctoFabric-installer.exe`) that embeds the latest installer JAR and auto-detects Java 25. |

---

## Key Core Systems

### 1. Native Mod Loader (`NoctoFabricMod.json` + `NoctoModLoader`)
- **No `fabric.mod.json` Required:** Native NoctoFabric mods ship only `NoctoFabricMod.json` (also accepts `noctofabricmod.json` and `noctofabric.mod.json`).
- **Pre-Launch Discovery:** `NoctoModLoader` scans `mods/` and `nocto-mods/` during `preLaunch`, adds pure NoctoFabric JARs to the Knot classpath, registers their Mixins, and invokes `NoctoModInitializer`, `NoctoClientModInitializer`, and `NoctoServerModInitializer`.
- **Full Fabric Compatibility:** Standard Fabric mods (Sodium, Fabric API, etc.) continue loading normally. List loaded native mods in-game with `/nocto mods`.

### 2. Modular Reactive State & Event Engine (`NoctoStateEngine`)
- **Scopes (`StateScope`):** `WORLD`, `INSTANCE`, `PLAYER`, and `ENTITY`.
- **Story Triggers, Environment Switching & Boss Phases:** Driven reactively over `NoctoEventBus.CORE` with a zero-overhead combat fast-path when no HP rules exist and a recursion guard (max depth 8). Supports environment tags, HP-threshold phase transitions, and declarative JSON rules in `config/noctofabric/state_triggers/*.json`.
- **Persistence & Sync:** Async JSON persistence in `<world>/data/noctofabric_states.json` and client sync via `NoctoStateNet`.

### 3. Combat, Reactions, Shields, Stagger & Uncapped Limits (Arknights: Endfield Model)
- **Damage Types:** `PHYSICAL (0)`, Arts (`HEAT=10`, `ELECTRIC=11`, `CRYO=12`, `NATURE=13`), `AETHER (20)`, and `TRUE_DAMAGE (99)`.
- **Native `26.4.1` Data Components (`NoctoDataComponents` + `NoctoEquipmentSync`):** `noctofabric:combat_stats`, `damage_element`, `rarity_tier`, and `flight_grant`.
- **Uncapped RPG Limits:** Lifts the vanilla effect amplifier cap (`/effect` & `MobEffectInstance`) from `255` to **`1_000_000`** alongside `AttributeCapConfig` for HP/Armor/ATK.
- **Per-Type i-frames, Smart Movement Anti-Kick & Strategy SPI:** Configurable per-damage-type i-frames, anti-kick for dashes/flight, pluggable `DamageFormula`/`StaggerFormula`/`ReactionTable`, and hot `/reload`.
- **Reactions, Multi-Layer Shields & Stagger:** `NoctoReactionEngine` + `NoctoDefenseEngine` (priority timed shields + Stagger Break `1.30x` vulnerability).

### 4. 4-Hero Party System, Built-in HUD & Visual Party Screen
- **Server-Authoritative 4-Hero Swap (`NoctoPartyEngine` + `NoctoPartyNet`):** 4 hero slots (`0..3`) with per-hero HP/energy persistence, global & per-slot cooldowns, and `PreHeroSwapEvent` / `PostHeroSwapEvent`.
- **Built-in Configurable HUD (`NoctoPartyHudOverlay` + `NoctoHudConfig`):** Native `26.4.1` `HudElementRegistry` overlay (`Alt+1..4`), suppressible in one line via `NoctoHudConfig.suppressPartyHudByMod("my_ui_mod")`.
- **Visual Party Screen (`NoctoPartyScreen`):** **`Ctrl+P`** or `/noctoparty ui` for switching and reordering slots (`←` / `→`) with SQLite/PostgreSQL persistence.

### 5. Visual 100% ANSI Keyboard Keybind Manager (`NoctoKeybindRegistry` + `NoctoKeyboardScreen`)
- **104-Key ANSI Layout (`Ctrl+K` / `/noctokeys`):** Full F-row, main block, navigation cluster, arrows, and Numpad.
- **Single Keys & Chords (`KeyChordBind`):** Supports `Ctrl`, `Shift`, and `Alt` combinations with category filters and real conflict detection.

### 6. Rust Off-Heap 3D Hitboxes & Spatial Map Zones (`NoctoHitboxEngine` + `NoctoZoneEngine`)
- **3D Hitboxes:** Zero-GC off-heap `findInObb`, `findInCone`, and `findInRing` via Java 25 FFM (with Java fallback).
- **Spatial Map Zones (`zone.rs`):** `AABB`, `SPHERE`, and `CYLINDER` shapes with flags (`SAFE_ZONE`, `NO_PVP`, `NO_BLOCK_BREAK`, `NO_BLOCK_PLACE`, `NO_MOB_SPAWN`, `BOSS_ARENA`, `HEAL_AURA`, `FLIGHT_ALLOWED`), `ZoneEnterEvent` / `ZoneLeaveEvent`, and atomic `<world>/data/noctofabric_zones.json` persistence.

### 7. Open-World Infrastructure, Graphics, Dynamic Lights & Sodium Compatibility
- **Massive World Infrastructure:** `NoctoFastTeleport`, `NoctoInstanceManager`, `.mca` protection (`READ_ONLY` / `COPY_ON_WRITE`), per-dimension CPU parallelism (`NoctoParallelEngine`), boss tracking (`/nocto track`), and MSPT profiler (`/nocto profile`).
- **Built-in Dynamic Lighting (`NoctoDynamicLightsEngine` + `NoctoDynamicLightRegistry`, enabled by default):** Zero server overhead, supports handheld items in both hands, dropped items, burning entities, any glowing custom blocks, and elemental RPG weapon glow (`noctofabric:damage_element` / `weapon_archetype`). Configurable in `NoctoSettingsScreen` (`FANCY` / `FAST` / `REALTIME` / `OFF`).
- **Core Settings (`NoctoSettingsScreen`) & Forge-Style Mod Browser (`NoctoModsScreen`):** Natively inserted into `OptionsScreen`'s `GridLayout` right below `Video Settings...` / `Controls...` via `NoctoScreenRegistry` (without hijacking vanilla or Sodium video settings). `NoctoSettingsScreen` (`F8` / `/noctoui`) covers DLSS, FSR 1–4, XeSS, Frame Gen, particles, fog, dynamic lighting & cutscenes; `NoctoModsScreen` (`/noctomods`) lists both `[N]` NoctoFabric and `[F]` Fabric mods with filters and a `mods/` folder shortcut.

### 8. Content Scale, UI Customization & Unlocked Loading Cutscenes
- **Adaptive Sleepable Machine Scheduler (`NoctoMachineEngine`) & Cached Factory Graph (`NoctoNetworkGraph`):** Idle machines sleep at 0 CPU; Energy/Fluid/Signal networks rebuild topology only on node add/remove and solve entire networks in a single math step per tick.
- **Flyweight Weapon Registry (`NoctoWeaponRegistry`), `NoctoStructureStreamer` & `NoctoScheduler`/`NoctoCooldowns`:** Power thousands of JSON weapons (`data/<ns>/nocto_weapons/*.json`), budgeted multi-tick pasting (1.5 ms/tick), and auto-cleaned per-entity cooldowns/timers.
- **Combat Feel (`NoctoCombatFeel`) & Visual Dev Overlay (`/noctodev`, `/nocto scale`, `/nocto feel`):** Server-driven Hitstop, Camera Shake, FOV kick, 3D attack telegraphs (`CIRCLE`/`CONE`/`BOX_LINE`/`RING`), live Dev HUD + 3D zone outlines, and `BlockState` auditor.
- **Full `NoctoFabricMod.json` Assets/Data, Memory Deduplication, EAR & Instanced Loot:** `NoctoModResourcePackProvider`, `NoctoMemoryOptimizer`, Entity Activation Range (`EntityActivationRangeMixin` with boss/NPC immunity), 3.5-block drop merging (`NoctoDropMergeEngine`), and per-player instanced loot chests (`NoctoInstancedLootEngine`).
- **Declarative Screen & Button Customization (`NoctoScreenRegistry` + `NoctoScreenHookEngine`):** Content mods insert buttons into `GridLayout` (`OptionsScreen`) or screen corners (`TitleScreen`, `PauseScreen`, or any custom screen) and hide/rename existing vanilla buttons via `NoctoBuilders.screenButton()` / `screenModifier()` with zero Mixins.
- **Unlocked Loading Cutscenes (`NoctoLoadingCutsceneEngine` + `StartupCutsceneOverlayMixin`):** 100% vanilla by default; modpacks and content mods can take over even the initial startup splash (`GAME_STARTUP` / `RESOURCE_RELOAD` on `LoadingOverlay`) and world/dimension loads (`WORLD_JOIN` / `DIMENSION_CHANGE`) via `NoctoBuilders.loadingCutscene()`, `config/noctofabric_loading_cutscene.json`, or a custom `LoadingCutsceneRenderer`.

---

## Quick Start for Content Mod Developers

### 1. Create `src/main/resources/NoctoFabricMod.json`
```json
{
  "schemaVersion": 1,
  "id": "my_content_mod",
  "version": "1.0.0",
  "name": "My Content Mod",
  "description": "Content mod built on NoctoFabric Core",
  "authors": ["Noctolisium Team"],
  "license": "All-Rights-Reserved",
  "noctoApi": ">=0.3.0-beta",
  "minecraft": "~26.4.1",
  "entrypoints": {
    "main": ["com.example.MyModMain"],
    "client": ["com.example.MyModClient"]
  },
  "mixins": ["my_content_mod.mixins.json"]
}
```

### 2. Implement `NoctoModInitializer`
```java
public final class MyModMain implements NoctoModInitializer {
    @Override
    public void onNoctoInit(NoctoModContext ctx) {
        NoctoEventBus.CORE.register(new MyListeners());
        // Vanilla armor (VANILLA_BRIDGE) and vanilla damage are enabled by default.
        // RPG modpacks can opt in with one line:
        // NoctoCombatConfig.useAttributeArmor();
        NoctoWorldProtectionConfig.setMode("minecraft:overworld", WorldPersistenceMode.COPY_ON_WRITE);
        NoctoHudConfig.suppressPartyHudByMod("my_custom_ui_mod");
    }
}
```

Full step-by-step developer & mapmaker guide (Gradle, `NoctoFabricAPI`, commands, HUD, screen buttons, `.noctopatch`, datapacks): **[`docs/MODDING_GUIDE.md`](docs/MODDING_GUIDE.md)**.

---

## Commands & Default Keybinds

| Command / Keybind | Description |
| :--- | :--- |
| `/nocto status` | Core telemetry: Rust FFM, storage backend, GC, RAM, defense mode, and `NoctoParallelEngine`. |
| `/nocto mods` | List native mods loaded from `NoctoFabricMod.json`. |
| `/nocto patch [stats\|list\|reload]` | Inspect `-javaagent` status, loaded `.noctopatch` rules, or hot-reload patches. |
| `/nocto state get\|set\|clear\|list\|env\|rules\|reload` | Manage reactive states, environment tags, and JSON trigger rules. |
| `/nocto profile` | Live TPS/MSPT profiler across dimensions and CPU workers. |
| `/nocto track "<entityId>" <chunks>` | Set extended world-boss tracking range (in chunks). |
| `/nocto zone create\|remove\|list\|here\|save\|reload` | Manage Rust spatial zones (`<world>/data/noctofabric_zones.json`). |
| `/nocto party set\|swap\|info` | Manage 4-hero party on servers. |
| `/noctoparty [ui\|set\|swap\|info]` (`Ctrl+P`) | Client-side 4-hero Party Screen & cheat-free local world commands. |
| `/noctokeys` (`Ctrl+K`) | Open the 100% ANSI visual keyboard keybind & conflict manager. |
| `/noctoui` (`F8` or `NoctoFabric...` button) | Open the Upscaler, Particles, Graphics, Dynamic Lights & HUD settings UI. |
| `/noctomods` (`Моды (N)...` button) | Open the two-pane Forge-style NoctoFabric + Fabric mod list screen. |
| `/noctocutscene [preview\|reload\|toggle]` | Preview, hot-reload JSON config, or toggle custom loading cutscenes. |
| `Alt+1` … `Alt+4` | Instant swap between heroes `#1`–`#4` (rebindable via `/noctokeys`). |
| `/nocto skill ...` / `/nocto gacha ...` | Test class skill trees and server-authoritative gacha rolls. |
| `/nocto tp` / `/nocto instance` / `/nocto worldmode` | Fast teleports, runtime instances, and `.mca` region protection. |
| `/nocto damage` / `/nocto shield` / `/nocto stagger` / `/nocto hitbox` | Test Endfield combat, multi-layer shields, Stagger Break, and Rust 3D hitboxes. |

---

## Recommended JVM Flags (Java 25)

```text
-XX:+UseCompactObjectHeaders
-XX:+UseZGC
-XX:+ZUncommit
-XX:ZUncommitDelay=15
--enable-native-access=ALL-UNNAMED
-javaagent:nocto-agent.jar
```

---

## Building from Source

### Windows CMD (One-Command Build)
```bat
cd /d D:\NoctoFabric
build-core.bat
```
Compiles `nocto-native` (`nocto_core.dll`) via Cargo, runs `gradlew.bat build` using **Gradle 9.8.0 Kotlin DSL**, and automatically builds `dist\NoctoFabric-installer-<version>.exe`.

> **Note:** Build the hybrid Rust + Java core via Windows CMD (`build-core.bat`), not IntelliJ IDEA's Build button. Pure-Java mods built against our Maven can be built normally in IntelliJ IDEA.

### Manual Build (Cross-Platform)
```bash
# 1. Build Rust native engine (optional — Java fallback works automatically)
cd nocto-native && cargo build --release && cd ..

# 2. Build all Java modules (Gradle 9.8.0, Java 25)
./gradlew build
```

---

## Author & License

- **Developer:** Noctolisium Team (`https://github.com/noctolisium-cell`, `noctolisium@gmail.com`)
- **Core License:** [MIT License](LICENSE)