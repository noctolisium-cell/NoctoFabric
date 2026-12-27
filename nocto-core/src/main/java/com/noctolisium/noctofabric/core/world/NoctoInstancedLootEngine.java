package com.noctolisium.noctofabric.core.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Примитив персональных инстанс-сундуков лута на игрока (подход Lootr) для огромных
 * предсобранных RPG-карт с защитой READ_ONLY / COPY_ON_WRITE:
 * каждый игрок открывает сундук на общей карте индивидуально, с опциональным респавном лута.
 */
public final class NoctoInstancedLootEngine {
    public record InstancedChestDef(String dimensionId, long packedPos, String lootTableId, long respawnSeconds) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, InstancedChestDef> CHESTS = new ConcurrentHashMap<>();
    // key = playerUuid + "|" + chestKey -> epochMillis of last claim
    private static final Map<String, Long> CLAIMS = new ConcurrentHashMap<>();
    private static volatile Path boundFile;

    private NoctoInstancedLootEngine() {}

    public static void registerChest(String dimensionId, BlockPos pos, String lootTableId, long respawnSeconds) {
        if (dimensionId == null || pos == null || lootTableId == null || lootTableId.isBlank()) {
            return;
        }
        long packed = pos.asLong();
        CHESTS.put(chestKey(dimensionId, packed), new InstancedChestDef(dimensionId, packed, lootTableId.trim(), Math.max(0L, respawnSeconds)));
        saveAsync();
    }

    public static boolean isInstancedChest(String dimensionId, BlockPos pos) {
        return dimensionId != null && pos != null && CHESTS.containsKey(chestKey(dimensionId, pos.asLong()));
    }

    public static InstancedChestDef getChest(String dimensionId, BlockPos pos) {
        return (dimensionId == null || pos == null) ? null : CHESTS.get(chestKey(dimensionId, pos.asLong()));
    }

    /** Проверяет, может ли данный игрок получить персональный лут из этого сундука прямо сейчас. */
    public static boolean canPlayerLoot(UUID playerUuid, String dimensionId, BlockPos pos) {
        InstancedChestDef def = getChest(dimensionId, pos);
        if (def == null || playerUuid == null) {
            return false;
        }
        Long lastClaim = CLAIMS.get(claimKey(playerUuid, dimensionId, def.packedPos()));
        if (lastClaim == null) {
            return true;
        }
        if (def.respawnSeconds() <= 0L) {
            return false;
        }
        return (System.currentTimeMillis() - lastClaim) >= (def.respawnSeconds() * 1000L);
    }

    public static void markLooted(UUID playerUuid, String dimensionId, BlockPos pos) {
        if (playerUuid == null || dimensionId == null || pos == null) {
            return;
        }
        CLAIMS.put(claimKey(playerUuid, dimensionId, pos.asLong()), System.currentTimeMillis());
        saveAsync();
    }

    public static void resetPlayerClaims(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        String prefix = playerUuid + "|";
        CLAIMS.keySet().removeIf(k -> k.startsWith(prefix));
        saveAsync();
    }

    public static int chestCount() {
        return CHESTS.size();
    }

    public static int claimCount() {
        return CLAIMS.size();
    }

    public static void bindAndLoadWorld(MinecraftServer server) {
        CHESTS.clear();
        CLAIMS.clear();
        if (server == null) {
            boundFile = null;
            return;
        }
        boundFile = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve("noctofabric_instanced_loot.json");
        if (!Files.isRegularFile(boundFile)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(boundFile, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("chests") && root.get("chests").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("chests")) {
                    JsonObject c = el.getAsJsonObject();
                    InstancedChestDef def = new InstancedChestDef(
                            c.get("dim").getAsString(),
                            c.get("pos").getAsLong(),
                            c.get("table").getAsString(),
                            c.has("respawn") ? c.get("respawn").getAsLong() : 0L
                    );
                    CHESTS.put(chestKey(def.dimensionId(), def.packedPos()), def);
                }
            }
            if (root.has("claims") && root.get("claims").isJsonObject()) {
                for (var e : root.getAsJsonObject("claims").entrySet()) {
                    CLAIMS.put(e.getKey(), e.getValue().getAsLong());
                }
            }
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.error("[NoctoInstancedLoot] Ошибка чтения {}: {}", boundFile, e.getMessage());
        }
    }

    public static void saveNow() {
        Path file = boundFile;
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            JsonObject root = new JsonObject();
            JsonArray chestsArr = new JsonArray();
            for (InstancedChestDef d : CHESTS.values()) {
                JsonObject c = new JsonObject();
                c.addProperty("dim", d.dimensionId());
                c.addProperty("pos", d.packedPos());
                c.addProperty("table", d.lootTableId());
                c.addProperty("respawn", d.respawnSeconds());
                chestsArr.add(c);
            }
            root.add("chests", chestsArr);

            JsonObject claimsObj = new JsonObject();
            for (var e : CLAIMS.entrySet()) {
                claimsObj.addProperty(e.getKey(), e.getValue());
            }
            root.add("claims", claimsObj);

            Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.error("[NoctoInstancedLoot] Ошибка сохранения {}: {}", file, e.getMessage());
        }
    }

    public static void clearAll() {
        CHESTS.clear();
        CLAIMS.clear();
        boundFile = null;
    }

    private static void saveAsync() {
        Thread.ofVirtual().name("NoctoLoot-Save").start(NoctoInstancedLootEngine::saveNow);
    }

    private static String chestKey(String dim, long packedPos) {
        return dim + "@" + packedPos;
    }

    private static String claimKey(UUID player, String dim, long packedPos) {
        return player + "|" + dim + "@" + packedPos;
    }
}
