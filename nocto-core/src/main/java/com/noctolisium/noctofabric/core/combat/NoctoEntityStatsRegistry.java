package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.api.combat.EntityCombatStats;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.SkillTreeEvents;
import com.noctolisium.noctofabric.api.event.SubscribeEvent;
import com.noctolisium.noctofabric.api.skill.StatModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Центральный реестр атрибутных боевых статов сущностей (стоковые статы + артефакты + классовые ветки).
 * Автоматически синхронизируется с пересчётом веток прокачки через NoctoEventBus.CORE.
 */
public final class NoctoEntityStatsRegistry {
    private static final Map<UUID, EntityCombatStats> PROFILES = new ConcurrentHashMap<>();
    private static volatile boolean listenerRegistered = false;

    private NoctoEntityStatsRegistry() {}

    public static void init() {
        if (!listenerRegistered) {
            listenerRegistered = true;
            NoctoEventBus.CORE.register(new SkillTreeSyncListener());
        }
    }

    public static EntityCombatStats getOrCreate(UUID entityUuid) {
        return PROFILES.computeIfAbsent(entityUuid, _ -> new EntityCombatStats());
    }

    public static EntityCombatStats get(UUID entityUuid) {
        return entityUuid == null ? null : PROFILES.get(entityUuid);
    }

    public static void evict(UUID entityUuid) {
        if (entityUuid != null) {
            PROFILES.remove(entityUuid);
        }
    }

    private static final class SkillTreeSyncListener {
        @SubscribeEvent
        public void onSkillStatsRecalculated(SkillTreeEvents.StatProfileRecalculatedEvent event) {
            EntityCombatStats stats = getOrCreate(event.playerUuid());
            List<StatModifier> mods = new ArrayList<>();
            event.profile().asMap().forEach((key, val) ->
                    mods.add(new StatModifier(key, StatModifier.Operation.FLAT, val))
            );
            stats.setSourceModifiers("skilltree:" + event.classId(), mods);
        }
    }
}
