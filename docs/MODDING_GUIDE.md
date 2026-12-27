# NoctoFabric Modding Guide (`MC 26.4.1`)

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

## 2. Manifest `src/main/resources/NoctoFabricMod.json`

No `fabric.mod.json` needed. Drop the JAR into `mods/` or `nocto-mods/`.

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

## 3. Entrypoints & API

**Common (`NoctoModInitializer`)**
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

**Client (`NoctoClientModInitializer`)**
```java
public final class MyModClient implements NoctoClientModInitializer {
    @Override
    public void onNoctoClientInit(NoctoModContext ctx) {
        NoctoClientCommandRegistry.register(d ->
            d.register(NoctoClientCommandRegistry.literal("myui").executes(c -> 1))
        );
        NoctoHudRegistry.addLast(Identifier.fromNamespaceAndPath("my_mod", "hud"), (gfx, dt) -> {});
        NoctoBuilders.screenButton("my_mod:btn")
            .onScreen(ScreenTarget.OPTIONS).insertInGridAfter(6).size(150, 20)
            .label("MyMod...").onClick(s -> {}).register();
    }
}
```

## 4. Combat & Armor Defaults

Vanilla damage and armor are active by default (`config/noctofabric.toml`):
```toml
[core]
enable_core_damage_overhaul = false
remap_vanilla_damage_types = false
defense_mode = "vanilla_bridge"
```
Opt-in to RPG mode via `defense_mode = "attribute_only"` (or `"hybrid"`), or in Java:
```java
NoctoCombatConfig.useAttributeArmor();
```

## 5. Bytecode Patches (`.noctopatch`)

`src/main/resources/patches/my_patch.noctopatch` (requires `-javaagent:nocto-agent.jar`):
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

## 6. Datapack Paths (`/reload`)

- Weapons: `data/<ns>/nocto_weapons/<id>.json`
- Gacha: `data/<ns>/nocto_gacha/<id>.json`
- Skill trees: `data/<ns>/nocto_skills/<id>.json`
- State triggers: `config/noctofabric/state_triggers/*.json`
- Map zones: `<world>/data/noctofabric_zones.json`
- Loading cutscenes: `config/noctofabric_loading_cutscene.json`
