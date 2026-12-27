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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Встроенный клиентский движок динамического освещения NoctoFabric (включён по умолчанию):
 *  - 0 нагрузки на сервер (чисто клиентское освещение без установки фейковых блоков).
 *  - Поддерживает факелы/фонари в основной и второй руке, выброшенные предметы, горящих мобов,
 *    кастомные источники из NoctoDynamicLightRegistry и стихийное свечение RPG-оружия.
 *  - Обновляет затронутые секции чанков только при смещении источника в новый блок.
 */
public final class NoctoDynamicLightsEngine {
    private static final double LIGHT_FALLOFF_RADIUS = 7.75;
    private static final double LIGHT_FALLOFF_RADIUS_SQ = LIGHT_FALLOFF_RADIUS * LIGHT_FALLOFF_RADIUS;

    private static volatile LightSource[] activeSources = new LightSource[0];
    private static final Map<Integer, Long> PREV_ENTITY_BLOCK_POS = new HashMap<>();
    private static int tickCounter = 0;

    private NoctoDynamicLightsEngine() {}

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

            long packedBlock = BlockPos.asLong(BlockPos.containing(ex, ey, ez).getX(),
                    BlockPos.containing(ex, ey, ez).getY(),
                    BlockPos.containing(ex, ey, ez).getZ());
            int eid = entity.getId();
            nextPositions.put(eid, packedBlock);

            Long prev = PREV_ENTITY_BLOCK_POS.get(eid);
            if (prev == null || prev != packedBlock) {
                scheduleLightRebuildAround(mc, ex, ey, ez);
                if (prev != null) {
                    BlockPos oldPos = BlockPos.of(prev);
                    scheduleLightRebuildAround(mc, oldPos.getX(), oldPos.getY(), oldPos.getZ());
                }
            }
        }

        // Если источник исчез/выключил факел — перестраиваем свет в его прошлой позиции
        for (Map.Entry<Integer, Long> old : PREV_ENTITY_BLOCK_POS.entrySet()) {
            if (!nextPositions.containsKey(old.getKey())) {
                BlockPos oldPos = BlockPos.of(old.getValue());
                scheduleLightRebuildAround(mc, oldPos.getX(), oldPos.getY(), oldPos.getZ());
            }
        }

        PREV_ENTITY_BLOCK_POS.clear();
        PREV_ENTITY_BLOCK_POS.putAll(nextPositions);
        activeSources = nextSources.toArray(new LightSource[0]);
    }

    public static void clearAll(Minecraft mc) {
        if (mc != null && mc.levelRenderer != null) {
            for (Long packed : PREV_ENTITY_BLOCK_POS.values()) {
                BlockPos pos = BlockPos.of(packed);
                scheduleLightRebuildAround(mc, pos.getX(), pos.getY(), pos.getZ());
            }
        }
        PREV_ENTITY_BLOCK_POS.clear();
        activeSources = new LightSource[0];
    }

    /**
     * Вычисляет уровень динамического освещения (0..15) в заданной координате блока.
     * Работает без аллокаций по компактному массиву активных источников.
     */
    public static int getDynamicLightLevel(int bx, int by, int bz) {
        if (!NoctoGraphicsConfig.dynamicLightMode().isEnabled()) {
            return 0;
        }
        LightSource[] sources = activeSources;
        if (sources.length == 0) {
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
        if (pos == null || activeSources.length == 0 || !NoctoGraphicsConfig.dynamicLightMode().isEnabled()) {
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
        int lum = 0;

        if (entity.isOnFire()) {
            lum = 15;
        }

        String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        lum = Math.max(lum, NoctoDynamicLightRegistry.getEntityLuminance(entityId));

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
        int lum = 0;
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        lum = Math.max(lum, NoctoDynamicLightRegistry.getItemLuminance(itemId));

        // Автоподдержка любых светящихся блоков из контент-модов (если блок сам излучает свет)
        if (lum == 0 && stack.getItem() instanceof BlockItem blockItem) {
            BlockState defState = blockItem.getBlock().defaultBlockState();
            lum = Math.max(lum, defState.getLightEmission());
        }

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

    private static void scheduleLightRebuildAround(Minecraft mc, double x, double y, double z) {
        if (mc == null || mc.level == null) {
            return;
        }
        BlockPos pos = BlockPos.containing(x, y, z);
        BlockState state = mc.level.getBlockState(pos);
        mc.level.sendBlockUpdated(pos, state, state, 8);
    }

    private record LightSource(double x, double y, double z, int luminance) {}
}
