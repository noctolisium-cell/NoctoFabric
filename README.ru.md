<div align="center">

# NoctoFabric Core

**Высокопроизводительное модульное RPG-ядро для Minecraft `26.4.1`**  
*NoctoFabricMod.json • Fabric `0.20.1` Compat • Java `25` (FFM API) • Нативный Rust Off-Heap движок • Gradle `9.8.0` Kotlin DSL*  
*Разработчик: **Noctolisium Team** • Лицензия ядра: **MIT***

[English](README.md) | **Русский** | [简体中文](README.zh-CN.md)

</div>

---

## О проекте

**NoctoFabric** — публичное мультимодульное ядро Minecraft `26.4.1` под лицензией **MIT** от **Noctolisium Team** для масштабных RPG-серверов, огромных предсобранных карт и проектов с экшен-боёвкой, сюжетными триггерами и гачей.

- **Ноль зависимости от `fabric-api` + 100% совместимость с Fabric-модами:** NoctoFabric работает полностью на собственной библиотеке **`NoctoFabricAPI`** без установки `fabric-api`, используя `fabric-loader` только как минимальный слой запуска, чтобы Sodium, Iris, Lithium, C2ME, Distant Horizons и Voxy продолжали работать штатно.
- **Свой формат модов `NoctoFabricMod.json` и декларативные патчи `.noctopatch`:** Контент-моды описываются через **`NoctoFabricMod.json`** (без `fabric.mod.json`) и загружаются из `mods/` и `nocto-mods/` вместе с точками входа, миксинами, `assets/`/`data/` и байткод-патчами `.noctopatch`.
- **Ванильный баланс по умолчанию (без сюрпризов на старте):** По умолчанию в `config/noctofabric.toml` включены **ванильный урон** (`enable_core_damage_overhaul = false`, `remap_vanilla_damage_types = false`) и **ванильная броня** (`defense_mode = "vanilla_bridge"`), чтобы без балансных правок картоделов и мододелов не возникало дисбаланса. RPG-модель урона, стихийные реакции и атрибутная броня включаются одной строкой в конфиге или через API.
- **Полная работа в одиночке и свой установщик:** Автоматический изолированный SQLite на каждый локальный мир, клиентские команды без читов с нативным Tab-дополнением `26.4.1`, опциональный PostgreSQL/Supabase, Java Fallback без Rust DLL и нативный Windows-установщик `dist/NoctoFabric-installer.exe` (Modrinth App, Клиент, Сервер).
- **Подробное руководство для разработчиков модов и картоделов:** см. [`docs/MODDING_GUIDE.ru.md`](docs/MODDING_GUIDE.ru.md).

---

## Модули

| Модуль | Назначение |
| :--- | :--- |
| **`nocto-loader`** | Автономный загрузчик и парсер `NoctoFabricMod.json` (точки входа, граф зависимостей, `accessWidener`, ресурсы). |
| **`nocto-patch`** | Декларативный ASM-движок байткод-патчей `.noctopatch` (инъекция полей/методов без написания Mixin-классов). |
| **`nocto-api`** | Публичный API: `NoctoEventBus` (`@SubscribeEvent`), `NoctoBuilders`, нативный загрузчик (`NoctoModManifest`, `NoctoModContext`, `NoctoModInitializer`, `NoctoClientModInitializer`, `NoctoServerModInitializer`), реактивные стейты, боевые формулы (`DamageFormula`/`StaggerFormula`/`ReactionTable`), отряд (`HeroSlotData`/`PartyState`), бинды (`KeyChordBind`), зоны (`ZoneDefinition`/`ZoneFlag`), UI-реестр, графика и хранилище (`NoctoStorageProvider`). |
| **`nocto-core`** | Интеграция с Minecraft `26.4.1`: собственный фундамент поверх `NoctoFabricAPI` (0 `fabric-api`), `NoctoModLoader`, `NoctoStateEngine`, FFM-мост `NoctoNativeBridge`, боевой конвейер (ваниль по умолчанию / RPG Endfield по выбору), бренд `NoctoFabric` в F3, кнопки **`NoctoFabric...`** и **`Моды (N)...`** в меню настроек, `NoctoZoneEngine`, `NoctoPartyEngine`, `NoctoKeyboardScreen`, `NoctoSettingsScreen`, `NoctoModsScreen`, `NoctoParallelEngine`, `NoctoUpscalerRuntime`, SQLite/PostgreSQL и команды `/nocto`. |
| **`nocto-native`** | Нативный **Rust** off-heap движок (`nocto_core.dll` / `libnocto_core.so` / `libnocto_core.dylib`), вызываемый из Java 25 через FFM API: расчёт урона и CSPRNG гачи вне кучи JVM, 3D-хитбоксы (OBB, конус, кольцо), поиск пространственных зон (`zone.rs`), джиттер Halton(2,3) и Win32-детектор DLL апскейлеров. |
| **`nocto-agent`** | Автономный fat-JAR `-javaagent:nocto-agent.jar` со встроенным ASM 9.8 для ранней инструментации байткода и применения `.noctopatch`. |
| **`nocto-bootstrap`** | Автономный запускатор выделенного сервера с автонастройкой Java 25 ZGC + Compact Object Headers (Project Lilliput) и подключением `nocto-agent`. |
| **`nocto-installer`** | Кроссплатформенный Swing/CLI-установщик с вкладками **Modrinth App** (`.mrpack` и прямая установка в профиль), **Клиент (Launcher)** и **Сервер** (устанавливает ядро и агент в `noctofabric-core/`, оставляя `mods/` чистой). |
| **`nocto-installer-exe`** | Нативная Windows-обёртка на Rust (`dist/NoctoFabric-installer.exe`) без внешних крейтов: вшивает актуальный JAR установщика и сам находит Java 25. |

---

## Ключевые системы ядра

### 1. Собственный загрузчик модов (`NoctoFabricMod.json` + `NoctoModLoader`)
- **Без `fabric.mod.json`:** Моды под NoctoFabric используют собственный манифест `NoctoFabricMod.json` (также поддерживаются `noctofabricmod.json` и `noctofabric.mod.json`).
- **Раннее подключение (`preLaunch`):** `NoctoModLoader` сканирует `mods/` и `nocto-mods/`, добавляет чистые NoctoFabric JAR-моды в classpath Knot, подключает их миксины и вызывает `NoctoModInitializer`, `NoctoClientModInitializer` и `NoctoServerModInitializer`.
- **Обратная совместимость:** Все обычные Fabric-моды (Sodium, Fabric API и т.д.) продолжают загружаться штатно. Просмотр загруженных нативных модов — `/nocto mods`.

### 2. Модульный движок состояний и событий (`NoctoStateEngine`)
- **Области видимости (`StateScope`):** `WORLD` (глобальный сюжет/мир), `INSTANCE` (измерение/инстанс), `PLAYER` (прогресс игрока), `ENTITY` (фазы боссов и существ).
- **Сюжетные триггеры, окружение и фазы боссов без правки движка:** Работает событийно поверх `NoctoEventBus.CORE` (с нулевым оверхедом в бою при отсутствии HP-правил и защитой от рекурсии до 8 шагов). Поддерживает смену тегов окружения, переходы фаз по порогу HP и декларативные JSON-правила в `config/noctofabric/state_triggers/*.json`.
- **Персистентность и синхронизация:** Асинхронное сохранение в `<world>/data/noctofabric_states.json` и синхронизация на клиент через `NoctoStateNet`.

### 3. Боевая система, реакции, щиты, Stagger и снятие лимитов (модель Arknights: Endfield)
- **Типы урона:** `PHYSICAL (0)`, Arts (`HEAT=10`, `ELECTRIC=11`, `CRYO=12`, `NATURE=13`), `AETHER (20)` и `TRUE_DAMAGE (99)`.
- **Нативные Data Components `26.4.1` (`NoctoDataComponents` + `NoctoEquipmentSync`):** `noctofabric:combat_stats`, `damage_element`, `rarity_tier`, `flight_grant`.
- **Снятие ванильных потолков:** Расширение лимита усилителя эффектов (`/effect` и `MobEffectInstance`) с `255` до **`1_000_000`** + `AttributeCapConfig` для RPG-значений HP/брони/урона.
- **Пер-тип i-frames, анти-кик движения/полёта и Strategy SPI:** Настраиваемые i-frames, защита от ложных киков при дэшах/полёте, сменные `DamageFormula`/`StaggerFormula`/`ReactionTable` и горячий `/reload`.
- **Реакции, многослойные щиты и Stagger:** `NoctoReactionEngine` + `NoctoDefenseEngine` (приоритетные временные щиты + Stagger Break с `1.30x` уязвимостью).

### 4. Отряд из 4 героев, встроенный HUD и экран управления отрядом
- **Серверно-авторитетный свап (`NoctoPartyEngine` + `NoctoPartyNet`):** 4 слота героев (`0..3`), сохранение HP и энергии, глобальный и слотовый КД, события `PreHeroSwapEvent` / `PostHeroSwapEvent`.
- **Встроенный настраиваемый HUD (`NoctoPartyHudOverlay` + `NoctoHudConfig`):** Виджет `HudElementRegistry` с подсказками `Alt+1..4`; отключается сторонними UI-модами одной строкой `NoctoHudConfig.suppressPartyHudByMod("my_ui_mod")`.
- **Экран отряда (`NoctoPartyScreen`):** **`Ctrl+P`** или `/noctoparty ui` — выбор активного героя и перестановка слотов (`←` / `→`) с автосохранением в SQLite/PostgreSQL.

### 5. Визуальная 100% клавиатура биндов с аккордами (`NoctoKeybindRegistry` + `NoctoKeyboardScreen`)
- **104 клавиши ANSI (`Ctrl+K` / `/noctokeys`):** F-ряд, основной блок, навигация, стрелки и Numpad.
- **Одиночные клавиши и аккорды (`KeyChordBind`):** Поддержка `Ctrl`, `Shift`, `Alt`, фильтры по категориям и подсветка реальных конфликтов.

### 6. Нативные 3D-хитбоксы и пространственные зоны на Rust (`NoctoHitboxEngine` + `NoctoZoneEngine`)
- **3D-хитбоксы:** Внекучевые `findInObb`, `findInCone` и `findInRing` через Java 25 FFM (с Java Fallback).
- **Пространственные зоны (`zone.rs`):** `AABB`, `SPHERE`, `CYLINDER` с флагами (`SAFE_ZONE`, `NO_PVP`, `NO_BLOCK_BREAK`, `NO_BLOCK_PLACE`, `NO_MOB_SPAWN`, `BOSS_ARENA`, `HEAL_AURA`, `FLIGHT_ALLOWED`), событиями `ZoneEnterEvent` / `ZoneLeaveEvent` и атомарным сохранением в `<world>/data/noctofabric_zones.json`.

### 7. Карта, графика, апскейлеры, динамическое освещение и совместимость с Sodium
- **Огромная карта:** `NoctoFastTeleport`, `NoctoInstanceManager`, защита `.mca` (`READ_ONLY` / `COPY_ON_WRITE`), многопоточность измерений (`NoctoParallelEngine`), трекинг боссов (`/nocto track`) и профилировщик MSPT (`/nocto profile`).
- **Встроенное динамическое освещение (`NoctoDynamicLightsEngine` + `NoctoDynamicLightRegistry`, включено по умолчанию):** 0 нагрузки на сервер, поддержка факелов/фонарей в обеих руках, выброшенных предметов, горящих мобов, любых светящихся блоков контент-модов и стихийного свечения RPG-оружия (`noctofabric:damage_element` / `weapon_archetype`). Переключается в `NoctoSettingsScreen` (`Плавно` / `Быстро` / `Реалтайм` / `Выкл`).
- **Настройки ядра (`NoctoSettingsScreen`) и экран модов (`NoctoModsScreen`):** Встроены нативным рядом в `OptionsScreen` сразу под `Настройки графики...` / `Управление...` через `NoctoScreenRegistry` (без перехвата ванильной/Sodium графики). `NoctoSettingsScreen` (`F8` / `/noctoui`) включает DLSS, FSR 1–4, XeSS, Frame Gen, частицы, туман, динамический свет и катсцены; `NoctoModsScreen` (`/noctomods`) — двухпанельный список `[N]` NoctoFabric и `[F]` Fabric модов в стиле старого Forge.

### 8. Масштабирование, кастомизация UI и загрузочные катсцены
- **Адаптивный планировщик механизмов (`NoctoMachineEngine`) и граф сетей (`NoctoNetworkGraph`):** Спящие механизмы (0 CPU в простое), пакетный LOD и единый кэшируемый граф сетей энергии/жидкостей/сигналов/предметов (0 BFS в обычных тиках).
- **Flyweight-реестр оружий (`NoctoWeaponRegistry` + `noctofabric:weapon_archetype`), `NoctoStructureStreamer`, `NoctoScheduler` / `NoctoCooldowns`:** Тысячи JSON-оружий (`data/<ns>/nocto_weapons/*.json`), пошаговая вставка структур (1.5 мс/тик) и централизованные таймеры/кулдауны.
- **Боевая отдача (`NoctoCombatFeel`) и Dev-режим (`/noctodev` / `/nocto scale` / `/nocto feel`):** Hitstop, Camera Shake, FOV-рывок, 3D-телеграфы атак (`CIRCLE`/`CONE`/`BOX_LINE`/`RING`), визуальный Dev-оверлей с 3D-границами зон и аудит `BlockState`.
- **Автозагрузка `assets/` и `data/`, `accessWidener`, `depends` и оптимизации мира:** `NoctoModResourcePackProvider`, `NoctoMemoryOptimizer`, Entity Activation Range (`EntityActivationRangeMixin` с иммунитетом боссов/NPC), слияние дропа 3.5 блока (`NoctoDropMergeEngine`) и персональные сундуки (`NoctoInstancedLootEngine`).
- **Система кастомизации экранов и кнопок (`NoctoScreenRegistry` + `NoctoScreenHookEngine`):** Контент-моды добавляют кнопки в `GridLayout` (`OptionsScreen`) или по якорям (`TOP_LEFT`, `TOP_RIGHT`, `BOTTOM_LEFT`, `BOTTOM_RIGHT`, `ABSOLUTE`) на `TitleScreen` / `PauseScreen` / любой экран, а также скрывают или переименовывают существующие кнопки через `NoctoBuilders.screenButton()` / `screenModifier()` без Mixin.
- **Разблокированные загрузочные катсцены (`NoctoLoadingCutsceneEngine` + `StartupCutsceneOverlayMixin`):** По умолчанию загрузка 100% ванильная; любой мод готовой сборки или `config/noctofabric_loading_cutscene.json` может перехватить даже самый старт игры (`GAME_STARTUP` / `RESOURCE_RELOAD` в `LoadingOverlay`) и вход в мир/измерение (`WORLD_JOIN` / `DIMENSION_CHANGE`), с поддержкой статичных артов (Ken Burns), покадровых анимаций, letterbox, субтитров и кастомного `LoadingCutsceneRenderer`.

---

## Быстрый старт для разработчиков контент-модов

### 1. Создайте `src/main/resources/NoctoFabricMod.json`
```json
{
  "schemaVersion": 1,
  "id": "my_content_mod",
  "version": "1.0.0",
  "name": "My Content Mod",
  "description": "Контент-мод на ядре NoctoFabric",
  "authors": ["Noctolisium Team"],
  "license": "Noctolisium Ecosystem License (NEL)",
  "noctoApi": ">=0.3.0-beta",
  "minecraft": "~26.4.1",
  "entrypoints": {
    "main": ["com.example.MyModMain"],
    "client": ["com.example.MyModClient"]
  },
  "mixins": ["my_content_mod.mixins.json"]
}
```

### 2. Реализуйте `NoctoModInitializer`
```java
public final class MyModMain implements NoctoModInitializer {
    @Override
    public void onNoctoInit(NoctoModContext ctx) {
        NoctoEventBus.CORE.register(new MyListeners());
        // По умолчанию включена ванильная броня (VANILLA_BRIDGE) и ванильный урон.
        // Для RPG-сборок можно переключить режим одной строкой:
        // NoctoCombatConfig.useAttributeArmor();
        NoctoWorldProtectionConfig.setMode("minecraft:overworld", WorldPersistenceMode.COPY_ON_WRITE);
        NoctoHudConfig.suppressPartyHudByMod("my_custom_ui_mod");
    }
}
```

Полное пошаговое руководство по Gradle, `NoctoFabricAPI`, командам, HUD, кнопкам, `.noctopatch` и датапакам — в **[`docs/MODDING_GUIDE.ru.md`](docs/MODDING_GUIDE.ru.md)**.

---

## Команды и клавиши по умолчанию

| Команда / Клавиша | Описание |
| :--- | :--- |
| `/nocto status` | Телеметрия ядра: Rust FFM, БД, GC, ОЗУ, режим брони и `NoctoParallelEngine`. |
| `/nocto mods` | Список загруженных нативных модов из `NoctoFabricMod.json`. |
| `/nocto patch [stats\|list\|reload]` | Статус `-javaagent`, список загруженных `.noctopatch` и горячая перезагрузка. |
| `/nocto state get\|set\|clear\|list\|env\|rules\|reload` | Управление реактивными стейтами, тегами окружения и JSON-триггерами. |
| `/nocto profile` | Живой профилировщик TPS/MSPT по измерениям и CPU-воркерам. |
| `/nocto track "<entityId>" <chunks>` | Расширенная дальность видимости мирового босса (в чанках). |
| `/nocto zone create\|remove\|list\|here\|save\|reload` | Управление Rust-зонами карты (`<world>/data/noctofabric_zones.json`). |
| `/nocto party set\|swap\|info` | Управление отрядом из 4 героев на сервере. |
| `/noctoparty [ui\|set\|swap\|info]` (`Ctrl+P`) | Клиентский экран отряда и команды в локальном мире без читов. |
| `/noctokeys` (`Ctrl+K`) | Визуальная 100% клавиатура биндов, сочетаний и конфликтов. |
| `/noctoui` (`F8` или кнопка `NoctoFabric...`) | Экран настроек апскейлера, частиц, графики, тумана, динамического света и HUD. |
| `/noctomods` (кнопка `Моды (N)...`) | Двухпанельный список нативных NoctoFabric и Fabric модов (в стиле Forge). |
| `/noctocutscene [preview\|reload\|toggle]` | Предпросмотр, горячая перезагрузка JSON и переключение загрузочных катсцен. |
| `Alt+1` … `Alt+4` | Переключение между героями `#1`–`#4` (переназначается в `/noctokeys`). |
| `/nocto skill ...` / `/nocto gacha ...` | Тест классовых веток прокачки и серверной гачи (CSPRNG). |
| `/nocto tp` / `/nocto instance` / `/nocto worldmode` | Быстрые телепорты, инстанс-арены и защита регионов `.mca`. |
| `/nocto damage` / `/nocto shield` / `/nocto stagger` / `/nocto hitbox` | Тест боёвки Endfield, щитов, Stagger Break и Rust 3D-хитбоксов. |

---

## Рекомендуемые JVM-флаги (Java 25)

```text
-XX:+UseCompactObjectHeaders
-XX:+UseZGC
-XX:+ZUncommit
-XX:ZUncommitDelay=15
--enable-native-access=ALL-UNNAMED
-javaagent:nocto-agent.jar
```

---

## Сборка из исходников

### Windows CMD (одной командой)
```bat
cd /d D:\NoctoFabric
build-core.bat
```
Скрипт соберёт `nocto-native` (`nocto_core.dll`) через Cargo, выполнит `gradlew.bat build` на **Gradle 9.8.0 Kotlin DSL** и автоматически соберёт установщик `dist\NoctoFabric-installer-0.2.0-alpha.exe`.

### Ручная сборка (кроссплатформенно)
```bash
# 1. Нативный Rust-движок (опционально — Java Fallback работает автоматически)
cd nocto-native && cargo build --release && cd ..

# 2. Все Java-модули (Gradle 9.8.0, Java 25)
./gradlew build
```

---

## Автор и лицензия

- **Разработчик:** Noctolisium Team (`https://github.com/noctolisium-cell`, `noctolisium@gmail.com`)
- **Лицензия ядра:** [MIT License](LICENSE)
