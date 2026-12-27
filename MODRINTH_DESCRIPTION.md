# NoctoFabric Core

**Modular RPG, Open-World, and Factory core library for Minecraft `26.4.1` (Fabric).**  
Built by **Noctolisium Team** under the **MIT License**.

[Source Code (GitHub)](https://github.com/noctolisium-cell)

---

## What NoctoFabric Does

NoctoFabric is a core and library mod designed for RPG servers, custom open-world modpacks, and content mods built on Minecraft `26.4.1`. It keeps `fabric-loader` as a lightweight launch layer so standard Fabric mods (such as Sodium, Iris, Lithium, and Fabric API) remain fully compatible.

### Core Systems Included
- **Native `NoctoFabricMod.json` Mod Loader:** Loads native NoctoFabric content mods from `mods/` and `nocto-mods/` with automatic `assets/` & `data/` resource mounting, dependency ordering, Mixins, and AccessWideners alongside standard Fabric mods.
- **Built-in Mods Browser & Settings:** Adds a Forge-style two-panel Mods screen (`/noctomods`) and a dedicated `NoctoFabric...` settings button in Options (without hijacking Video Settings or Sodium).
- **Declarative Screen & Button Hook API (`NoctoScreenRegistry`):** Lets content mods inject buttons into `OptionsScreen` (`GridLayout`) or anchor/hide/rename buttons on any screen without writing custom Mixins.
- **Unlocked Loading Cutscenes (`NoctoLoadingCutsceneEngine`):** Keeps Minecraft's startup and world-loading screens **100% vanilla by default**, while allowing modpacks and content mods to replace `LoadingOverlay` (game startup & resource reload) and `LevelLoadingScreen` with custom slides, frame animations, or custom renderers.
- **RPG, Combat & Factory Engine:** Reactive state & trigger engine (`NoctoStateEngine`), elemental reactions, multi-layer shields & stagger, 4-hero party system, spatial zones, dynamic lights (enabled by default), uncapped effect amplifiers (up to `1,000,000`), machine & network graph frameworks, and fluent Java builders (`NoctoBuilders`).
- **Optional Rust FFM Native Acceleration (`nocto-native`):** Uses Java 25's Foreign Function & Memory (FFM) API to accelerate off-heap combat/geometry/gacha math on Windows (`nocto_core.dll`). On Linux, macOS, or any environment where the native library is unavailable, NoctoFabric seamlessly falls back to a **100% Pure-Java implementation**.

---

## Why Download NoctoFabric?

- **For Players:** Required dependency for NoctoFabric-based RPG and open-world mods, plus built-in dynamic lights, a clean Mods browser, and performance/memory optimizations out of the box.
- **For Modpack Authors:** Customize game startup and world-loading screens with atmospheric cutscenes, configure state triggers via JSON, and keep full compatibility with Fabric performance mods.
- **For Mod Developers:** Build RPG, factory, or story mods quickly with `NoctoBuilders` instead of writing boilerplate networking, screen mixins, or state persistence.

---

## Important Information Before Downloading

- **Requirements:** Minecraft `26.4.1`, **Java 25+**, **Fabric Loader `0.20.1`+**, and **NoctoFabricAPI** (required; **zero Fabric API needed**, while remaining compatible with Fabric mods like Sodium, Iris, and Lithium).
- **Environment:** Works on both **Client** and **Server** (`environment: *`). Singleplayer worlds use local SQLite automatically; dedicated servers can optionally configure PostgreSQL.
- **Privacy & Network:** No telemetry, no analytics, and no automatic remote uploads. Network connections occur only when a server administrator explicitly configures an external PostgreSQL database.
- **Native Binary Transparency:** The full Modrinth release bundles `nocto_core.dll` compiled directly from the open-source Rust crate (`nocto-native/`) in our public GitHub repository so it can be independently verified and rebuilt. A `-purejava` edition without native binaries is also available.
- **Vanilla-First Behavior:** Vanilla combat damage, vanilla armor (`VANILLA_BRIDGE`), and vanilla loading screens are active by default so unconfigured worlds and maps stay balanced until a modpack or mod opts into RPG combat or custom cutscenes.
