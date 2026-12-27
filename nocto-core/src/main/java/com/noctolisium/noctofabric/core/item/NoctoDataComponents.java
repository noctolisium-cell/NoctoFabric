package com.noctolisium.noctofabric.core.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.item.ItemCombatStatsData;
import com.noctolisium.noctofabric.api.item.ItemRarityTier;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Нативные DataComponentType ядра NoctoFabric под Minecraft 26.4.1:
 *  - noctofabric:combat_stats   (плоские и процентные RPG-статы на оружии/броне/артефактах)
 *  - noctofabric:damage_element (стихия удара оружия: PHYSICAL / HEAT / ELECTRIC / CRYO / NATURE / AETHER / TRUE_DAMAGE)
 *  - noctofabric:rarity_tier    (редкость предмета: COMMON .. MYTHIC)
 *  - noctofabric:flight_grant   (маркер предмета, дающего полёт/левитацию/глайд для анти-кика сервера)
 *
 * Любой контент-мод или датапак может вешать эти компоненты прямо в JSON предметов и лута.
 */
public final class NoctoDataComponents {
    private static volatile boolean registered = false;

    public static final Codec<ItemCombatStatsData> COMBAT_STATS_CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.unboundedMap(Codec.STRING, Codec.DOUBLE)
                            .optionalFieldOf("flat", Map.of())
                            .forGetter(ItemCombatStatsData::flatStats),
                    Codec.unboundedMap(Codec.STRING, Codec.DOUBLE)
                            .optionalFieldOf("percent", Map.of())
                            .forGetter(ItemCombatStatsData::percentStats)
            ).apply(instance, ItemCombatStatsData::new)
    );

    public static final StreamCodec<ByteBuf, ItemCombatStatsData> COMBAT_STATS_STREAM_CODEC = StreamCodec.of(
            (buf, data) -> {
                ByteBufCodecs.VAR_INT.encode(buf, data.flatStats().size());
                for (Map.Entry<String, Double> e : data.flatStats().entrySet()) {
                    ByteBufCodecs.STRING_UTF8.encode(buf, e.getKey());
                    ByteBufCodecs.DOUBLE.encode(buf, e.getValue());
                }
                ByteBufCodecs.VAR_INT.encode(buf, data.percentStats().size());
                for (Map.Entry<String, Double> e : data.percentStats().entrySet()) {
                    ByteBufCodecs.STRING_UTF8.encode(buf, e.getKey());
                    ByteBufCodecs.DOUBLE.encode(buf, e.getValue());
                }
            },
            buf -> {
                int flatCount = ByteBufCodecs.VAR_INT.decode(buf);
                Map<String, Double> flat = new LinkedHashMap<>(Math.max(4, flatCount));
                for (int i = 0; i < flatCount; i++) {
                    flat.put(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.DOUBLE.decode(buf));
                }
                int pctCount = ByteBufCodecs.VAR_INT.decode(buf);
                Map<String, Double> pct = new LinkedHashMap<>(Math.max(4, pctCount));
                for (int i = 0; i < pctCount; i++) {
                    pct.put(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.DOUBLE.decode(buf));
                }
                return new ItemCombatStatsData(flat, pct);
            }
    );

    public static final Codec<NoctoDamageType> DAMAGE_ELEMENT_CODEC = Codec.STRING.xmap(
            NoctoDataComponents::parseDamageType,
            Enum::name
    );

    public static final StreamCodec<ByteBuf, NoctoDamageType> DAMAGE_ELEMENT_STREAM_CODEC = ByteBufCodecs.BYTE.map(
            NoctoDamageType::fromNativeId,
            type -> (byte) type.nativeId()
    );

    public static final Codec<ItemRarityTier> RARITY_TIER_CODEC = Codec.STRING.xmap(
            ItemRarityTier::parse,
            Enum::name
    );

    public static final StreamCodec<ByteBuf, ItemRarityTier> RARITY_TIER_STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            ItemRarityTier::fromStars,
            ItemRarityTier::stars
    );

    public static DataComponentType<ItemCombatStatsData> COMBAT_STATS;
    public static DataComponentType<NoctoDamageType> DAMAGE_ELEMENT;
    public static DataComponentType<ItemRarityTier> RARITY_TIER;
    public static DataComponentType<Boolean> FLIGHT_GRANT;
    public static DataComponentType<String> WEAPON_ARCHETYPE;

    private NoctoDataComponents() {}

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        COMBAT_STATS = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "combat_stats"),
                DataComponentType.<ItemCombatStatsData>builder()
                        .persistent(COMBAT_STATS_CODEC)
                        .networkSynchronized(COMBAT_STATS_STREAM_CODEC)
                        .build()
        );

        DAMAGE_ELEMENT = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "damage_element"),
                DataComponentType.<NoctoDamageType>builder()
                        .persistent(DAMAGE_ELEMENT_CODEC)
                        .networkSynchronized(DAMAGE_ELEMENT_STREAM_CODEC)
                        .build()
        );

        RARITY_TIER = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "rarity_tier"),
                DataComponentType.<ItemRarityTier>builder()
                        .persistent(RARITY_TIER_CODEC)
                        .networkSynchronized(RARITY_TIER_STREAM_CODEC)
                        .build()
        );

        FLIGHT_GRANT = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "flight_grant"),
                DataComponentType.<Boolean>builder()
                        .persistent(Codec.BOOL)
                        .networkSynchronized(ByteBufCodecs.BOOL)
                        .build()
        );

        WEAPON_ARCHETYPE = Registry.register(
                BuiltInRegistries.DATA_COMPONENT_TYPE,
                Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "weapon_archetype"),
                DataComponentType.<String>builder()
                        .persistent(Codec.STRING)
                        .networkSynchronized(ByteBufCodecs.STRING_UTF8)
                        .build()
        );
    }

    private static NoctoDamageType parseDamageType(String raw) {
        if (raw == null || raw.isBlank()) {
            return NoctoDamageType.PHYSICAL;
        }
        try {
            return NoctoDamageType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return NoctoDamageType.PHYSICAL;
        }
    }
}
