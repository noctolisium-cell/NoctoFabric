package com.noctolisium.noctofabric.core.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.gacha.GachaBanner;
import com.noctolisium.noctofabric.api.skill.SkillTreeDefinition;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.gacha.NoctoGachaManager;
import com.noctolisium.noctofabric.core.skill.SkillTreeManager;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

/**
 * Data-Driven загрузчик веток прокачки и баннеров гачи из датапаков и контент-модов с поддержкой горячего /reload:
 *  - data/<namespace>/nocto_skills/*.json  -> SkillTreeDefinition (SkillTreeManager)
 *  - data/<namespace>/nocto_banners/*.json -> GachaBanner (NoctoGachaManager)
 *  - config/noctofabric/banners/*.json     -> локальные оверрайды баннеров сервера
 */
public final class NoctoDataPackLoader {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public record DataReloadedEvent(int skillTreesLoaded, int bannersLoaded, int weaponsLoaded) {}

    private NoctoDataPackLoader() {}

    public static DataReloadedEvent reloadAll(ResourceManager resourceManager) {
        int treesLoaded = loadSkillTrees(resourceManager);
        int bannersLoaded = loadBanners(resourceManager);
        int weaponsLoaded = loadWeapons(resourceManager);

        // Повторно подхватываем локальные оверрайды из config/noctofabric/banners/
        NoctoGachaManager gacha = NoctoFabricCore.getGachaManager();
        if (gacha != null && (NoctoFabricCore.getConfig() == null || NoctoFabricCore.getConfig().enableGachaEngine())) {
            Path configBanners = FabricLoader.getInstance().getConfigDir().resolve("noctofabric").resolve("banners");
            bannersLoaded += gacha.loadBannersFromDirectory(configBanners);
        }

        DataReloadedEvent event = new DataReloadedEvent(treesLoaded, bannersLoaded, weaponsLoaded);
        NoctoEventBus.CORE.post(event);

        NoctoFabricCore.LOGGER.info(
                "[NoctoDataPackLoader] Горячая перезагрузка завершена: веток прокачки={}, баннеров={}, архетипов оружий={}",
                treesLoaded, bannersLoaded, weaponsLoaded
        );
        return event;
    }

    private static int loadSkillTrees(ResourceManager rm) {
        SkillTreeManager manager = NoctoFabricCore.getSkillTreeManager();
        if (rm == null || manager == null) {
            return 0;
        }
        int loaded = 0;
        Map<Identifier, Resource> resources = rm.listResources("nocto_skills", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
            try (InputStreamReader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                SkillTreeDefinition tree = GSON.fromJson(reader, SkillTreeDefinition.class);
                if (tree != null && tree.classId() != null && !tree.classId().isBlank()) {
                    manager.registerTree(tree);
                    loaded++;
                }
            } catch (Exception e) {
                NoctoFabricCore.LOGGER.error("[NoctoDataPackLoader] Ошибка загрузки ветки {}: {}", entry.getKey(), e.getMessage());
            }
        }
        return loaded;
    }

    private static int loadBanners(ResourceManager rm) {
        NoctoGachaManager manager = NoctoFabricCore.getGachaManager();
        if (rm == null || manager == null) {
            return 0;
        }
        int loaded = 0;
        Map<Identifier, Resource> resources = rm.listResources("nocto_banners", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
            try (InputStreamReader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                GachaBanner banner = GSON.fromJson(reader, GachaBanner.class);
                if (banner != null && banner.bannerId() != null && !banner.bannerId().isBlank()) {
                    manager.registerBanner(banner);
                    loaded++;
                }
            } catch (Exception e) {
                NoctoFabricCore.LOGGER.error("[NoctoDataPackLoader] Ошибка загрузки баннера {}: {}", entry.getKey(), e.getMessage());
            }
        }
        return loaded;
    }

    private static int loadWeapons(ResourceManager rm) {
        if (rm == null) {
            return 0;
        }
        int loaded = 0;
        Map<Identifier, Resource> resources = rm.listResources("nocto_weapons", id -> id.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
            try (InputStreamReader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                com.noctolisium.noctofabric.api.weapon.WeaponArchetype arch =
                        GSON.fromJson(reader, com.noctolisium.noctofabric.api.weapon.WeaponArchetype.class);
                if (arch != null && arch.archetypeId() != null && !arch.archetypeId().isBlank()) {
                    com.noctolisium.noctofabric.core.weapon.NoctoWeaponRegistry.register(arch);
                    loaded++;
                }
            } catch (Exception e) {
                NoctoFabricCore.LOGGER.error("[NoctoDataPackLoader] Ошибка загрузки оружия {}: {}", entry.getKey(), e.getMessage());
            }
        }
        return loaded;
    }
}
