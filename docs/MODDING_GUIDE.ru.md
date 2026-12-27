# Гайд по разработке под NoctoFabric (`MC 26.4.1`)

## 1. Gradle (`9.8.0` Kotlin DSL / Java `25`)

**`settings.gradle.kts`**
```kotlin
pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        mavenCentral()
        gradlePluginPortal()
    }
}
rootProject.name = "my-nocto-mod"
```

**`build.gradle.kts`**
```kotlin
plugins { id("net.fabricmc.fabric-loom") version "1.19.7" }

repositories {
    maven("https://noctolisium-cell.github.io/maven/")
    mavenLocal()
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:26.4.1")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    compileOnly("com.noctolisium.noctofabric:nocto-api:0.3.8-beta")
    compileOnly("com.noctolisium.noctofabricapi:noctofabric-api:0.2.8-beta+26.4.1")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(25)) }
```

## 2. Манифест `src/main/resources/NoctoFabricMod.json`

`fabric.mod.json` не нужен. JAR кладётся в `mods/` или `nocto-mods/`.

```json
{
  "schemaVersion": 1,
  "id": "my_mod",
  "version": "1.0.0",
  "name": "My Mod",
  "authors": ["YourName"],
  "license": "MIT",
  "noctoApi": ">=0.3.0-beta",
  "minecraft": "~26.4.1",
  "entrypoints": {
    "main": ["com.example.MyModMain"],
    "client": ["com.example.MyModClient"]
  },
  "mixins": ["my_mod.mixins.json"],
  "patches": ["patches/my_patch.noctopatch"],
  "depends": { "noctofabric": ">=0.3.0-beta" }
}
```

## 3. Точки входа и API

**Сервер/общее (`NoctoModInitializer`)**
```java
public final class MyModMain implements NoctoModInitializer {
    @Override
    public void onNoctoInit(NoctoModContext ctx) {
        NoctoEventBus.CORE.register(new MyListeners());
        NoctoCommandEvents.REGISTER.register((d, reg, env) ->
            d.register(Commands.literal("mymod").executes(c -> {
                c.getSource().sendSuccess(() -> Component.literal("OK"), false);
                return 1;
            }))
        );
    }
}
```

**Клиент (`NoctoClientModInitializer`)**
```java
public final class MyModClient implements NoctoClientModInitializer {
    @Override
    public void onNoctoClientInit(NoctoModContext ctx) {
        // Клиентская команда (с Tab-дополнением)
        NoctoClientCommandRegistry.register(d ->
            d.register(NoctoClientCommandRegistry.literal("myui").executes(c -> 1))
        );
        // HUD-слой
        NoctoHudRegistry.addLast(Identifier.fromNamespaceAndPath("my_mod", "hud"), (gfx, dt) -> {});
        // Кнопка в OptionsScreen без Mixin
        NoctoBuilders.screenButton("my_mod:btn")
            .onScreen(ScreenTarget.OPTIONS).insertInGridAfter(6).size(150, 20)
            .label("MyMod...").onClick(s -> {}).register();
    }
}
```

## 4. Баланс урона и брони

По умолчанию активна ваниль (`config/noctofabric.toml`):
```toml
[core]
enable_core_damage_overhaul = false
remap_vanilla_damage_types = false
defense_mode = "vanilla_bridge"
```
Включение RPG-режима: `defense_mode = "attribute_only"` (или `"hybrid"`) в конфиге, либо в коде:
```java
NoctoCombatConfig.useAttributeArmor();
```

## 5. Байткод-патчи `.noctopatch`

`src/main/resources/patches/my_patch.noctopatch` (требует `-javaagent:nocto-agent.jar`):
```json
{
  "id": "my_mod:slot",
  "target": "net.minecraft.world.entity.Entity",
  "priority": 100,
  "operations": [
    { "op": "ADD_FIELD", "name": "myMod$tag", "descriptor": "Ljava/lang/String;", "access": ["PUBLIC"] }
  ]
}
```

## 6. Пути датапаков (`/reload`)

- Оружие: `data/<ns>/nocto_weapons/<id>.json`
- Гача: `data/<ns>/nocto_gacha/<id>.json`
- Ветки навыков: `data/<ns>/nocto_skills/<id>.json`
- Триггеры состояний: `config/noctofabric/state_triggers/*.json`
- Зоны карты: `<world>/data/noctofabric_zones.json`
- Катсцены загрузки: `config/noctofabric_loading_cutscene.json`
