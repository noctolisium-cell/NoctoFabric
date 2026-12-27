package com.noctolisium.noctofabric.core.state;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.noctolisium.noctofabric.api.event.DamageEvents;
import com.noctolisium.noctofabric.api.event.InstanceEvents;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.StateEvents;
import com.noctolisium.noctofabric.api.event.SubscribeEvent;
import com.noctolisium.noctofabric.api.event.ZoneEvents;
import com.noctolisium.noctofabric.api.state.StateMachineDefinition;
import com.noctolisium.noctofabric.api.state.StateScope;
import com.noctolisium.noctofabric.api.state.StateTriggerRule;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Модульный движок состояний и реактивных триггеров NoctoFabric:
 * - сидит поверх NoctoEventBus.CORE (не тормозит высокочастотный бой — fast-path при отсутствии HP-правил);
 * - поддерживает 4 области видимости: WORLD, INSTANCE, PLAYER, ENTITY;
 * - валидирует переходы через зарегистрированные StateMachineDefinition;
 * - загружает декларативные JSON-триггеры из config/noctofabric/state_triggers/*.json;
 * - сохраняет персистентные стейты мира и игроков в <world>/data/noctofabric_states.json (через Virtual Threads);
 * - синхронизирует изменения и теги окружения на клиент через NoctoStateNet.
 */
public final class NoctoStateEngine {
    public static final String GLOBAL_OWNER = "global";
    private static final int MAX_CHAIN_DEPTH = 8;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final Map<String, String> WORLD_STATES = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, String>> INSTANCE_STATES = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, String>> PLAYER_STATES = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, String>> ENTITY_STATES = new ConcurrentHashMap<>();
    private static final Map<String, String> ENVIRONMENT_TAGS = new ConcurrentHashMap<>();
    private static final Set<String> FIRED_ONCE_KEYS = ConcurrentHashMap.newKeySet();

    private static final Map<String, StateMachineDefinition> STATE_MACHINES = new ConcurrentHashMap<>();
    private static final Map<String, StateTriggerRule> TRIGGER_RULES = new ConcurrentHashMap<>();
    private static volatile int hpTriggerRuleCount = 0;

    private static volatile MinecraftServer activeServer;
    private static volatile Path worldStateFile;
    private static volatile boolean initialized = false;
    private static final ThreadLocal<Integer> CHAIN_DEPTH = ThreadLocal.withInitial(() -> 0);

    private NoctoStateEngine() {}

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        NoctoEventBus.CORE.register(new EventBridge());
    }

    public static void bindAndLoadWorld(MinecraftServer server, Path configDir) {
        activeServer = server;
        WORLD_STATES.clear();
        INSTANCE_STATES.clear();
        PLAYER_STATES.clear();
        ENTITY_STATES.clear();
        ENVIRONMENT_TAGS.clear();
        FIRED_ONCE_KEYS.clear();

        if (server != null) {
            worldStateFile = server.getWorldPath(LevelResource.ROOT)
                    .resolve("data")
                    .resolve("noctofabric_states.json");
            loadPersistedStates(worldStateFile);
        }
        if (configDir != null) {
            reloadTriggerRules(configDir.resolve("noctofabric").resolve("state_triggers"));
        }
    }

    public static void saveNow() {
        Path target = worldStateFile;
        if (target == null) {
            return;
        }
        String snapshot = serializePersistedStates();
        try {
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.writeString(target, snapshot, StandardCharsets.UTF_8);
        } catch (IOException e) {
            NoctoFabricCore.LOGGER.warn("Не удалось сохранить состояния NoctoStateEngine в {}: {}", target, e.getMessage());
        }
    }

    private static void saveAsync() {
        Path target = worldStateFile;
        if (target == null) {
            return;
        }
        String snapshot = serializePersistedStates();
        Thread.ofVirtual().name("NoctoState-Save").start(() -> {
            try {
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                Files.writeString(target, snapshot, StandardCharsets.UTF_8);
            } catch (IOException e) {
                NoctoFabricCore.LOGGER.warn("Асинхронная ошибка сохранения стейтов {}: {}", target, e.getMessage());
            }
        });
    }

    // =========================================================================
    // Регистрация конечных автоматов и декларативных правил
    // =========================================================================

    public static void registerStateMachine(StateMachineDefinition def) {
        if (def == null || def.key() == null || def.key().isBlank()) {
            return;
        }
        STATE_MACHINES.put(machineId(def.scope(), def.key()), def);
    }

    public static void registerTriggerRule(StateTriggerRule rule) {
        if (rule == null || rule.id() == null || rule.id().isBlank()) {
            return;
        }
        TRIGGER_RULES.put(rule.id(), rule);
        recountHpRules();
    }

    public static void unregisterTriggerRule(String ruleId) {
        if (ruleId != null) {
            TRIGGER_RULES.remove(ruleId);
            recountHpRules();
        }
    }

    public static Map<String, StateTriggerRule> allRules() {
        return Collections.unmodifiableMap(TRIGGER_RULES);
    }

    public static Map<String, StateMachineDefinition> allMachines() {
        return Collections.unmodifiableMap(STATE_MACHINES);
    }

    private static void recountHpRules() {
        int count = 0;
        for (StateTriggerRule r : TRIGGER_RULES.values()) {
            if (r.triggerKind() == StateTriggerRule.TriggerKind.ENTITY_HP_BELOW) {
                count++;
            }
        }
        hpTriggerRuleCount = count;
    }

    // =========================================================================
    // Чтение и запись состояний
    // =========================================================================

    public static String getState(StateScope scope, String ownerId, String key) {
        if (scope == null || key == null) {
            return null;
        }
        Map<String, String> bucket = bucketForRead(scope, normalizeOwner(scope, ownerId));
        String val = bucket == null ? null : bucket.get(key);
        if (val == null) {
            StateMachineDefinition sm = STATE_MACHINES.get(machineId(scope, key));
            return sm != null ? sm.initialValue() : null;
        }
        return val;
    }

    public static Map<String, String> listStates(StateScope scope, String ownerId) {
        Map<String, String> bucket = bucketForRead(scope, normalizeOwner(scope, ownerId));
        return bucket == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(bucket));
    }

    public static boolean setState(StateScope scope, String ownerId, String key, String newValue) {
        return setState(scope, ownerId, key, newValue, null, false);
    }

    public static boolean setState(StateScope scope, String ownerId, String key, String newValue, String sourceRuleId, boolean force) {
        if (scope == null || key == null || key.isBlank()) {
            return false;
        }
        String owner = normalizeOwner(scope, ownerId);
        Map<String, String> bucket = bucketForWrite(scope, owner);
        String oldValue = bucket.get(key);

        if (!force) {
            StateMachineDefinition sm = STATE_MACHINES.get(machineId(scope, key));
            if (sm != null && !sm.canTransition(oldValue, newValue)) {
                return false;
            }
        }

        if (Objects.equals(oldValue, newValue)) {
            return false;
        }

        if (newValue == null) {
            bucket.remove(key);
        } else {
            bucket.put(key, newValue);
        }

        if (scope.isPersistent()) {
            saveAsync();
        }

        syncChangeToClients(scope, owner, key, newValue);

        int depth = CHAIN_DEPTH.get();
        if (depth < MAX_CHAIN_DEPTH) {
            CHAIN_DEPTH.set(depth + 1);
            try {
                NoctoEventBus.CORE.post(new StateEvents.StateChangedEvent(scope, owner, key, oldValue, newValue, sourceRuleId));
            } finally {
                CHAIN_DEPTH.set(depth);
            }
        }
        return true;
    }

    public static void clearOwner(StateScope scope, String ownerId) {
        if (scope == null || ownerId == null) {
            return;
        }
        switch (scope) {
            case INSTANCE -> INSTANCE_STATES.remove(ownerId);
            case ENTITY -> ENTITY_STATES.remove(ownerId);
            case PLAYER -> {
                PLAYER_STATES.remove(ownerId);
                saveAsync();
            }
            case WORLD -> {
                WORLD_STATES.clear();
                saveAsync();
            }
        }
    }

    public static String getEnvironmentTag(String dimOrInstanceId) {
        String key = (dimOrInstanceId == null || dimOrInstanceId.isBlank()) ? GLOBAL_OWNER : dimOrInstanceId;
        return ENVIRONMENT_TAGS.getOrDefault(key, ENVIRONMENT_TAGS.getOrDefault(GLOBAL_OWNER, "default"));
    }

    public static void setEnvironmentTag(String dimOrInstanceId, String newTag) {
        String key = (dimOrInstanceId == null || dimOrInstanceId.isBlank()) ? GLOBAL_OWNER : dimOrInstanceId;
        String clean = (newTag == null || newTag.isBlank()) ? "default" : newTag.trim();
        String old = ENVIRONMENT_TAGS.put(key, clean);
        if (!Objects.equals(old, clean)) {
            saveAsync();
            NoctoStateNet.broadcastToAll(activeServer, StateScope.WORLD, key, "__env_tag", clean);
            NoctoEventBus.CORE.post(new StateEvents.EnvironmentTagChangedEvent(key, old == null ? "default" : old, clean));
        }
    }

    public static void syncInitialToPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        for (var e : WORLD_STATES.entrySet()) {
            NoctoStateNet.sendToPlayer(player, StateScope.WORLD, GLOBAL_OWNER, e.getKey(), e.getValue());
        }
        String pKey = player.getUUID().toString();
        Map<String, String> pStates = PLAYER_STATES.get(pKey);
        if (pStates != null) {
            for (var e : pStates.entrySet()) {
                NoctoStateNet.sendToPlayer(player, StateScope.PLAYER, pKey, e.getKey(), e.getValue());
            }
        }
        String env = getEnvironmentTag(GLOBAL_OWNER);
        NoctoStateNet.sendToPlayer(player, StateScope.WORLD, GLOBAL_OWNER, "__env_tag", env);
    }

    private static void syncChangeToClients(StateScope scope, String owner, String key, String value) {
        MinecraftServer srv = activeServer;
        if (srv == null) {
            return;
        }
        switch (scope) {
            case WORLD, INSTANCE, ENTITY -> NoctoStateNet.broadcastToAll(srv, scope, owner, key, value);
            case PLAYER -> {
                try {
                    ServerPlayer sp = srv.getPlayerList().getPlayer(UUID.fromString(owner));
                    if (sp != null) {
                        NoctoStateNet.sendToPlayer(sp, StateScope.PLAYER, owner, key, value);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    // =========================================================================
    // Оценка реактивных триггеров (вызывается из EventBridge)
    // =========================================================================

    private static void evaluateRules(
            StateTriggerRule.TriggerKind kind,
            String matchTarget,
            double currentHpPct,
            String playerOwner,
            String instanceOwner,
            String entityOwner
    ) {
        for (StateTriggerRule rule : TRIGGER_RULES.values()) {
            if (rule.triggerKind() != kind) {
                continue;
            }
            if (rule.matchTarget() != null && !rule.matchTarget().isBlank() && !rule.matchTarget().equals("*")) {
                if (matchTarget == null || !rule.matchTarget().equalsIgnoreCase(matchTarget)) {
                    continue;
                }
            }
            if (kind == StateTriggerRule.TriggerKind.ENTITY_HP_BELOW && currentHpPct > rule.maxHpPct()) {
                continue;
            }
            String onceOwner = entityOwner != null ? entityOwner : (playerOwner != null ? playerOwner : GLOBAL_OWNER);
            String onceKey = rule.id() + "@" + onceOwner;
            if (rule.once() && FIRED_ONCE_KEYS.contains(onceKey)) {
                continue;
            }
            if (!checkRequirements(rule.requireStates(), playerOwner, instanceOwner, entityOwner)) {
                continue;
            }

            if (rule.once()) {
                FIRED_ONCE_KEYS.add(onceKey);
                saveAsync();
            }

            if (rule.mutations() != null) {
                for (StateTriggerRule.StateMutation m : rule.mutations()) {
                    String owner = resolveMutationOwner(m.scope(), playerOwner, instanceOwner, entityOwner);
                    setState(m.scope(), owner, m.key(), m.value(), rule.id(), false);
                }
            }
            if (rule.environmentTag() != null && !rule.environmentTag().isBlank()) {
                setEnvironmentTag(instanceOwner != null ? instanceOwner : GLOBAL_OWNER, rule.environmentTag());
            }
            if (rule.emitCustomEvent() != null && !rule.emitCustomEvent().isBlank()) {
                StateScope triggerScope = entityOwner != null ? StateScope.ENTITY : (playerOwner != null ? StateScope.PLAYER : StateScope.WORLD);
                NoctoEventBus.CORE.post(new StateEvents.CustomTriggerEvent(rule.emitCustomEvent(), rule.id(), triggerScope, onceOwner));
            }
        }
    }

    private static boolean checkRequirements(
            Map<String, String> reqs,
            String playerOwner,
            String instanceOwner,
            String entityOwner
    ) {
        if (reqs == null || reqs.isEmpty()) {
            return true;
        }
        for (var e : reqs.entrySet()) {
            String rawKey = e.getKey();
            String expected = e.getValue();
            StateScope scope = StateScope.WORLD;
            String key = rawKey;
            int colon = rawKey.indexOf(':');
            if (colon > 0) {
                scope = StateScope.fromId(rawKey.substring(0, colon));
                key = rawKey.substring(colon + 1);
            }
            String owner = resolveMutationOwner(scope, playerOwner, instanceOwner, entityOwner);
            String actual = getState(scope, owner, key);
            if ("*".equals(expected)) {
                if (actual == null) return false;
            } else if ("!null".equals(expected)) {
                if (actual == null || actual.isBlank()) return false;
            } else if (!Objects.equals(actual, expected)) {
                return false;
            }
        }
        return true;
    }

    private static String resolveMutationOwner(StateScope scope, String playerOwner, String instanceOwner, String entityOwner) {
        return switch (scope) {
            case WORLD -> GLOBAL_OWNER;
            case INSTANCE -> instanceOwner != null ? instanceOwner : GLOBAL_OWNER;
            case PLAYER -> playerOwner != null ? playerOwner : GLOBAL_OWNER;
            case ENTITY -> entityOwner != null ? entityOwner : GLOBAL_OWNER;
        };
    }

    // =========================================================================
    // Загрузка JSON-триггеров из config/noctofabric/state_triggers/*.json
    // =========================================================================

    public static int reloadTriggerRules(Path dir) {
        if (dir == null) {
            return 0;
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
            return 0;
        }
        int loaded = 0;
        try (var stream = Files.list(dir)) {
            List<Path> files = stream.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".json")).toList();
            for (Path f : files) {
                loaded += loadTriggerFile(f);
            }
        } catch (IOException e) {
            NoctoFabricCore.LOGGER.warn("Ошибка чтения папки триггеров {}: {}", dir, e.getMessage());
        }
        recountHpRules();
        return loaded;
    }

    private static int loadTriggerFile(Path file) {
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(raw);
            if (root.isJsonObject()) {
                StateTriggerRule rule = parseRule(root.getAsJsonObject());
                if (rule != null) {
                    TRIGGER_RULES.put(rule.id(), rule);
                    return 1;
                }
            } else if (root.isJsonArray()) {
                int c = 0;
                for (JsonElement el : root.getAsJsonArray()) {
                    if (el.isJsonObject()) {
                        StateTriggerRule rule = parseRule(el.getAsJsonObject());
                        if (rule != null) {
                            TRIGGER_RULES.put(rule.id(), rule);
                            c++;
                        }
                    }
                }
                return c;
            }
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.warn("Ошибка разбора JSON-триггера {}: {}", file.getFileName(), e.getMessage());
        }
        return 0;
    }

    private static StateTriggerRule parseRule(JsonObject obj) {
        if (!obj.has("id") || !obj.has("trigger")) {
            return null;
        }
        String id = obj.get("id").getAsString();
        StateTriggerRule.TriggerKind kind = StateTriggerRule.TriggerKind.valueOf(
                obj.get("trigger").getAsString().trim().toUpperCase(Locale.ROOT)
        );
        String target = obj.has("target") ? obj.get("target").getAsString() : "*";
        double maxHpPct = obj.has("maxHpPct") ? obj.get("maxHpPct").getAsDouble() : 1.0;
        boolean once = obj.has("once") && obj.get("once").getAsBoolean();
        String envTag = obj.has("environmentTag") ? obj.get("environmentTag").getAsString() : null;
        String emitEvent = obj.has("emitCustomEvent") ? obj.get("emitCustomEvent").getAsString() : null;

        Map<String, String> reqs = new LinkedHashMap<>();
        if (obj.has("requireStates") && obj.get("requireStates").isJsonObject()) {
            for (var e : obj.getAsJsonObject("requireStates").entrySet()) {
                reqs.put(e.getKey(), e.getValue().getAsString());
            }
        }

        List<StateTriggerRule.StateMutation> muts = new ArrayList<>();
        if (obj.has("setStates") && obj.get("setStates").isJsonArray()) {
            JsonArray arr = obj.getAsJsonArray("setStates");
            for (JsonElement el : arr) {
                if (el.isJsonObject()) {
                    JsonObject mo = el.getAsJsonObject();
                    StateScope scope = StateScope.fromId(mo.has("scope") ? mo.get("scope").getAsString() : "world");
                    String key = mo.get("key").getAsString();
                    String val = mo.has("value") && !mo.get("value").isJsonNull() ? mo.get("value").getAsString() : null;
                    muts.add(new StateTriggerRule.StateMutation(scope, key, val));
                }
            }
        }

        return new StateTriggerRule(id, kind, target, maxHpPct, reqs, muts, envTag, emitEvent, once);
    }

    // =========================================================================
    // Сериализация персистентных стейтов
    // =========================================================================

    private static String serializePersistedStates() {
        JsonObject root = new JsonObject();
        root.add("world", GSON.toJsonTree(WORLD_STATES));
        root.add("players", GSON.toJsonTree(PLAYER_STATES));
        root.add("environment", GSON.toJsonTree(ENVIRONMENT_TAGS));
        root.add("firedOnce", GSON.toJsonTree(FIRED_ONCE_KEYS));
        return GSON.toJson(root);
    }

    private static void loadPersistedStates(Path file) {
        if (!Files.exists(file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("world") && root.get("world").isJsonObject()) {
                for (var e : root.getAsJsonObject("world").entrySet()) {
                    WORLD_STATES.put(e.getKey(), e.getValue().getAsString());
                }
            }
            if (root.has("players") && root.get("players").isJsonObject()) {
                for (var pe : root.getAsJsonObject("players").entrySet()) {
                    if (pe.getValue().isJsonObject()) {
                        Map<String, String> pm = new ConcurrentHashMap<>();
                        for (var kv : pe.getValue().getAsJsonObject().entrySet()) {
                            pm.put(kv.getKey(), kv.getValue().getAsString());
                        }
                        PLAYER_STATES.put(pe.getKey(), pm);
                    }
                }
            }
            if (root.has("environment") && root.get("environment").isJsonObject()) {
                for (var e : root.getAsJsonObject("environment").entrySet()) {
                    ENVIRONMENT_TAGS.put(e.getKey(), e.getValue().getAsString());
                }
            }
            if (root.has("firedOnce") && root.get("firedOnce").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("firedOnce")) {
                    FIRED_ONCE_KEYS.add(el.getAsString());
                }
            }
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.warn("Не удалось загрузить стейты из {}: {}", file, e.getMessage());
        }
    }

    private static String machineId(StateScope scope, String key) {
        return scope.id() + ":" + key;
    }

    private static String normalizeOwner(StateScope scope, String ownerId) {
        if (scope == StateScope.WORLD || ownerId == null || ownerId.isBlank()) {
            return GLOBAL_OWNER;
        }
        return ownerId;
    }

    private static Map<String, String> bucketForRead(StateScope scope, String owner) {
        return switch (scope) {
            case WORLD -> WORLD_STATES;
            case INSTANCE -> INSTANCE_STATES.get(owner);
            case PLAYER -> PLAYER_STATES.get(owner);
            case ENTITY -> ENTITY_STATES.get(owner);
        };
    }

    private static Map<String, String> bucketForWrite(StateScope scope, String owner) {
        return switch (scope) {
            case WORLD -> WORLD_STATES;
            case INSTANCE -> INSTANCE_STATES.computeIfAbsent(owner, _ -> new ConcurrentHashMap<>());
            case PLAYER -> PLAYER_STATES.computeIfAbsent(owner, _ -> new ConcurrentHashMap<>());
            case ENTITY -> ENTITY_STATES.computeIfAbsent(owner, _ -> new ConcurrentHashMap<>());
        };
    }

    // =========================================================================
    // Подписчик на NoctoEventBus.CORE (однонаправленная интеграция поверх шины)
    // =========================================================================

    public static final class EventBridge {
        @SubscribeEvent
        public void onZoneEnter(ZoneEvents.ZoneEnterEvent event) {
            if (TRIGGER_RULES.isEmpty() || event.zone() == null) {
                return;
            }
            String owner = event.entityUuid() != null ? event.entityUuid().toString() : null;
            evaluateRules(StateTriggerRule.TriggerKind.ZONE_ENTER, event.zone().zoneId(), 1.0, owner, event.dimensionId(), owner);
        }

        @SubscribeEvent
        public void onZoneLeave(ZoneEvents.ZoneLeaveEvent event) {
            if (TRIGGER_RULES.isEmpty() || event.zone() == null) {
                return;
            }
            String owner = event.entityUuid() != null ? event.entityUuid().toString() : null;
            evaluateRules(StateTriggerRule.TriggerKind.ZONE_LEAVE, event.zone().zoneId(), 1.0, owner, event.dimensionId(), owner);
        }

        @SubscribeEvent
        public void onPostDamage(DamageEvents.PostDamageEvent event) {
            // Fast-path: нулевой оверхед в бою, если не зарегистрировано ни одного HP-триггера
            if (hpTriggerRuleCount == 0 || activeServer == null || event.victimUuid() == null) {
                return;
            }
            LivingEntity victim = findLiving(activeServer, event.victimUuid());
            if (victim == null || victim.getMaxHealth() <= 0f) {
                return;
            }
            double remainingHp = Math.max(0.0, victim.getHealth() - event.finalHpDamage());
            double hpPct = remainingHp / victim.getMaxHealth();
            Identifier typeId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
            String entityTypeStr = typeId != null ? typeId.toString() : "";
            String attackerOwner = event.attackerUuid() != null ? event.attackerUuid().toString() : null;
            String dimId = victim.level().dimension().identifier().toString();

            evaluateRules(
                    StateTriggerRule.TriggerKind.ENTITY_HP_BELOW,
                    entityTypeStr,
                    hpPct,
                    attackerOwner,
                    dimId,
                    victim.getUUID().toString()
            );
        }

        @SubscribeEvent
        public void onStateChanged(StateEvents.StateChangedEvent event) {
            if (TRIGGER_RULES.isEmpty()) {
                return;
            }
            String match = event.key() + "=" + (event.newValue() == null ? "null" : event.newValue());
            String pOwner = event.scope() == StateScope.PLAYER ? event.ownerId() : null;
            String iOwner = event.scope() == StateScope.INSTANCE ? event.ownerId() : null;
            String eOwner = event.scope() == StateScope.ENTITY ? event.ownerId() : null;
            evaluateRules(StateTriggerRule.TriggerKind.STATE_CHANGED, match, 1.0, pOwner, iOwner, eOwner);
        }

        @SubscribeEvent
        public void onInstanceCreated(InstanceEvents.InstanceCreatedEvent event) {
            if (TRIGGER_RULES.isEmpty()) {
                return;
            }
            evaluateRules(StateTriggerRule.TriggerKind.INSTANCE_CREATED, event.instanceId(), 1.0, null, event.instanceId(), null);
        }

        @SubscribeEvent
        public void onInstanceClosed(InstanceEvents.InstanceClosedEvent event) {
            clearOwner(StateScope.INSTANCE, event.instanceId());
        }

        private static LivingEntity findLiving(MinecraftServer server, UUID uuid) {
            for (ServerLevel level : server.getAllLevels()) {
                Entity e = level.getEntity(uuid);
                if (e instanceof LivingEntity le) {
                    return le;
                }
            }
            return null;
        }
    }
}
