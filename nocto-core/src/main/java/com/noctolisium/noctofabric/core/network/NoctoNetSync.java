package com.noctolisium.noctofabric.core.network;

import com.noctolisium.noctofabric.api.combat.EntityCombatStats;
import com.noctolisium.noctofabric.api.config.DefenseMode;
import com.noctolisium.noctofabric.api.config.NoctoCombatConfig;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.SkillTreeEvents;
import com.noctolisium.noctofabric.api.event.SubscribeEvent;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.combat.EntityReactionState;
import com.noctolisium.noctofabric.core.combat.NoctoEntityStatsRegistry;
import com.noctolisium.noctofabricapi.lifecycle.NoctoServerLifecycleEvents;
import com.noctolisium.noctofabricapi.networking.NoctoNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ядровый сетевой слой NoctoNetSync (Minecraft 26.4.1: CustomPacketPayload + StreamCodec).
 * Реализует:
 * 1. DamageNumberS2C  — компактные пакеты всплывающих цифр урона (стихия, HP, щит, крит) игрокам в радиусе 64 блоков.
 * 2. ReactionDeltaS2C — дельта-синхронизация стаков Arts/Vulnerable и битовой маски реакций Endfield (шлётся только при изменении).
 * 3. StatDeltaSyncS2C — побитовая дельта-синхронизация боевых статов и режима брони DefenseMode локального игрока.
 */
public final class NoctoNetSync {
    private static final double BROADCAST_RADIUS_SQR = 64.0 * 64.0;
    private static final float EPSILON = 0.0005f;

    // Биты dirtyMask для StatDeltaSyncS2C
    public static final int BIT_DEFENSE_MODE = 1 << 0;
    public static final int BIT_DEFENSE      = 1 << 1;
    public static final int BIT_ATK          = 1 << 2;
    public static final int BIT_CRIT_CHANCE  = 1 << 3;
    public static final int BIT_CRIT_MULT    = 1 << 4;
    public static final int BIT_ARMOR_PEN    = 1 << 5;
    public static final int BIT_FLAT_PEN     = 1 << 6;
    public static final int BIT_RES_PHYSICAL = 1 << 7;
    public static final int BIT_RES_HEAT     = 1 << 8;
    public static final int BIT_RES_ELECTRIC = 1 << 9;
    public static final int BIT_RES_CRYO     = 1 << 10;
    public static final int BIT_RES_NATURE   = 1 << 11;
    public static final int BIT_RES_AETHER   = 1 << 12;
    public static final int FULL_STAT_MASK   = (1 << 13) - 1;

    private static final Map<UUID, Integer> LAST_REACTION_PACKED = new ConcurrentHashMap<>();
    private static final Map<UUID, StatSnapshot> LAST_STAT_SNAPSHOT = new ConcurrentHashMap<>();
    private static volatile MinecraftServer activeServer;

    private NoctoNetSync() {}

    // =========================================================================
    // 1. S2C Пакет всплывающих цифр урона
    // =========================================================================
    public record DamageNumberS2C(
            int entityId,
            float x,
            float y,
            float z,
            byte damageTypeNativeId,
            float hpDamage,
            float shieldAbsorbed,
            boolean crit
    ) implements CustomPacketPayload {
        public static final Type<DamageNumberS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "damage_number"));

        public static final StreamCodec<RegistryFriendlyByteBuf, DamageNumberS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeVarInt(p.entityId());
                            buf.writeFloat(p.x());
                            buf.writeFloat(p.y());
                            buf.writeFloat(p.z());
                            buf.writeByte(p.damageTypeNativeId());
                            buf.writeFloat(p.hpDamage());
                            buf.writeFloat(p.shieldAbsorbed());
                            buf.writeBoolean(p.crit());
                        },
                        buf -> new DamageNumberS2C(
                                buf.readVarInt(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readByte(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readBoolean()
                        )
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // =========================================================================
    // 2. S2C Дельта-пакет активных статусов и реакций Endfield на сущности
    // =========================================================================
    public record ReactionDeltaS2C(
            int entityId,
            byte artsElementNativeId,
            byte artsStacks,
            byte vulnerableStacks,
            byte activeReactionMask
    ) implements CustomPacketPayload {
        public static final Type<ReactionDeltaS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "reaction_delta"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ReactionDeltaS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeVarInt(p.entityId());
                            buf.writeByte(p.artsElementNativeId());
                            buf.writeByte(p.artsStacks());
                            buf.writeByte(p.vulnerableStacks());
                            buf.writeByte(p.activeReactionMask());
                        },
                        buf -> new ReactionDeltaS2C(
                                buf.readVarInt(),
                                buf.readByte(),
                                buf.readByte(),
                                buf.readByte(),
                                buf.readByte()
                        )
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // =========================================================================
    // 3. S2C Побитовый дельта-пакет боевых статов локального игрока
    // =========================================================================
    public record StatDeltaSyncS2C(
            int dirtyMask,
            byte defenseModeOrdinal,
            float defense,
            float atk,
            float critChance,
            float critMultiplier,
            float armorPenPct,
            float flatPen,
            float resPhysical,
            float resHeat,
            float resElectric,
            float resCryo,
            float resNature,
            float resAether
    ) implements CustomPacketPayload {
        public static final Type<StatDeltaSyncS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "stat_delta"));

        public static final StreamCodec<RegistryFriendlyByteBuf, StatDeltaSyncS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            int mask = p.dirtyMask();
                            buf.writeShort(mask);
                            if ((mask & BIT_DEFENSE_MODE) != 0) buf.writeByte(p.defenseModeOrdinal());
                            if ((mask & BIT_DEFENSE) != 0) buf.writeFloat(p.defense());
                            if ((mask & BIT_ATK) != 0) buf.writeFloat(p.atk());
                            if ((mask & BIT_CRIT_CHANCE) != 0) buf.writeFloat(p.critChance());
                            if ((mask & BIT_CRIT_MULT) != 0) buf.writeFloat(p.critMultiplier());
                            if ((mask & BIT_ARMOR_PEN) != 0) buf.writeFloat(p.armorPenPct());
                            if ((mask & BIT_FLAT_PEN) != 0) buf.writeFloat(p.flatPen());
                            if ((mask & BIT_RES_PHYSICAL) != 0) buf.writeFloat(p.resPhysical());
                            if ((mask & BIT_RES_HEAT) != 0) buf.writeFloat(p.resHeat());
                            if ((mask & BIT_RES_ELECTRIC) != 0) buf.writeFloat(p.resElectric());
                            if ((mask & BIT_RES_CRYO) != 0) buf.writeFloat(p.resCryo());
                            if ((mask & BIT_RES_NATURE) != 0) buf.writeFloat(p.resNature());
                            if ((mask & BIT_RES_AETHER) != 0) buf.writeFloat(p.resAether());
                        },
                        buf -> {
                            int mask = buf.readUnsignedShort();
                            byte mode = (mask & BIT_DEFENSE_MODE) != 0 ? buf.readByte() : 0;
                            float def = (mask & BIT_DEFENSE) != 0 ? buf.readFloat() : 0.0f;
                            float atk = (mask & BIT_ATK) != 0 ? buf.readFloat() : 0.0f;
                            float cc = (mask & BIT_CRIT_CHANCE) != 0 ? buf.readFloat() : 0.0f;
                            float cm = (mask & BIT_CRIT_MULT) != 0 ? buf.readFloat() : 0.0f;
                            float ap = (mask & BIT_ARMOR_PEN) != 0 ? buf.readFloat() : 0.0f;
                            float fp = (mask & BIT_FLAT_PEN) != 0 ? buf.readFloat() : 0.0f;
                            float rPhys = (mask & BIT_RES_PHYSICAL) != 0 ? buf.readFloat() : 0.0f;
                            float rHeat = (mask & BIT_RES_HEAT) != 0 ? buf.readFloat() : 0.0f;
                            float rElec = (mask & BIT_RES_ELECTRIC) != 0 ? buf.readFloat() : 0.0f;
                            float rCryo = (mask & BIT_RES_CRYO) != 0 ? buf.readFloat() : 0.0f;
                            float rNat = (mask & BIT_RES_NATURE) != 0 ? buf.readFloat() : 0.0f;
                            float rAeth = (mask & BIT_RES_AETHER) != 0 ? buf.readFloat() : 0.0f;
                            return new StatDeltaSyncS2C(mask, mode, def, atk, cc, cm, ap, fp, rPhys, rHeat, rElec, rCryo, rNat, rAeth);
                        }
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // =========================================================================
    // 4. S2C Дельта-пакет многослойного щита и полоски Stagger сущности
    // =========================================================================
    public record DefenseDeltaS2C(
            int entityId,
            float totalShield,
            float maxShield,
            float staggerCurrent,
            float staggerMax,
            boolean staggered,
            int staggerTicksLeft
    ) implements CustomPacketPayload {
        public static final Type<DefenseDeltaS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "defense_delta"));

        public static final StreamCodec<RegistryFriendlyByteBuf, DefenseDeltaS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeVarInt(p.entityId());
                            buf.writeFloat(p.totalShield());
                            buf.writeFloat(p.maxShield());
                            buf.writeFloat(p.staggerCurrent());
                            buf.writeFloat(p.staggerMax());
                            buf.writeBoolean(p.staggered());
                            buf.writeVarInt(p.staggerTicksLeft());
                        },
                        buf -> new DefenseDeltaS2C(
                                buf.readVarInt(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readBoolean(),
                                buf.readVarInt()
                        )
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // =========================================================================
    // 5. S2C Сигнал мгновенного межпространственного телепорта (обход LevelLoadingScreen)
    // =========================================================================
    public record FastTeleportHintS2C(int durationMs) implements CustomPacketPayload {
        public static final Type<FastTeleportHintS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "fast_tp_hint"));

        public static final StreamCodec<RegistryFriendlyByteBuf, FastTeleportHintS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> buf.writeVarInt(p.durationMs()),
                        buf -> new FastTeleportHintS2C(buf.readVarInt())
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static final Map<UUID, DefenseSnapshot> LAST_DEFENSE_SNAPSHOT = new ConcurrentHashMap<>();

    private record DefenseSnapshot(
            float totalShield,
            float maxShield,
            float staggerCurrent,
            float staggerMax,
            boolean staggered,
            int staggerTicksLeft
    ) {}

    // =========================================================================
    // Регистрация и серверные хелперы отправки
    // =========================================================================

    public static void registerCommon() {
        NoctoNetworking.registerS2C(DamageNumberS2C.TYPE, DamageNumberS2C.CODEC);
        NoctoNetworking.registerS2C(ReactionDeltaS2C.TYPE, ReactionDeltaS2C.CODEC);
        NoctoNetworking.registerS2C(StatDeltaSyncS2C.TYPE, StatDeltaSyncS2C.CODEC);
        NoctoNetworking.registerS2C(DefenseDeltaS2C.TYPE, DefenseDeltaS2C.CODEC);
        NoctoNetworking.registerS2C(FastTeleportHintS2C.TYPE, FastTeleportHintS2C.CODEC);

        NoctoServerLifecycleEvents.PLAYER_JOIN.register(player -> {
            if (player.level().getServer() != null) {
                activeServer = player.level().getServer();
            }
            LAST_STAT_SNAPSHOT.remove(player.getUUID());
            syncPlayerStats(player, true);
        });

        NoctoServerLifecycleEvents.PLAYER_DISCONNECT.register(player -> {
            UUID uuid = player.getUUID();
            LAST_STAT_SNAPSHOT.remove(uuid);
            LAST_REACTION_PACKED.remove(uuid);
            LAST_DEFENSE_SNAPSHOT.remove(uuid);
        });

        NoctoEventBus.CORE.register(new StatRecalcSyncListener());
    }

    public static void bindServer(MinecraftServer server) {
        activeServer = server;
    }

    public static void clearServerCaches() {
        activeServer = null;
        LAST_REACTION_PACKED.clear();
        LAST_STAT_SNAPSHOT.clear();
        LAST_DEFENSE_SNAPSHOT.clear();
    }

    /**
     * Рассылает всплывающую цифру урона всем игрокам в радиусе 64 блоков от цели.
     */
    public static void broadcastDamageNumber(
            ServerLevel level,
            LivingEntity victim,
            NoctoDamageType damageType,
            double hpDamage,
            double shieldAbsorbed,
            boolean crit
    ) {
        if (level == null || victim == null || (hpDamage <= 0.0 && shieldAbsorbed <= 0.0)) {
            return;
        }
        NoctoDamageType safeType = damageType != null ? damageType : NoctoDamageType.PHYSICAL;
        DamageNumberS2C payload = new DamageNumberS2C(
                victim.getId(),
                (float) victim.getX(),
                (float) (victim.getY() + victim.getBbHeight() * 0.75),
                (float) victim.getZ(),
                (byte) safeType.nativeId(),
                (float) hpDamage,
                (float) shieldAbsorbed,
                crit
        );
        broadcastNear(level, victim, payload);
    }

    /**
     * Дельта-синхронизация реакций Endfield: пакет уходит по сети ТОЛЬКО если изменились стаки или активная битовая маска.
     */
    public static void syncReactionDeltaIfChanged(ServerLevel level, LivingEntity entity, EntityReactionState state) {
        if (level == null || entity == null || state == null) {
            return;
        }
        byte elemId;
        byte artsStacks;
        byte vulnStacks;
        byte mask;

        synchronized (state) {
            elemId = (state.activeArtsElement != null && state.artsTicksLeft > 0 && state.artsStacks > 0)
                    ? (byte) state.activeArtsElement.nativeId()
                    : (byte) -1;
            artsStacks = elemId >= 0 ? (byte) state.artsStacks : 0;
            vulnStacks = state.vulnerableTicksLeft > 0 ? (byte) state.vulnerableStacks : 0;

            int m = 0;
            if (state.combustionTicksLeft > 0) m |= ClientSyncEvents.MASK_COMBUSTION;
            if (state.electrificationTicksLeft > 0) m |= ClientSyncEvents.MASK_ELECTRIFICATION;
            if (state.solidificationTicksLeft > 0) m |= ClientSyncEvents.MASK_SOLIDIFICATION;
            if (state.corrosionTicksLeft > 0) m |= ClientSyncEvents.MASK_CORROSION;
            if (state.breachTicksLeft > 0) m |= ClientSyncEvents.MASK_BREACH;
            mask = (byte) m;
        }

        int packed = ((elemId & 0xFF) << 24)
                | ((artsStacks & 0xFF) << 16)
                | ((vulnStacks & 0xFF) << 8)
                | (mask & 0xFF);

        UUID uuid = entity.getUUID();
        Integer previous = LAST_REACTION_PACKED.get(uuid);
        if (previous != null && previous == packed) {
            return;
        }

        if (elemId == -1 && artsStacks == 0 && vulnStacks == 0 && mask == 0) {
            LAST_REACTION_PACKED.remove(uuid);
        } else {
            LAST_REACTION_PACKED.put(uuid, packed);
        }

        ReactionDeltaS2C payload = new ReactionDeltaS2C(entity.getId(), elemId, artsStacks, vulnStacks, mask);
        broadcastNear(level, entity, payload);
    }

    public static void clearReactionCache(UUID entityUuid) {
        if (entityUuid != null) {
            LAST_REACTION_PACKED.remove(entityUuid);
        }
    }

    /**
     * Дельта-синхронизация многослойного щита и полоски Stagger сущности.
     * При активном оглушении шлёт обновление таймера с шагом ~5 тиков (0.25 сек), чтобы не спамить сеть каждый тик.
     */
    public static void syncDefenseDeltaIfChanged(
            ServerLevel level,
            LivingEntity entity,
            float totalShield,
            float maxShield,
            float staggerCurrent,
            float staggerMax,
            boolean staggered,
            int staggerTicksLeft
    ) {
        if (level == null || entity == null) {
            return;
        }
        UUID uuid = entity.getUUID();
        DefenseSnapshot prev = LAST_DEFENSE_SNAPSHOT.get(uuid);
        boolean changed = prev == null
                || diff(prev.totalShield(), totalShield)
                || diff(prev.maxShield(), maxShield)
                || Math.abs(prev.staggerCurrent() - staggerCurrent) > 0.25f
                || diff(prev.staggerMax(), staggerMax)
                || prev.staggered() != staggered
                || (staggered && Math.abs(prev.staggerTicksLeft() - staggerTicksLeft) >= 5);
        if (!changed) {
            return;
        }

        if (totalShield <= 0.0f && staggerCurrent <= 0.0f && !staggered) {
            LAST_DEFENSE_SNAPSHOT.remove(uuid);
        } else {
            LAST_DEFENSE_SNAPSHOT.put(uuid, new DefenseSnapshot(
                    totalShield, maxShield, staggerCurrent, staggerMax, staggered, staggerTicksLeft
            ));
        }

        DefenseDeltaS2C payload = new DefenseDeltaS2C(
                entity.getId(), totalShield, maxShield, staggerCurrent, staggerMax, staggered, staggerTicksLeft
        );
        broadcastNear(level, entity, payload);
    }

    public static void clearDefenseCache(UUID entityUuid) {
        if (entityUuid != null) {
            LAST_DEFENSE_SNAPSHOT.remove(entityUuid);
        }
    }

    public static void sendFastTeleportHint(ServerPlayer player, int durationMs) {
        if (player != null && NoctoNetworking.canSendToPlayer(player, FastTeleportHintS2C.TYPE)) {
            NoctoNetworking.sendToPlayer(player, new FastTeleportHintS2C(durationMs));
        }
    }

    /**
     * Отправляет игроку только изменившиеся статы (или полный снимок при forceFull=true).
     */
    public static void syncPlayerStats(ServerPlayer player, boolean forceFull) {
        if (player == null || !NoctoNetworking.canSendToPlayer(player, StatDeltaSyncS2C.TYPE)) {
            return;
        }
        EntityCombatStats stats = NoctoEntityStatsRegistry.getOrCreate(player.getUUID());
        DefenseMode mode = NoctoCombatConfig.getDefenseMode();

        StatSnapshot current = new StatSnapshot(
                (byte) mode.ordinal(),
                (float) stats.defense(),
                (float) stats.atk(),
                (float) stats.critChance(),
                (float) stats.critMultiplier(),
                (float) stats.armorPenPct(),
                (float) stats.flatPen(),
                (float) stats.resistance(NoctoDamageType.PHYSICAL),
                (float) stats.resistance(NoctoDamageType.HEAT),
                (float) stats.resistance(NoctoDamageType.ELECTRIC),
                (float) stats.resistance(NoctoDamageType.CRYO),
                (float) stats.resistance(NoctoDamageType.NATURE),
                (float) stats.resistance(NoctoDamageType.AETHER)
        );

        StatSnapshot prev = forceFull ? null : LAST_STAT_SNAPSHOT.get(player.getUUID());
        int mask = computeDirtyMask(prev, current);
        if (mask == 0) {
            return;
        }

        LAST_STAT_SNAPSHOT.put(player.getUUID(), current);
        NoctoNetworking.sendToPlayer(player, new StatDeltaSyncS2C(
                mask,
                current.modeOrdinal(),
                current.defense(),
                current.atk(),
                current.critChance(),
                current.critMult(),
                current.armorPen(),
                current.flatPen(),
                current.resPhysical(),
                current.resHeat(),
                current.resElectric(),
                current.resCryo(),
                current.resNature(),
                current.resAether()
        ));
    }

    public static void syncAllOnlinePlayersStats() {
        MinecraftServer server = activeServer;
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            syncPlayerStats(player, false);
        }
    }

    private static void broadcastNear(ServerLevel level, LivingEntity origin, CustomPacketPayload payload) {
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(origin) <= BROADCAST_RADIUS_SQR
                    && NoctoNetworking.canSendToPlayer(viewer, payload.type())) {
                NoctoNetworking.sendToPlayer(viewer, payload);
            }
        }
    }

    private static int computeDirtyMask(StatSnapshot prev, StatSnapshot curr) {
        if (prev == null) {
            return FULL_STAT_MASK;
        }
        int mask = 0;
        if (prev.modeOrdinal() != curr.modeOrdinal()) mask |= BIT_DEFENSE_MODE;
        if (diff(prev.defense(), curr.defense())) mask |= BIT_DEFENSE;
        if (diff(prev.atk(), curr.atk())) mask |= BIT_ATK;
        if (diff(prev.critChance(), curr.critChance())) mask |= BIT_CRIT_CHANCE;
        if (diff(prev.critMult(), curr.critMult())) mask |= BIT_CRIT_MULT;
        if (diff(prev.armorPen(), curr.armorPen())) mask |= BIT_ARMOR_PEN;
        if (diff(prev.flatPen(), curr.flatPen())) mask |= BIT_FLAT_PEN;
        if (diff(prev.resPhysical(), curr.resPhysical())) mask |= BIT_RES_PHYSICAL;
        if (diff(prev.resHeat(), curr.resHeat())) mask |= BIT_RES_HEAT;
        if (diff(prev.resElectric(), curr.resElectric())) mask |= BIT_RES_ELECTRIC;
        if (diff(prev.resCryo(), curr.resCryo())) mask |= BIT_RES_CRYO;
        if (diff(prev.resNature(), curr.resNature())) mask |= BIT_RES_NATURE;
        if (diff(prev.resAether(), curr.resAether())) mask |= BIT_RES_AETHER;
        return mask;
    }

    private static boolean diff(float a, float b) {
        return Math.abs(a - b) > EPSILON;
    }

    private record StatSnapshot(
            byte modeOrdinal,
            float defense,
            float atk,
            float critChance,
            float critMult,
            float armorPen,
            float flatPen,
            float resPhysical,
            float resHeat,
            float resElectric,
            float resCryo,
            float resNature,
            float resAether
    ) {}

    private static final class StatRecalcSyncListener {
        @SubscribeEvent
        public void onSkillStatsRecalculated(SkillTreeEvents.StatProfileRecalculatedEvent event) {
            MinecraftServer server = activeServer;
            if (server == null || event.playerUuid() == null) {
                return;
            }
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayer(event.playerUuid());
                if (player != null) {
                    syncPlayerStats(player, false);
                }
            });
        }
    }
}
