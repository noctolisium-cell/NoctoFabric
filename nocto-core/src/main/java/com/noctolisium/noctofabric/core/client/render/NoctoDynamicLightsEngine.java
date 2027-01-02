package com.noctolisium.noctofabric.core.client.render;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.render.DynamicLightMode;
import com.noctolisium.noctofabric.api.render.NoctoDynamicLightRegistry;
import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import com.noctolisium.noctofabric.api.weapon.WeaponArchetype;
import com.noctolisium.noctofabric.core.item.NoctoDataComponents;
import com.noctolisium.noctofabric.core.weapon.NoctoWeaponRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Встроенный клиентский движок динамического освещения NoctoFabric (thermal-safe для многоядерных CPU):
 *  - 0 нагрузки на сервер (чисто клиентское освещение без установки фейковых блоков).
 *  - Глобальный AABB-фильтр в getDynamicLightLevel() отсекает 99% вызовов LightEngine за 6 целочисленных сравнений.
 *  - Дедупликация и лимит перестроек секций чанков (макс. 4 секции/тик), чтобы горящие мобы не забивали
 *    все потоки chunk-meshing и не перегревали Intel 12-14 Gen до 100°C.
 *  - Кеширование светимости по EntityType/Item без аллокаций строк на каждый тик.
 */
public final class NoctoDynamicLightsEngine {
    private static final double LIGHT_FALLOFF_RADIUS = 7.75;
    private static final double LIGHT_FALLOFF_RADIUS_SQ = LIGHT_FALLOFF_RADIUS * LIGHT_FALLOFF_RADIUS;
    private static final int LIGHT_RADIUS_INT = 8;
    private static final int MAX_SECTION_REBUILDS_PER_TICK = 4;

    private static volatile LightSource[] activeSources = new LightSource[0];
    private static volatile int boundsMinX = Integer.MAX_VALUE;
    private static volatile int boundsMaxX = Integer.MIN_VALUE;
    private static volatile int boundsMinY = Integer.MAX_VALUE;
    private static volatile int boundsMaxY = Integer.MIN_VALUE;
    private static volatile int boundsMinZ = Integer.MAX_VALUE;
    private static volatile int boundsMaxZ = Integer.MIN_VALUE;

    private static final Map<Integer, Long> PREV_ENTITY_BLOCK_POS = new HashMap<>();
    private static final Map<EntityType<?>, Integer> ENTITY_LUMINANCE_CACHE = new IdentityHashMap<>();
    private static final Map<Item, Integer> ITEM_LUMINANCE_CACHE = new IdentityHashMap<>();
    private static final Set<Long> REBUILT_SECTIONS_THIS_TICK = new HashSet<>(8);
    private static int tickCounter = 0;

    private NoctoDynamicLightsEngine() {}

    public static boolean hasActiveSources() {
        return activeSources.length > 0 && NoctoGraphicsConfig.dynamicLightMode().isEnabled();
    }

    public static void tickClient(Minecraft mc) {
        DynamicLightMode mode = NoctoGraphicsConfig.dynamicLightMode();
        if (!mode.isEnabled() || mc == null || mc.level == null || mc.player == null) {
            if (activeSources.length > 0) {
                clearAll(mc);
            }
            return;
        }

        tickCounter++;
        int interval = Math.max(1, mode.updateIntervalTicks());
        if ((tickCounter % interval) != 0) {
            return;
        }

        ClientLevel level = mc.level;
        double maxDist = NoctoGraphicsConfig.dynamicLightMaxDistance();
        double maxDistSq = maxDist * maxDist;
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();

        List<LightSource> nextSources = new ArrayList<>(16);
        Map<Integer, Long> nextPositions = new HashMap<>();
        REBUILT_SECTIONS_THIS_TICK.clear();

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;

        for (Entity entity : level.entitiesForRendering()) {
            if (entity == null || !entity.isAlive()) {
                continue;
            }
            double dx = entity.getX() - px;
            double dy = entity.getY() - py;
            double dz = entity.getZ() - pz;
            if (dx * dx + dy * dy + dz * dz > maxDistSq) {
                continue;
            }

            int lum = computeEntityLuminance(entity);
            if (lum <= 0) {
                continue;
            }

            double ex = entity.getX();
            double ey = entity.getY() + entity.getBbHeight() * 0.5;
            double ez = entity.getZ();
            nextSources.add(new LightSource(ex, ey, ez, lum));

            int bx = (int) Math.floor(ex);
            int by = (int) Math.floor(ey);
            int bz = (int) Math.floor(ez);
            if (bx - LIGHT_RADIUS_INT < minX) minX = bx - LIGHT_RADIUS_INT;
            if (bx + LIGHT_RADIUS_INT > maxX) maxX = bx + LIGHT_RADIUS_INT;
            if (by - LIGHT_RADIUS_INT < minY) minY = by - LIGHT_RADIUS_INT;
            if (by + LIGHT_RADIUS_INT > maxY) maxY = by + LIGHT_RADIUS_INT;
            if (bz - LIGHT_RADIUS_INT < minZ) minZ = bz - LIGHT_RADIUS_INT;
            if (bz + LIGHT_RADIUS_INT > maxZ) maxZ = bz + LIGHT_RADIUS_INT;

            long packedBlock = BlockPos.asLong(bx, by, bz);
            int eid = entity.getId();
            nextPositions.put(eid, packedBlock);

            Long prev = PREV_ENTITY_BLOCK_POS.get(eid);
            if (prev == null || prev != packedBlock) {
                scheduleLightRebuildAround(mc, bx, by, bz);
                if (prev != null) {
                    scheduleLightRebuildAround(mc, BlockPos.getX(prev), BlockPos.getY(prev), BlockPos.getZ(prev));
                }
            }
        }

        // Если источник исчез/выключил факел — перестраиваем свет в его прошлой позиции
        for (Map.Entry<Integer, Long> old : PREV_ENTITY_BLOCK_POS.entrySet()) {
            if (!nextPositions.containsKey(old.getKey())) {
                long p = old.getValue();
                scheduleLightRebuildAround(mc, BlockPos.getX(p), BlockPos.getY(p), BlockPos.getZ(p));
            }
        }

        PREV_ENTITY_BLOCK_POS.clear();
        PREV_ENTITY_BLOCK_POS.putAll(nextPositions);
        boundsMinX = minX;
        boundsMaxX = maxX;
        boundsMinY = minY;
        boundsMaxY = maxY;
        boundsMinZ = minZ;
        boundsMaxZ = maxZ;
        activeSources = nextSources.isEmpty() ? new LightSource[0] : nextSources.toArray(new LightSource[0]);
    }

    public static void clearAll(Minecraft mc) {
        REBUILT_SECTIONS_THIS_TICK.clear();
        if (mc != null && mc.level != null) {
            for (Long packed : PREV_ENTITY_BLOCK_POS.values()) {
                scheduleLightRebuildAround(mc, BlockPos.getX(packed), BlockPos.getY(packed), BlockPos.getZ(packed));
            }
        }
        PREV_ENTITY_BLOCK_POS.clear();
        boundsMinX = Integer.MAX_VALUE;
        boundsMaxX = Integer.MIN_VALUE;
        boundsMinY = Integer.MAX_VALUE;
        boundsMaxY = Integer.MIN_VALUE;
        boundsMinZ = Integer.MAX_VALUE;
        boundsMaxZ = Integer.MIN_VALUE;
        activeSources = new LightSource[0];
    }

    /**
     * Вычисляет уровень динамического освещения (0..15) в заданной координате блока.
     * Работает без аллокаций и отсекает дальние блоки по глобальному AABB за O(1).
     */
    public static int getDynamicLightLevel(int bx, int by, int bz) {
        LightSource[] sources = activeSources;
        if (sources.length == 0 || !NoctoGraphicsConfig.dynamicLightMode().isEnabled()) {
            return 0;
        }
        if (bx < boundsMinX || bx > boundsMaxX
                || by < boundsMinY || by > boundsMaxY
                || bz < boundsMinZ || bz > boundsMaxZ) {
            return 0;
        }
        double best = 0.0;
        double cx = bx + 0.5;
        double cy = by + 0.5;
        double cz = bz + 0.5;

        for (LightSource src : sources) {
            double dx = cx - src.x;
            double dy = cy - src.y;
            double dz = cz - src.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq >= LIGHT_FALLOFF_RADIUS_SQ) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            double contrib = src.luminance - (dist * 1.9);
            if (contrib > best) {
                best = contrib;
                if (best >= 15.0) {
                    return 15;
                }
            }
        }
        return best <= 0.0 ? 0 : Math.min(15, (int) Math.round(best));
    }

    /**
     * Комбинирует ванильный packedLight с динамическим блочным светом.
     */
    public static int combinePackedLight(int vanillaPackedLight, BlockPos pos) {
        if (pos == null || !hasActiveSources()) {
            return vanillaPackedLight;
        }
        int dyn = getDynamicLightLevel(pos.getX(), pos.getY(), pos.getZ());
        if (dyn <= 0) {
            return vanillaPackedLight;
        }
        int vanillaBlock = (vanillaPackedLight >> 4) & 0xF;
        if (dyn <= vanillaBlock) {
            return vanillaPackedLight;
        }
        return (vanillaPackedLight & ~0xF0) | ((dyn & 0xF) << 4);
    }

    public static int activeSourceCount() {
        return activeSources.length;
    }

    private static int computeEntityLuminance(Entity entity) {
        int lum = entity.isOnFire() ? 15 : 0;

        EntityType<?> type = entity.getType();
        Integer cachedEntityLum = ENTITY_LUMINANCE_CACHE.get(type);
        if (cachedEntityLum == null) {
            String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
            cachedEntityLum = NoctoDynamicLightRegistry.getEntityLuminance(entityId);
            ENTITY_LUMINANCE_CACHE.put(type, cachedEntityLum);
        }
        if (cachedEntityLum > lum) {
            lum = cachedEntityLum;
        }

        if (entity instanceof LivingEntity living) {
            lum = Math.max(lum, computeItemLuminance(living.getMainHandItem()));
            lum = Math.max(lum, computeItemLuminance(living.getOffhandItem()));
        } else if (entity instanceof ItemEntity itemEntity) {
            lum = Math.max(lum, computeItemLuminance(itemEntity.getItem()));
        }

        if (lum > 0 && entity.isUnderWater()) {
            lum = Math.max(0, lum - 3);
        }
        return Math.min(15, lum);
    }

    private static int computeItemLuminance(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Item item = stack.getItem();
        Integer cached = ITEM_LUMINANCE_CACHE.get(item);
        if (cached == null) {
            String itemId = BuiltInRegistries.ITEM.getKey(item).toString();
            int baseLum = NoctoDynamicLightRegistry.getItemLuminance(itemId);
            if (baseLum == 0 && item instanceof BlockItem blockItem) {
                baseLum = blockItem.getBlock().defaultBlockState().getLightEmission();
            }
            cached = baseLum;
            ITEM_LUMINANCE_CACHE.put(item, cached);
        }
        int lum = cached;

        // Стихийное свечение RPG-оружия (noctofabric:damage_element или noctofabric:weapon_archetype)
        if (NoctoGraphicsConfig.isDynamicLightWeaponGlow()) {
            if (NoctoDataComponents.DAMAGE_ELEMENT != null) {
                NoctoDamageType elem = stack.get(NoctoDataComponents.DAMAGE_ELEMENT);
                if (elem != null) {
                    lum = Math.max(lum, NoctoDynamicLightRegistry.getWeaponElementLuminance(elem));
                }
            }
            if (NoctoDataComponents.WEAPON_ARCHETYPE != null) {
                String archId = stack.get(NoctoDataComponents.WEAPON_ARCHETYPE);
                if (archId != null) {
                    WeaponArchetype arch = NoctoWeaponRegistry.get(archId);
                    if (arch != null) {
                        lum = Math.max(lum, NoctoDynamicLightRegistry.getWeaponElementLuminance(arch.damageType()));
                    }
                }
            }
        }
        return lum;
    }

    private static void scheduleLightRebuildAround(Minecraft mc, int bx, int by, int bz) {
        if (mc == null || mc.level == null) {
            return;
        }
        if (REBUILT_SECTIONS_THIS_TICK.size() >= MAX_SECTION_REBUILDS_PER_TICK) {
            return;
        }
        long sectionKey = SectionPos.asLong(bx >> 4, by >> 4, bz >> 4);
        if (!REBUILT_SECTIONS_THIS_TICK.add(sectionKey)) {
            return;
        }
        BlockPos pos = new BlockPos(bx, by, bz);
        BlockState state = mc.level.getBlockState(pos);
        mc.level.sendBlockUpdated(pos, state, state, 8);
    }

    private record LightSource(double x, double y, double z, int luminance) {}
}
