package com.noctolisium.noctofabric.core.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.ZoneEvents;
import com.noctolisium.noctofabric.api.world.ZoneDefinition;
import com.noctolisium.noctofabric.api.world.ZoneFlag;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Ядровый пространственный движок зон огромной карты NoctoZoneEngine:
 * - индексирует зоны по dimensionId и выполняет поиск точки (x, y, z) через Rust FFM (с Java Fallback);
 * - публикует ZoneEnterEvent / ZoneLeaveEvent в NoctoEventBus.CORE при входе и выходе игрока;
 * - поддерживает встроенные флаги (SAFE_ZONE, NO_PVP, HEAL_AURA, FLIGHT_ALLOWED, BOSS_ARENA и др.);
 * - автоматически сохраняет и загружает зоны в <world>/data/noctofabric_zones.json (атомарная запись).
 */
public final class NoctoZoneEngine {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type ENTRY_LIST_TYPE = new TypeToken<List<SerializedZone>>() {}.getType();
    private static final Object IO_LOCK = new Object();

    private static final Map<String, ZoneDefinition> ZONES_BY_ID = new ConcurrentHashMap<>();
    private static final Map<String, List<ZoneDefinition>> ZONES_BY_DIM = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<String>> PLAYER_ACTIVE_ZONES = new ConcurrentHashMap<>();
    private static volatile boolean initialized = false;
    private static volatile Path boundWorldFile = null;

    private record SerializedZone(
            String zoneId,
            String displayName,
            String dimensionId,
            String shape,
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            int priority,
            List<String> flags,
            Integer flagsMask
    ) {}

    private NoctoZoneEngine() {}

    public static void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        // Интеграция с анти-киком полёта: в зонах с флагом FLIGHT_ALLOWED игроки не получают кик за полёт
        NoctoMovementGuard.registerFlightExemption(player -> {
            if (player.level() instanceof ServerLevel sl) {
                return hasFlagAt(sl, player.getX(), player.getY(), player.getZ(), ZoneFlag.FLIGHT_ALLOWED);
            }
            return false;
        });
    }

    public static void registerZone(ZoneDefinition zone) {
        registerZoneInternal(zone, true);
    }

    private static void registerZoneInternal(ZoneDefinition zone, boolean autoSave) {
        if (zone == null || zone.zoneId() == null || zone.zoneId().isBlank()) {
            return;
        }
        String key = zone.zoneId().trim().toLowerCase();
        ZoneDefinition previous = ZONES_BY_ID.put(key, zone);
        if (previous != null) {
            List<ZoneDefinition> oldList = ZONES_BY_DIM.get(previous.dimensionId().toLowerCase());
            if (oldList != null) {
                oldList.removeIf(z -> z.zoneId().equalsIgnoreCase(key));
            }
        }
        ZONES_BY_DIM.computeIfAbsent(zone.dimensionId().toLowerCase(), _ -> new CopyOnWriteArrayList<>()).add(zone);
        if (autoSave) {
            saveToBoundWorld();
        }
    }

    public static boolean removeZone(String zoneId) {
        if (zoneId == null || zoneId.isBlank()) {
            return false;
        }
        String key = zoneId.trim().toLowerCase();
        ZoneDefinition removed = ZONES_BY_ID.remove(key);
        if (removed == null) {
            return false;
        }
        List<ZoneDefinition> list = ZONES_BY_DIM.get(removed.dimensionId().toLowerCase());
        if (list != null) {
            list.removeIf(z -> z.zoneId().equalsIgnoreCase(key));
        }
        saveToBoundWorld();
        return true;
    }

    /**
     * Загружает зоны из <world>/data/noctofabric_zones.json и привязывает путь для автосохранения.
     * Работает одинаково на выделенном сервере и в локальных мирах (IntegratedServer).
     */
    public static int loadFromWorld(MinecraftServer server) {
        if (server == null) {
            return 0;
        }
        Path file = server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("noctofabric_zones.json");
        return loadFromFile(file);
    }

    public static int loadFromFile(Path file) {
        synchronized (IO_LOCK) {
            boundWorldFile = file;
            ZONES_BY_ID.clear();
            ZONES_BY_DIM.clear();
            PLAYER_ACTIVE_ZONES.clear();

            if (file == null || !Files.exists(file)) {
                return 0;
            }
            try {
                String json = Files.readString(file, StandardCharsets.UTF_8);
                List<SerializedZone> entries = GSON.fromJson(json, ENTRY_LIST_TYPE);
                if (entries == null || entries.isEmpty()) {
                    return 0;
                }
                int loaded = 0;
                for (SerializedZone e : entries) {
                    if (e == null || e.zoneId() == null || e.zoneId().isBlank() || e.dimensionId() == null) {
                        continue;
                    }
                    ZoneDefinition.Shape shape = parseShape(e.shape());
                    int mask = resolveFlagsMask(e.flags(), e.flagsMask());
                    ZoneDefinition def = new ZoneDefinition(
                            e.zoneId().trim(),
                            (e.displayName() != null && !e.displayName().isBlank()) ? e.displayName() : e.zoneId().trim(),
                            e.dimensionId().trim().toLowerCase(),
                            shape,
                            e.minX(), e.minY(), e.minZ(),
                            e.maxX(), e.maxY(), e.maxZ(),
                            e.priority(),
                            mask
                    );
                    registerZoneInternal(def, false);
                    loaded++;
                }
                NoctoFabricCore.LOGGER.info("NoctoZoneEngine: загружено {} зон из {}", loaded, file);
                return loaded;
            } catch (Exception ex) {
                NoctoFabricCore.LOGGER.error("NoctoZoneEngine: ошибка чтения зон из {}: {}", file, ex.getMessage());
                return 0;
            }
        }
    }

    /**
     * Атомарно сохраняет все текущие зоны в <world>/data/noctofabric_zones.json.
     */
    public static boolean saveToBoundWorld() {
        Path file = boundWorldFile;
        if (file == null) {
            return false;
        }
        synchronized (IO_LOCK) {
            try {
                Path parent = file.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                List<ZoneDefinition> sorted = new ArrayList<>(ZONES_BY_ID.values());
                sorted.sort(Comparator.comparing(ZoneDefinition::dimensionId).thenComparing(ZoneDefinition::zoneId));

                List<SerializedZone> out = new ArrayList<>(sorted.size());
                for (ZoneDefinition z : sorted) {
                    out.add(new SerializedZone(
                            z.zoneId(),
                            z.displayName(),
                            z.dimensionId(),
                            z.shape().name(),
                            z.minX(), z.minY(), z.minZ(),
                            z.maxX(), z.maxY(), z.maxZ(),
                            z.priority(),
                            flagsToNames(z.flagsMask()),
                            z.flagsMask()
                    ));
                }

                Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
                Files.writeString(tmp, GSON.toJson(out), StandardCharsets.UTF_8);
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return true;
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                try {
                    Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                    return true;
                } catch (Exception ex) {
                    NoctoFabricCore.LOGGER.error("NoctoZoneEngine: ошибка сохранения зон в {}: {}", file, ex.getMessage());
                    return false;
                }
            } catch (Exception ex) {
                NoctoFabricCore.LOGGER.error("NoctoZoneEngine: ошибка сохранения зон в {}: {}", file, ex.getMessage());
                return false;
            }
        }
    }

    public static Path boundWorldFile() {
        return boundWorldFile;
    }

    private static ZoneDefinition.Shape parseShape(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneDefinition.Shape.AABB;
        }
        try {
            return ZoneDefinition.Shape.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ZoneDefinition.Shape.AABB;
        }
    }

    private static int resolveFlagsMask(List<String> flagNames, Integer rawMask) {
        int mask = 0;
        if (flagNames != null && !flagNames.isEmpty()) {
            for (String f : flagNames) {
                if (f == null || f.isBlank()) continue;
                try {
                    mask |= ZoneFlag.valueOf(f.trim().toUpperCase()).bit();
                } catch (IllegalArgumentException ignored) {
                }
            }
            return mask;
        }
        return rawMask != null ? rawMask : 0;
    }

    private static List<String> flagsToNames(int mask) {
        List<String> names = new ArrayList<>();
        for (ZoneFlag f : ZoneFlag.values()) {
            if ((mask & f.bit()) != 0) {
                names.add(f.name());
            }
        }
        return names;
    }

    public static ZoneDefinition getZone(String zoneId) {
        return zoneId == null ? null : ZONES_BY_ID.get(zoneId.trim().toLowerCase());
    }

    public static Collection<ZoneDefinition> allZones() {
        return Collections.unmodifiableCollection(ZONES_BY_ID.values());
    }

    public static List<ZoneDefinition> getZonesInDimension(String dimensionId) {
        if (dimensionId == null) {
            return List.of();
        }
        List<ZoneDefinition> list = ZONES_BY_DIM.get(dimensionId.toLowerCase());
        return list != null ? Collections.unmodifiableList(list) : List.of();
    }

    /**
     * Возвращает все зоны измерения, содержащие точку (x, y, z), отсортированные по убыванию priority.
     */
    public static List<ZoneDefinition> queryZonesAt(String dimensionId, double x, double y, double z) {
        if (dimensionId == null) {
            return List.of();
        }
        List<ZoneDefinition> dimZones = ZONES_BY_DIM.get(dimensionId.toLowerCase());
        if (dimZones == null || dimZones.isEmpty()) {
            return List.of();
        }
        int[] matchedIdx = NoctoNativeBridge.queryPointZones(x, y, z, dimZones);
        if (matchedIdx.length == 0) {
            return List.of();
        }
        List<ZoneDefinition> result = new ArrayList<>(matchedIdx.length);
        for (int idx : matchedIdx) {
            if (idx >= 0 && idx < dimZones.size()) {
                result.add(dimZones.get(idx));
            }
        }
        return result;
    }

    public static boolean hasFlagAt(ServerLevel level, double x, double y, double z, ZoneFlag flag) {
        if (level == null || flag == null) {
            return false;
        }
        List<ZoneDefinition> matched = queryZonesAt(level.dimension().identifier().toString(), x, y, z);
        for (ZoneDefinition zDef : matched) {
            if (zDef.hasFlag(flag)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Вызывается в ServerTickEvents.END_LEVEL_TICK (раз в 5 тиков для минимизации нагрузки):
     * обновляет активные зоны игроков, публикует ZoneEnterEvent / ZoneLeaveEvent и тикает HEAL_AURA.
     */
    public static void tickLevel(ServerLevel level) {
        if (level == null) {
            return;
        }
        String dimId = level.dimension().identifier().toString().toLowerCase();
        List<ZoneDefinition> dimZones = ZONES_BY_DIM.get(dimId);
        if ((dimZones == null || dimZones.isEmpty()) && PLAYER_ACTIVE_ZONES.isEmpty()) {
            return;
        }
        long gameTime = level.getGameTime();
        if ((gameTime % 5L) != 0L) {
            return;
        }

        boolean healTick = (gameTime % 20L) == 0L;
        for (ServerPlayer player : level.players()) {
            UUID uuid = player.getUUID();
            List<ZoneDefinition> current = queryZonesAt(dimId, player.getX(), player.getY(), player.getZ());

            Set<String> prevIds = PLAYER_ACTIVE_ZONES.getOrDefault(uuid, Set.of());
            Set<String> nextIds = new HashSet<>(Math.max(4, current.size() * 2));
            boolean hasHealAura = false;

            for (ZoneDefinition z : current) {
                String zKey = z.zoneId().toLowerCase();
                nextIds.add(zKey);
                if (z.hasFlag(ZoneFlag.HEAL_AURA)) {
                    hasHealAura = true;
                }
                if (!prevIds.contains(zKey)) {
                    NoctoEventBus.CORE.post(new ZoneEvents.ZoneEnterEvent(uuid, dimId, z));
                }
            }

            for (String oldId : prevIds) {
                if (!nextIds.contains(oldId)) {
                    ZoneDefinition oldZone = ZONES_BY_ID.get(oldId);
                    if (oldZone != null) {
                        NoctoEventBus.CORE.post(new ZoneEvents.ZoneLeaveEvent(uuid, dimId, oldZone));
                    }
                }
            }

            if (nextIds.isEmpty()) {
                PLAYER_ACTIVE_ZONES.remove(uuid);
            } else {
                PLAYER_ACTIVE_ZONES.put(uuid, nextIds);
            }

            if (healTick && hasHealAura && player.isAlive() && player.getHealth() < player.getMaxHealth()) {
                player.heal(1.0f);
            }
        }
    }

    public static void evictPlayer(UUID playerUuid) {
        if (playerUuid != null) {
            PLAYER_ACTIVE_ZONES.remove(playerUuid);
        }
    }

    public static void clearAll() {
        ZONES_BY_ID.clear();
        ZONES_BY_DIM.clear();
        PLAYER_ACTIVE_ZONES.clear();
        boundWorldFile = null;
    }
}
