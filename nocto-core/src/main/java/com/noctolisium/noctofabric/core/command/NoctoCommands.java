package com.noctolisium.noctofabric.core.command;

import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.noctolisium.noctofabric.api.config.NoctoCombatConfig;
import com.noctolisium.noctofabric.api.config.NoctoParallelConfig;
import com.noctolisium.noctofabric.api.damage.DamagePacket;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.gacha.GachaBanner;
import com.noctolisium.noctofabric.api.gacha.GachaRollResult;
import com.noctolisium.noctofabric.api.skill.ComputedStatProfile;
import com.noctolisium.noctofabric.api.world.InstanceConfig;
import com.noctolisium.noctofabric.api.world.NoctoWorldProtectionConfig;
import com.noctolisium.noctofabric.api.world.WorldPersistenceMode;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine;
import com.noctolisium.noctofabric.core.combat.NoctoHitboxEngine;
import com.noctolisium.noctofabric.core.damage.NoctoDamagePipeline;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import com.noctolisium.noctofabric.core.skill.SkillTreeManager;
import com.noctolisium.noctofabric.core.threading.NoctoParallelEngine;
import com.noctolisium.noctofabric.core.world.NoctoCowOverlayManager;
import com.noctolisium.noctofabric.core.world.NoctoFastTeleport;
import com.noctolisium.noctofabric.core.world.NoctoInstanceManager;
import com.noctolisium.noctofabricapi.command.NoctoCommandEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Отладочные и админские команды ядра /nocto под Minecraft 26.4.1:
 *  - /nocto status
 *  - /nocto gacha list | roll <bannerId> [count]
 *  - /nocto skill grant|upgrade|stats|reset
 *  - /nocto damage <target> <type> <amount>
 *  - /nocto shield <target> <layerId> <amount> [durationTicks] [priority]
 *  - /nocto stagger <target> <amount>
 *  - /nocto tp <dimensionId> <x> <y> <z>
 *  - /nocto instance create <prefix> | enter <id> | leave | destroy <id>
 *  - /nocto worldmode get | set <normal|read_only|copy_on_write> | rollback [radius]
 */
public final class NoctoCommands {
    private NoctoCommands() {}

    public static void register() {
        NoctoCommandEvents.REGISTER.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("nocto")
                    .executes(ctx -> sendHelp(ctx.getSource()))
                    .then(Commands.literal("help").executes(ctx -> sendHelp(ctx.getSource())))
                    .then(Commands.literal("status").executes(ctx -> executeStatus(ctx.getSource())))
                    .then(Commands.literal("mods").executes(ctx -> executeMods(ctx.getSource())))
                    .then(Commands.literal("scale").executes(ctx -> executeScale(ctx.getSource())))
                    .then(Commands.literal("feel").executes(ctx -> executeFeelTest(ctx.getSource())))
                    .then(Commands.literal("patch")
                            .executes(ctx -> executePatchStats(ctx.getSource()))
                            .then(Commands.literal("stats").executes(ctx -> executePatchStats(ctx.getSource())))
                            .then(Commands.literal("list").executes(ctx -> executePatchList(ctx.getSource())))
                            .then(Commands.literal("reload").executes(ctx -> executePatchReload(ctx.getSource()))))

                    // --- ГАЧА ---
                    .then(Commands.literal("gacha")
                            .then(Commands.literal("list").executes(ctx -> executeGachaList(ctx.getSource())))
                            .then(Commands.literal("roll")
                                    .then(Commands.argument("bannerId", StringArgument.word())
                                            .executes(ctx -> executeGachaRoll(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "bannerId"),
                                                    1
                                            ))
                                            .then(Commands.argument("count", IntegerArgument.integer(1, 10))
                                                    .executes(ctx -> executeGachaRoll(
                                                            ctx.getSource(),
                                                            StringArgument.getString(ctx, "bannerId"),
                                                            IntegerArgument.getInteger(ctx, "count")
                                                    ))))))

                    // --- КЛАССОВЫЕ ВЕТКИ ПРОКАЧКИ ---
                    .then(Commands.literal("skill")
                            .then(Commands.literal("grant")
                                    .then(Commands.argument("classId", StringArgument.word())
                                            .then(Commands.argument("points", IntegerArgument.integer(1, 1000))
                                                    .executes(ctx -> executeSkillGrant(
                                                            ctx.getSource(),
                                                            StringArgument.getString(ctx, "classId"),
                                                            IntegerArgument.getInteger(ctx, "points")
                                                    )))))
                            .then(Commands.literal("upgrade")
                                    .then(Commands.argument("classId", StringArgument.word())
                                            .then(Commands.argument("nodeId", StringArgument.word())
                                                    .executes(ctx -> executeSkillUpgrade(
                                                            ctx.getSource(),
                                                            StringArgument.getString(ctx, "classId"),
                                                            StringArgument.getString(ctx, "nodeId")
                                                    )))))
                            .then(Commands.literal("stats")
                                    .then(Commands.argument("classId", StringArgument.word())
                                            .executes(ctx -> executeSkillStats(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "classId")
                                            ))))
                            .then(Commands.literal("reset")
                                    .then(Commands.argument("classId", StringArgument.word())
                                            .executes(ctx -> executeSkillReset(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "classId")
                                            )))))

                    // --- ТЕСТ ЯДРОВОГО УРОНА ---
                    .then(Commands.literal("damage")
                            .then(Commands.argument("target", EntityArgument.entity())
                                    .then(Commands.argument("type", StringArgument.word())
                                            .then(Commands.argument("amount", DoubleArgument.doubleArg(0.1, 100_000.0))
                                                    .executes(ctx -> executeDamageTest(
                                                            ctx.getSource(),
                                                            EntityArgument.getEntity(ctx, "target"),
                                                            StringArgument.getString(ctx, "type"),
                                                            DoubleArgument.getDouble(ctx, "amount")
                                                    ))))))

                    // --- МНОГОСЛОЙНЫЕ ЩИТЫ ---
                    .then(Commands.literal("shield")
                            .then(Commands.argument("target", EntityArgument.entity())
                                    .then(Commands.argument("layerId", StringArgument.word())
                                            .then(Commands.argument("amount", DoubleArgument.doubleArg(1.0, 1_000_000.0))
                                                    .executes(ctx -> executeShieldApply(
                                                            ctx.getSource(),
                                                            EntityArgument.getEntity(ctx, "target"),
                                                            StringArgument.getString(ctx, "layerId"),
                                                            DoubleArgument.getDouble(ctx, "amount"),
                                                            200,
                                                            10
                                                    ))
                                                    .then(Commands.argument("durationTicks", IntegerArgument.integer(-1, 72_000))
                                                            .executes(ctx -> executeShieldApply(
                                                                    ctx.getSource(),
                                                                    EntityArgument.getEntity(ctx, "target"),
                                                                    StringArgument.getString(ctx, "layerId"),
                                                                    DoubleArgument.getDouble(ctx, "amount"),
                                                                    IntegerArgument.getInteger(ctx, "durationTicks"),
                                                                    10
                                                            ))
                                                            .then(Commands.argument("priority", IntegerArgument.integer(-100, 1000))
                                                                    .executes(ctx -> executeShieldApply(
                                                                            ctx.getSource(),
                                                                            EntityArgument.getEntity(ctx, "target"),
                                                                            StringArgument.getString(ctx, "layerId"),
                                                                            DoubleArgument.getDouble(ctx, "amount"),
                                                                            IntegerArgument.getInteger(ctx, "durationTicks"),
                                                                            IntegerArgument.getInteger(ctx, "priority")
                                                                    ))))))))

                    // --- ПОЛОСКА STAGGER ---
                    .then(Commands.literal("stagger")
                            .then(Commands.argument("target", EntityArgument.entity())
                                    .then(Commands.argument("amount", DoubleArgument.doubleArg(1.0, 100_000.0))
                                            .executes(ctx -> executeStaggerAdd(
                                                    ctx.getSource(),
                                                    EntityArgument.getEntity(ctx, "target"),
                                                    DoubleArgument.getDouble(ctx, "amount")
                                            )))))

                    // --- МГНОВЕННЫЙ МЕЖПРОСТРАНСТВЕННЫЙ ТЕЛЕПОРТ ---
                    .then(Commands.literal("tp")
                            .then(Commands.argument("dimension", IdentifierArgument.id())
                                    .then(Commands.argument("x", DoubleArgument.doubleArg())
                                            .then(Commands.argument("y", DoubleArgument.doubleArg())
                                                    .then(Commands.argument("z", DoubleArgument.doubleArg())
                                                            .executes(ctx -> executeFastTp(
                                                                    ctx.getSource(),
                                                                    IdentifierArgument.getId(ctx, "dimension"),
                                                                    DoubleArgument.getDouble(ctx, "x"),
                                                                    DoubleArgument.getDouble(ctx, "y"),
                                                                    DoubleArgument.getDouble(ctx, "z")
                                                            )))))))

                    // --- ВРЕМЕННЫЕ ИНСТАНС-ИЗМЕРЕНИЯ ---
                    .then(Commands.literal("instance")
                            .then(Commands.literal("create")
                                    .then(Commands.argument("prefix", StringArgument.word())
                                            .executes(ctx -> executeInstanceCreate(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "prefix")
                                            ))))
                            .then(Commands.literal("enter")
                                    .then(Commands.argument("instanceId", StringArgument.word())
                                            .executes(ctx -> executeInstanceEnter(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "instanceId")
                                            ))))
                            .then(Commands.literal("leave")
                                    .executes(ctx -> executeInstanceLeave(ctx.getSource())))
                            .then(Commands.literal("destroy")
                                    .then(Commands.argument("instanceId", StringArgument.word())
                                            .executes(ctx -> executeInstanceDestroy(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "instanceId")
                                            )))))

                    // --- ЗАЩИТА РЕГИОНОВ (READ_ONLY / COPY_ON_WRITE / ROLLBACK) ---
                    .then(Commands.literal("worldmode")
                            .then(Commands.literal("get")
                                    .executes(ctx -> executeWorldModeGet(ctx.getSource())))
                            .then(Commands.literal("set")
                                    .then(Commands.argument("mode", StringArgument.word())
                                            .executes(ctx -> executeWorldModeSet(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "mode")
                                            ))))
                            .then(Commands.literal("rollback")
                                    .executes(ctx -> executeWorldModeRollback(ctx.getSource(), -1))
                                    .then(Commands.argument("radius", IntegerArgument.integer(1, 512))
                                            .executes(ctx -> executeWorldModeRollback(
                                                    ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "radius")
                                            )))))

                    // --- ТЕСТ 3D-ХИТБОКСОВ (RUST FFM: OBB / CONE / RING) ---
                    .then(Commands.literal("hitbox")
                            .then(Commands.literal("obb")
                                    .then(Commands.argument("halfX", DoubleArgument.doubleArg(0.2, 32.0))
                                            .then(Commands.argument("halfY", DoubleArgument.doubleArg(0.2, 32.0))
                                                    .then(Commands.argument("halfZ", DoubleArgument.doubleArg(0.2, 64.0))
                                                            .executes(ctx -> executeHitboxObb(
                                                                    ctx.getSource(),
                                                                    DoubleArgument.getDouble(ctx, "halfX"),
                                                                    DoubleArgument.getDouble(ctx, "halfY"),
                                                                    DoubleArgument.getDouble(ctx, "halfZ")
                                                            ))))))
                            .then(Commands.literal("cone")
                                    .then(Commands.argument("range", DoubleArgument.doubleArg(0.5, 64.0))
                                            .then(Commands.argument("angleDeg", DoubleArgument.doubleArg(5.0, 360.0))
                                                    .executes(ctx -> executeHitboxCone(
                                                            ctx.getSource(),
                                                            DoubleArgument.getDouble(ctx, "range"),
                                                            DoubleArgument.getDouble(ctx, "angleDeg")
                                                    )))))
                            .then(Commands.literal("ring")
                                    .then(Commands.argument("innerRadius", DoubleArgument.doubleArg(0.0, 64.0))
                                            .then(Commands.argument("outerRadius", DoubleArgument.doubleArg(0.5, 64.0))
                                                    .executes(ctx -> executeHitboxRing(
                                                            ctx.getSource(),
                                                            DoubleArgument.getDouble(ctx, "innerRadius"),
                                                            DoubleArgument.getDouble(ctx, "outerRadius")
                                                    ))))))

                    // --- ПРОФИЛИРОВЩИК MSPT ---
                    .then(Commands.literal("profile")
                            .executes(ctx -> executeProfile(ctx.getSource())))

                    // --- ДАЛЬНОСТЬ ТРЕКИНГА БОССОВ ---
                    .then(Commands.literal("track")
                            .then(Commands.argument("entityId", StringArgument.string())
                                    .then(Commands.argument("chunks", IntegerArgument.integer(1, 64))
                                            .executes(ctx -> executeTrack(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "entityId"),
                                                    IntegerArgument.getInteger(ctx, "chunks")
                                            )))))

                    // --- ПРОСТРАНСТВЕННЫЕ ЗОНЫ (RUST OFF-HEAP) ---
                    .then(Commands.literal("zone")
                            .then(Commands.literal("list").executes(ctx -> executeZoneList(ctx.getSource())))
                            .then(Commands.literal("here").executes(ctx -> executeZoneHere(ctx.getSource())))
                            .then(Commands.literal("save").executes(ctx -> executeZoneSave(ctx.getSource())))
                            .then(Commands.literal("reload").executes(ctx -> executeZoneReload(ctx.getSource())))
                            .then(Commands.literal("remove")
                                    .then(Commands.argument("zoneId", StringArgument.word())
                                            .executes(ctx -> executeZoneRemove(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "zoneId")
                                            ))))
                            .then(Commands.literal("create")
                                    .then(Commands.argument("zoneId", StringArgument.word())
                                            .then(Commands.argument("radius", DoubleArgument.doubleArg(1.0, 2048.0))
                                                    .executes(ctx -> executeZoneCreate(
                                                            ctx.getSource(),
                                                            StringArgument.getString(ctx, "zoneId"),
                                                            DoubleArgument.getDouble(ctx, "radius"),
                                                            "SAFE_ZONE,HEAL_AURA"
                                                    ))
                                                    .then(Commands.argument("flagsCsv", StringArgument.string())
                                                            .executes(ctx -> executeZoneCreate(
                                                                    ctx.getSource(),
                                                                    StringArgument.getString(ctx, "zoneId"),
                                                                    DoubleArgument.getDouble(ctx, "radius"),
                                                                    StringArgument.getString(ctx, "flagsCsv")
                                                            )))))))
                    .then(Commands.literal("party")
                            .then(Commands.literal("info").executes(ctx -> executePartyInfo(ctx.getSource())))
                            .then(Commands.literal("swap")
                                    .then(Commands.argument("slot", IntegerArgument.integer(1, 4))
                                            .executes(ctx -> executePartySwap(
                                                    ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "slot") - 1
                                            ))))
                            .then(Commands.literal("set")
                                    .then(Commands.argument("slot", IntegerArgument.integer(1, 4))
                                            .then(Commands.argument("heroId", StringArgument.word())
                                                    .then(Commands.argument("classId", StringArgument.word())
                                                            .executes(ctx -> executePartySet(
                                                                    ctx.getSource(),
                                                                    IntegerArgument.getInteger(ctx, "slot") - 1,
                                                                    StringArgument.getString(ctx, "heroId"),
                                                                    StringArgument.getString(ctx, "classId")
                                                            )))))))
                    // --- ДВИЖОК СОСТОЯНИЙ И ТРИГГЕРОВ (NoctoStateEngine) ---
                    .then(Commands.literal("state")
                            .then(Commands.literal("get")
                                    .then(Commands.argument("scope", StringArgument.word())
                                            .then(Commands.argument("key", StringArgument.word())
                                                    .executes(ctx -> executeStateGet(
                                                            ctx.getSource(),
                                                            StringArgument.getString(ctx, "scope"),
                                                            StringArgument.getString(ctx, "key")
                                                    )))))
                            .then(Commands.literal("set")
                                    .then(Commands.argument("scope", StringArgument.word())
                                            .then(Commands.argument("key", StringArgument.word())
                                                    .then(Commands.argument("value", StringArgument.string())
                                                            .executes(ctx -> executeStateSet(
                                                                    ctx.getSource(),
                                                                    StringArgument.getString(ctx, "scope"),
                                                                    StringArgument.getString(ctx, "key"),
                                                                    StringArgument.getString(ctx, "value")
                                                            ))))))
                            .then(Commands.literal("clear")
                                    .then(Commands.argument("scope", StringArgument.word())
                                            .then(Commands.argument("key", StringArgument.word())
                                                    .executes(ctx -> executeStateSet(
                                                            ctx.getSource(),
                                                            StringArgument.getString(ctx, "scope"),
                                                            StringArgument.getString(ctx, "key"),
                                                            null
                                                    )))))
                            .then(Commands.literal("list")
                                    .then(Commands.argument("scope", StringArgument.word())
                                            .executes(ctx -> executeStateList(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "scope")
                                            ))))
                            .then(Commands.literal("env")
                                    .executes(ctx -> executeStateEnv(ctx.getSource(), null))
                                    .then(Commands.argument("tag", StringArgument.word())
                                            .executes(ctx -> executeStateEnv(
                                                    ctx.getSource(),
                                                    StringArgument.getString(ctx, "tag")
                                            ))))
                            .then(Commands.literal("rules")
                                    .executes(ctx -> executeStateRules(ctx.getSource())))
                            .then(Commands.literal("reload")
                                    .executes(ctx -> executeStateReload(ctx.getSource()))))
            );
        });
    }

    private static String resolveStateOwner(CommandSourceStack src, com.noctolisium.noctofabric.api.state.StateScope scope) {
        return switch (scope) {
            case WORLD -> com.noctolisium.noctofabric.core.state.NoctoStateEngine.GLOBAL_OWNER;
            case INSTANCE -> src.getLevel().dimension().identifier().toString();
            case PLAYER, ENTITY -> src.getEntity() != null ? src.getEntity().getUUID().toString() : com.noctolisium.noctofabric.core.state.NoctoStateEngine.GLOBAL_OWNER;
        };
    }

    private static int executeStateGet(CommandSourceStack src, String scopeRaw, String key) {
        var scope = com.noctolisium.noctofabric.api.state.StateScope.fromId(scopeRaw);
        String owner = resolveStateOwner(src, scope);
        String val = com.noctolisium.noctofabric.core.state.NoctoStateEngine.getState(scope, owner, key);
        src.sendSuccess(() -> Component.literal("§b[NoctoState] §7" + scope.id() + ":" + key + " = §f" + (val == null ? "<null>" : val)), false);
        return 1;
    }

    private static int executeStateSet(CommandSourceStack src, String scopeRaw, String key, String value) {
        var scope = com.noctolisium.noctofabric.api.state.StateScope.fromId(scopeRaw);
        String owner = resolveStateOwner(src, scope);
        boolean ok = com.noctolisium.noctofabric.core.state.NoctoStateEngine.setState(scope, owner, key, value, "cmd", false);
        if (ok) {
            src.sendSuccess(() -> Component.literal("§a[NoctoState] §7" + scope.id() + ":" + key + " -> §f" + (value == null ? "<cleared>" : value)), false);
            return 1;
        }
        src.sendFailure(Component.literal("§c[NoctoState] Переход отклонён (неизменное значение или запрещён StateMachine): " + scope.id() + ":" + key));
        return 0;
    }

    private static int executeStateList(CommandSourceStack src, String scopeRaw) {
        var scope = com.noctolisium.noctofabric.api.state.StateScope.fromId(scopeRaw);
        String owner = resolveStateOwner(src, scope);
        var map = com.noctolisium.noctofabric.core.state.NoctoStateEngine.listStates(scope, owner);
        if (map.isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7[NoctoState] Нет стейтов в области " + scope.id()), false);
            return 1;
        }
        String body = map.entrySet().stream()
                .map(e -> "§7  " + e.getKey() + " = §f" + e.getValue())
                .collect(Collectors.joining("\n"));
        src.sendSuccess(() -> Component.literal("§b[NoctoState " + scope.id() + "]\n" + body), false);
        return 1;
    }

    private static int executeStateEnv(CommandSourceStack src, String tag) {
        String dim = src.getLevel().dimension().identifier().toString();
        if (tag == null) {
            String cur = com.noctolisium.noctofabric.core.state.NoctoStateEngine.getEnvironmentTag(dim);
            src.sendSuccess(() -> Component.literal("§b[NoctoState Env] Текущий тег окружения: §e" + cur), false);
            return 1;
        }
        com.noctolisium.noctofabric.core.state.NoctoStateEngine.setEnvironmentTag(dim, tag);
        src.sendSuccess(() -> Component.literal("§a[NoctoState Env] Тег окружения установлен: §e" + tag), false);
        return 1;
    }

    private static int executeStateRules(CommandSourceStack src) {
        var rules = com.noctolisium.noctofabric.core.state.NoctoStateEngine.allRules();
        var machines = com.noctolisium.noctofabric.core.state.NoctoStateEngine.allMachines();
        src.sendSuccess(() -> Component.literal(
                "§b[NoctoState] Загружено правил-триггеров: §f" + rules.size() + " §7| StateMachines: §f" + machines.size()
        ), false);
        return 1;
    }

    private static int executeStateReload(CommandSourceStack src) {
        int count = com.noctolisium.noctofabric.core.state.NoctoStateEngine.reloadTriggerRules(
                net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("noctofabric").resolve("state_triggers")
        );
        src.sendSuccess(() -> Component.literal("§a[NoctoState] Перезагружено JSON-триггеров: §f" + count), false);
        return 1;
    }

    private static int sendHelp(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("""
                §b[NoctoFabric Core 26.4.1] Команды:
                §7/nocto status §f— статус Rust FFM, CPU-пула, GC, ОЗУ, БД, инстансов и брони
                §7/nocto gacha list | roll <bannerId> [1-10] §f— тест серверной гачи (CSPRNG)
                §7/nocto skill grant|upgrade|stats|reset §f— тест классовых веток (echo_blade)
                §7/nocto damage <target> <type> <amount> §f— тест ядрового урона (Endfield + True)
                §7/nocto shield <target> <layerId> <amount> [ticks] [prio] §f— многослойный щит
                §7/nocto stagger <target> <amount> §f— накопить Stagger / пробой стойки
                §7/nocto hitbox obb <hx> <hy> <hz> | cone <r> <deg> | ring <in> <out> §f— тест 3D-хитбоксов
                §7/nocto tp <dimId> <x> <y> <z> §f— мгновенный телепорт между измерениями
                §7/nocto instance create <prefix> | enter <id> | leave | destroy <id> §f— инстанс-арены
                §7/nocto worldmode get | set <normal|read_only|copy_on_write> | rollback [r] §f— защита .mca
                §7/nocto profile §f— профилировщик TPS/MSPT по измерениям и ядрам
                §7/nocto track "<entityId>" <chunks> §f— дальность видимости мирового босса (в чанках)
                §7/nocto zone create <id> <r> ["FLAGS"] | remove <id> | list | here §f— Rust-зоны карты
                §7/nocto party set <1-4> <heroId> <classId> | swap <1-4> | info §f— отряд из 4 героев
                §7/nocto state get|set|clear|list|env|rules|reload §f— стейты, окружение и триггеры
                §7/nocto mods §f— список загруженных нативных модов (NoctoFabricMod.json)
                §7/nocto patch stats|list|reload §f— движок байткод-патчей .noctopatch и hot-reload
                §7/nocto scale §f— аудит BlockState, механизмов (сон/бюджет) и кэша оружий
                §7/nocto feel §f— тест Hitstop, Camera Shake и 3D-телеграфа атаки"""), false);
        return 1;
    }

    private static int executePatchStats(CommandSourceStack src) {
        boolean agent = com.noctolisium.noctofabric.patch.NoctoPatchEngine.isAgentActive();
        int total = com.noctolisium.noctofabric.patch.NoctoPatchRegistry.allPatches().size();
        int targets = com.noctolisium.noctofabric.patch.NoctoPatchRegistry.allTargets().size();
        int transformed = com.noctolisium.noctofabric.patch.NoctoPatchRegistry.transformedClassCount();
        int ops = com.noctolisium.noctofabric.patch.NoctoPatchRegistry.appliedOpsCount();
        int failed = com.noctolisium.noctofabric.patch.NoctoPatchRegistry.failedTransformCount();
        src.sendSuccess(() -> Component.literal(
                "§b[NoctoPatch] §fАгент: " + (agent ? "§aактивен (Hot-Reload ON)" : "§eвыкл (запусти с -javaagent:nocto-agent.jar)")
                        + " §7| Патчей: §f" + total + " §7(целей: §f" + targets + "§7)"
                        + " §7| Трансформ. классов: §a" + transformed
                        + " §7| Операций: §a" + ops
                        + (failed > 0 ? " §c| Ошибок: " + failed : "")
        ), false);
        return 1;
    }

    private static int executePatchList(CommandSourceStack src) {
        var patches = com.noctolisium.noctofabric.patch.NoctoPatchRegistry.allPatches();
        if (patches.isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7[NoctoPatch] Загруженных патчей нет."), false);
            return 1;
        }
        StringBuilder sb = new StringBuilder("§b[NoctoPatch] Загруженные патчи (" + patches.size() + "):\n");
        for (var p : patches.values()) {
            sb.append("§7- §f").append(p.id())
                    .append(" §8-> §e").append(p.targetClassInternal().replace('/', '.'))
                    .append(" §7[prio=").append(p.priority()).append(", ops=").append(p.totalOps()).append("]\n");
        }
        src.sendSuccess(() -> Component.literal(sb.toString().trim()), false);
        return 1;
    }

    private static int executePatchReload(CommandSourceStack src) {
        var res = com.noctolisium.noctofabric.patch.NoctoPatchEngine.reloadConfigPatches();
        src.sendSuccess(() -> Component.literal(
                "§a[NoctoPatch] Hot-Reload: §fзагружено из config: §e" + res.loadedPatches()
                        + " §7| перетрансформировано классов: §a" + res.retransformedClasses()
                        + (res.agentActive() ? "" : " §e(агент не активен — изменения вступят после перезапуска)")
        ), false);
        return 1;
    }

    private static int executeFeelTest(CommandSourceStack src) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        com.noctolisium.noctofabric.core.combat.NoctoCombatFeelNet.sendFeel(
                player, com.noctolisium.noctofabric.api.combat.CombatFeelImpulse.bossSlam()
        );
        com.noctolisium.noctofabric.core.combat.NoctoCombatFeelNet.broadcastTelegraph(
                src.getLevel(),
                new com.noctolisium.noctofabric.api.combat.TelegraphSpec(
                        "test_circle",
                        com.noctolisium.noctofabric.api.combat.TelegraphShape.CIRCLE,
                        player.getX(), player.getY(), player.getZ(),
                        player.getYRot(), 4.5f, 0.0f, 90.0f, 60, 0xCCF43F5E
                )
        );
        src.sendSuccess(() -> Component.literal("§a[NoctoFeel] Отправлен импульс Boss Slam + 3D-телеграф на 3 сек."), false);
        return 1;
    }

    private static int executeScale(CommandSourceStack src) {
        String report = com.noctolisium.noctofabric.core.profiler.NoctoContentAuditor.formatScaleReport();
        src.sendSuccess(() -> Component.literal(report), false);
        return 1;
    }

    private static int executeMods(CommandSourceStack src) {
        var mods = com.noctolisium.noctofabric.core.loader.NoctoModLoader.loadedMods();
        if (mods.isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7[NoctoMods] Загруженных NoctoFabricMod.json модов нет."), false);
            return 1;
        }
        StringBuilder sb = new StringBuilder("§b[NoctoMods] Загружено из NoctoFabricMod.json (" + mods.size() + "):");
        for (var m : mods.values()) {
            String authors = m.authors().isEmpty() ? "" : " §8by " + String.join(", ", m.authors());
            sb.append("\n§7- §f").append(m.name())
                    .append(" §8(").append(m.id()).append(" ").append(m.version()).append(")")
                    .append(" §7[").append(m.license()).append("]")
                    .append(authors);
        }
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int executeProfile(CommandSourceStack src) {
        String report = com.noctolisium.noctofabric.core.profiler.NoctoProfiler.formatReport(src.getServer());
        src.sendSuccess(() -> Component.literal(report), false);
        return 1;
    }

    private static int executeTrack(CommandSourceStack src, String entityId, int chunks) {
        com.noctolisium.noctofabric.api.world.NoctoTrackingConfig.setTrackingChunks(entityId, chunks);
        src.sendSuccess(() -> Component.literal(
                "§a[NoctoTracking] Дальность трекинга для §f" + entityId + " §aустановлена: §e" + chunks + " чанков (§f" + (chunks * 16) + " блоков§e)"
        ), false);
        return 1;
    }

    private static int executeZoneCreate(CommandSourceStack src, String zoneId, double radius, String flagsCsv) {
        var pos = src.getPosition();
        String dimId = src.getLevel().dimension().identifier().toString();
        int mask = com.noctolisium.noctofabric.api.world.ZoneFlag.parseCsvMask(flagsCsv);
        var zone = com.noctolisium.noctofabric.api.world.ZoneDefinition.sphere(
                zoneId, zoneId, dimId, pos.x, pos.y, pos.z, radius, 10, mask
        );
        com.noctolisium.noctofabric.core.world.NoctoZoneEngine.registerZone(zone);
        src.sendSuccess(() -> Component.literal(
                String.format(java.util.Locale.ROOT,
                        "§a[NoctoZone] Создана сфера §f%s §7(r=%.1f, dim=%s, flags=%s)",
                        zoneId, radius, dimId, flagsCsv)
        ), false);
        return 1;
    }

    private static int executeZoneRemove(CommandSourceStack src, String zoneId) {
        boolean ok = com.noctolisium.noctofabric.core.world.NoctoZoneEngine.removeZone(zoneId);
        src.sendSuccess(() -> Component.literal(ok
                ? "§a[NoctoZone] Зона §f" + zoneId + " §aудалена."
                : "§c[NoctoZone] Зона §f" + zoneId + " §cне найдена."), false);
        return ok ? 1 : 0;
    }

    private static int executeZoneList(CommandSourceStack src) {
        var all = com.noctolisium.noctofabric.core.world.NoctoZoneEngine.allZones();
        if (all.isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7[NoctoZone] Активных зон нет."), false);
            return 1;
        }
        String joined = all.stream()
                .map(z -> z.zoneId() + " (" + z.shape() + ", " + z.dimensionId() + ")")
                .collect(Collectors.joining(", "));
        src.sendSuccess(() -> Component.literal("§b[NoctoZone] Зоны (" + all.size() + "): §f" + joined), false);
        return 1;
    }

    private static int executeZoneHere(CommandSourceStack src) {
        var pos = src.getPosition();
        String dimId = src.getLevel().dimension().identifier().toString();
        var matched = com.noctolisium.noctofabric.core.world.NoctoZoneEngine.queryZonesAt(dimId, pos.x, pos.y, pos.z);
        if (matched.isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7[NoctoZone] В текущей точке зон нет."), false);
            return 1;
        }
        String joined = matched.stream()
                .map(z -> z.zoneId() + "[prio=" + z.priority() + ", mask=0x" + Integer.toHexString(z.flagsMask()) + "]")
                .collect(Collectors.joining(", "));
        src.sendSuccess(() -> Component.literal("§a[NoctoZone] Вы в зонах: §f" + joined), false);
        return 1;
    }

    private static int executeZoneSave(CommandSourceStack src) {
        boolean ok = com.noctolisium.noctofabric.core.world.NoctoZoneEngine.saveToBoundWorld();
        src.sendSuccess(() -> Component.literal(ok
                ? "§a[NoctoZone] Зоны сохранены в " + com.noctolisium.noctofabric.core.world.NoctoZoneEngine.boundWorldFile()
                : "§c[NoctoZone] Не удалось сохранить зоны (файл мира не привязан)."), false);
        return ok ? 1 : 0;
    }

    private static int executeZoneReload(CommandSourceStack src) {
        int count = com.noctolisium.noctofabric.core.world.NoctoZoneEngine.loadFromWorld(src.getServer());
        src.sendSuccess(() -> Component.literal("§a[NoctoZone] Перезагружено зон из JSON мира: §f" + count), false);
        return 1;
    }

    private static int executePartySet(CommandSourceStack src, int slotIndex, String heroId, String classId) {
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("§cКоманда /nocto party доступна только игроку."));
            return 0;
        }
        float maxHp = player.getMaxHealth();
        var hero = new com.noctolisium.noctofabric.api.party.HeroSlotData(
                slotIndex, heroId, heroId, classId, maxHp, maxHp, 100f, 100f, 0, true
        );
        com.noctolisium.noctofabric.core.party.NoctoPartyEngine.setHeroSlot(player, slotIndex, hero);
        src.sendSuccess(() -> Component.literal(
                "§a[NoctoParty] Слот #" + (slotIndex + 1) + " назначен: §f" + heroId + " §7(класс: " + classId + ")"
        ), false);
        return 1;
    }

    private static int executePartySwap(CommandSourceStack src, int slotIndex) {
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("§cКоманда /nocto party доступна только игроку."));
            return 0;
        }
        boolean ok = com.noctolisium.noctofabric.core.party.NoctoPartyEngine.swapToSlot(player, slotIndex);
        src.sendSuccess(() -> Component.literal(ok
                ? "§a[NoctoParty] Переключение на героя #" + (slotIndex + 1) + " выполнено."
                : "§e[NoctoParty] Нельзя переключиться на слот #" + (slotIndex + 1) + " (пуст, мёртв, активен или на КД)."), false);
        return ok ? 1 : 0;
    }

    private static int executePartyInfo(CommandSourceStack src) {
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("§cКоманда /nocto party доступна только игроку."));
            return 0;
        }
        var state = com.noctolisium.noctofabric.core.party.NoctoPartyEngine.getOrCreate(player.getUUID());
        StringBuilder sb = new StringBuilder("§b[NoctoParty] Активный слот: #" + (state.activeSlotIndex() + 1)
                + " §7(КД свапа: " + state.globalSwapCooldownTicks() + "t)\n");
        for (var s : state.allSlots()) {
            String mark = (s.slotIndex() == state.activeSlotIndex()) ? "§a▶ " : "§7  ";
            if (s.isEmpty()) {
                sb.append(mark).append("#").append(s.slotIndex() + 1).append(": §8<пусто>\n");
            } else {
                sb.append(mark).append("#").append(s.slotIndex() + 1).append(": §f").append(s.displayName())
                        .append(" §7[").append(s.classId()).append("] HP:")
                        .append(String.format(Locale.ROOT, "%.1f/%.1f", s.currentHp(), s.maxHp()))
                        .append(s.alive() ? "" : " §c(DEAD)").append("\n");
            }
        }
        src.sendSuccess(() -> Component.literal(sb.toString().trim()), false);
        return 1;
    }

    private static int executeStatus(CommandSourceStack src) {
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long totalMb = rt.totalMemory() / (1024 * 1024);
        long maxMb = rt.maxMemory() / (1024 * 1024);
        String gcs = ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(GarbageCollectorMXBean::getName)
                .collect(Collectors.joining(", "));

        String nativeState = NoctoNativeBridge.isLoaded() ? "§aACTIVE (Rust FFM off-heap)" : "§eJAVA FALLBACK";
        String storageId = NoctoFabricCore.getStorage() != null ? NoctoFabricCore.getStorage().providerId() : "none";
        int trees = NoctoFabricCore.getSkillTreeManager().getAllTrees().size();
        int banners = NoctoFabricCore.getGachaManager().getAllBanners().size();
        int instances = NoctoInstanceManager.activeInstanceCount();
        String curDim = src.getLevel().dimension().identifier().toString();
        WorldPersistenceMode dimMode = NoctoWorldProtectionConfig.getMode(curDim);
        String parallelState = NoctoParallelConfig.isParallelDimensionsEnabled()
                ? String.format("§aON §7(%d/%d ядер, тиков: %d, батч: %d мкс)",
                        NoctoParallelConfig.workerThreads(),
                        Runtime.getRuntime().availableProcessors(),
                        NoctoParallelEngine.totalParallelDimensionTicks(),
                        NoctoParallelEngine.lastBatchMicros())
                : "§cOFF";

        src.sendSuccess(() -> Component.literal(String.format(
                "§b[NoctoFabric Status]§r%n" +
                "§7Java: §f%s §8| §7GC: §f[%s]%n" +
                "§7Heap ОЗУ: §a%d MB §7/ %d MB (Max: %d MB)%n" +
                "§7Rust Native: %s §8| §7Storage: §f%s%n" +
                "§7CPU Parallel: %s%n" +
                "§7Броня: §e%s §8| §7Веток: §f%d §8| §7Баннеров: §f%d §8| §7Инстансов: §f%d%n" +
                "§7Текущий мир: §f%s §8(§e%s§8)",
                System.getProperty("java.version"), gcs,
                usedMb, totalMb, maxMb,
                nativeState, storageId,
                parallelState,
                NoctoCombatConfig.getDefenseMode(), trees, banners, instances,
                curDim, dimMode
        )), false);
        return 1;
    }

    private static int executeGachaList(CommandSourceStack src) {
        Map<String, GachaBanner> all = NoctoFabricCore.getGachaManager().getAllBanners();
        if (all.isEmpty()) {
            src.sendSuccess(() -> Component.literal("§7[NoctoGacha] Загруженных баннеров нет."), false);
            return 1;
        }
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder("§b[NoctoGacha] Баннеры:");
        for (GachaBanner b : all.values()) {
            sb.append("\n§7- §f").append(b.bannerId())
                    .append(" §8(").append(b.displayName()).append(") ")
                    .append(b.isActiveAt(now) ? "§a[ACTIVE]" : "§c[INACTIVE]");
        }
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int executeGachaRoll(CommandSourceStack src, String bannerId, int count) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;

        MinecraftServer server = src.getServer();
        NoctoFabricCore.getGachaManager().roll(player.getUUID(), bannerId, count).whenComplete((results, err) -> {
            server.execute(() -> {
                if (err != null) {
                    Throwable cause = err.getCause() != null ? err.getCause() : err;
                    src.sendFailure(Component.literal("§c[NoctoGacha] Ошибка: " + cause.getMessage()));
                    return;
                }
                StringBuilder sb = new StringBuilder("§b[NoctoGacha] Результат x" + results.size() + " (" + bannerId + "):");
                for (GachaRollResult r : results) {
                    String color = switch (r.rarity()) {
                        case 5 -> "§6★★★★★ ";
                        case 4 -> "§d★★★★ ";
                        default -> "§b★★★ ";
                    };
                    sb.append("\n").append(color).append(r.rewardId());
                    if (r.rarity() == 5) {
                        sb.append(r.wonFeatured() ? " §a[ИВЕНТ]" : " §e[50/50 ПРОИГРЫШ -> ГАРАНТ]");
                    }
                }
                GachaRollResult last = results.getLast();
                sb.append(String.format("\n§7Гарант: 5★=%d | 4★=%d | 100%% ивент: %s",
                        last.newPity5(), last.newPity4(), last.newGuaranteed5() ? "ДА" : "НЕТ"));
                src.sendSuccess(() -> Component.literal(sb.toString()), false);
            });
        });
        return 1;
    }

    private static int executeSkillGrant(CommandSourceStack src, String classId, int points) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        int total = NoctoFabricCore.getSkillTreeManager().grantSkillPoints(player.getUUID(), classId, points);
        src.sendSuccess(() -> Component.literal(
                String.format("§a[NoctoSkill] Выдано +%d очков для ветки '%s'. Всего доступно: %d", points, classId, total)
        ), false);
        return 1;
    }

    private static int executeSkillUpgrade(CommandSourceStack src, String classId, String nodeId) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        SkillTreeManager.UpgradeResult res = NoctoFabricCore.getSkillTreeManager()
                .upgradeNode(player.getUUID(), classId, nodeId);

        if (res.status() == SkillTreeManager.UpgradeStatus.SUCCESS) {
            src.sendSuccess(() -> Component.literal(String.format(
                    "§a[NoctoSkill] Узел '%s' (%s) повышен до ранга %d. Остаток очков: %d",
                    nodeId, classId, res.newRank(), res.remainingPoints()
            )), false);
            return 1;
        }
        src.sendFailure(Component.literal("§c[NoctoSkill] Не удалось прокачать '" + nodeId + "': " + res.status()));
        return 0;
    }

    private static int executeSkillStats(CommandSourceStack src, String classId) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        SkillTreeManager mgr = NoctoFabricCore.getSkillTreeManager();
        ComputedStatProfile stats = mgr.getCachedStats(player.getUUID(), classId);
        int pts = mgr.getAvailablePoints(player.getUUID(), classId);

        StringBuilder sb = new StringBuilder(String.format("§b[NoctoSkill] Статы '%s' (очков: %d):", classId, pts));
        if (stats.asMap().isEmpty()) {
            sb.append("\n§7Нет активных статов (ветка не зарегистрирована или не загружена).");
        } else {
            stats.asMap().forEach((k, v) -> sb.append(String.format("\n§7- §f%s: §a%.2f", k, v)));
        }
        src.sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int executeSkillReset(CommandSourceStack src, String classId) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        SkillTreeManager.ResetResult res = NoctoFabricCore.getSkillTreeManager().resetTree(player.getUUID(), classId);
        if (!res.success()) {
            src.sendFailure(Component.literal("§c[NoctoSkill] Ветка '" + classId + "' не найдена."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal(String.format(
                "§e[NoctoSkill] Ветка '%s' сброшена. Возвращено очков: %d (всего: %d)",
                classId, res.refundedPoints(), res.totalPoints()
        )), false);
        return 1;
    }

    private static int executeDamageTest(CommandSourceStack src, Entity target, String typeName, double amount) {
        if (!(target instanceof LivingEntity living)) {
            src.sendFailure(Component.literal("Цель должна быть LivingEntity."));
            return 0;
        }

        NoctoDamageType parsedType = parseDamageType(typeName);
        if (parsedType == null) {
            src.sendFailure(Component.literal("Неизвестный тип урона: " + typeName + " (доступны: physical, heat, electric, cryo, nature, aether, true_damage)"));
            return 0;
        }

        ServerLevel level = src.getLevel();
        DamagePacket packet = new DamagePacket()
                .add(parsedType, amount, 0.15, 0.0, 0.25, 1.75)
                .ignoreIFrames(true);

        boolean applied = NoctoDamagePipeline.dealPacket(
                level,
                living,
                level.damageSources().magic(),
                packet
        );

        src.sendSuccess(() -> Component.literal(String.format(
                "§b[NoctoDamage] §fНанесён тестовый пакет §e%.1f %s §fпо %s (applied=%s, Rust=%s)",
                amount, parsedType.key(), living.getName().getString(), applied, NoctoNativeBridge.isLoaded()
        )), false);
        return applied ? 1 : 0;
    }

    private static int executeShieldApply(
            CommandSourceStack src,
            Entity target,
            String layerId,
            double amount,
            int durationTicks,
            int priority
    ) {
        if (!(target instanceof LivingEntity living)) {
            src.sendFailure(Component.literal("Цель должна быть LivingEntity."));
            return 0;
        }
        NoctoDefenseEngine.applyShield(src.getLevel(), living, layerId, amount, durationTicks, priority);
        double total = NoctoDefenseEngine.getTotalShield(living.getUUID());
        src.sendSuccess(() -> Component.literal(String.format(
                "§b[NoctoShield] §fНаложен слой §e%s §f(%.1f, prio=%d, ticks=%d) на %s. Суммарный щит: §a%.1f",
                layerId, amount, priority, durationTicks, living.getName().getString(), total
        )), false);
        return 1;
    }

    private static int executeStaggerAdd(CommandSourceStack src, Entity target, double amount) {
        if (!(target instanceof LivingEntity living)) {
            src.sendFailure(Component.literal("Цель должна быть LivingEntity."));
            return 0;
        }
        LivingEntity attacker = src.getEntity() instanceof LivingEntity le ? le : null;
        boolean broke = NoctoDefenseEngine.addStagger(src.getLevel(), attacker, living, amount);
        src.sendSuccess(() -> Component.literal(String.format(
                "§6[NoctoStagger] §fНанесено §e%.1f Stagger §fпо %s %s",
                amount, living.getName().getString(), broke ? "§c[STAGGER BREAK!]" : "§7(накопление)"
        )), false);
        return 1;
    }

    private static int executeFastTp(CommandSourceStack src, Identifier dimId, double x, double y, double z) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;

        ResourceKey<Level> targetKey = ResourceKey.create(Registries.DIMENSION, dimId);
        ServerLevel targetLevel = src.getServer().getLevel(targetKey);
        if (targetLevel == null) {
            src.sendFailure(Component.literal("§c[NoctoTP] Измерение не найдено: " + dimId));
            return 0;
        }

        long startMs = System.currentTimeMillis();
        NoctoFastTeleport.teleport(player, targetLevel, x, y, z, player.getYRot(), player.getXRot(), 2)
                .thenAccept(ok -> src.getServer().execute(() -> {
                    long dt = System.currentTimeMillis() - startMs;
                    if (ok) {
                        src.sendSuccess(() -> Component.literal(String.format(
                                "§a[NoctoTP] §fПереход в §e%s §7(%.1f, %.1f, %.1f) §fвыполнен за §a%d мс",
                                dimId, x, y, z, dt
                        )), false);
                    } else {
                        src.sendFailure(Component.literal("§c[NoctoTP] Телепорт отменён или не выполнен."));
                    }
                }));
        return 1;
    }

    private static int executeInstanceCreate(CommandSourceStack src, String prefix) {
        NoctoInstanceManager.InstanceHandle handle = NoctoInstanceManager.createInstance(
                src.getServer(),
                InstanceConfig.bossArena(prefix, 0.5, 65.0, 0.5)
        );
        src.sendSuccess(() -> Component.literal(String.format(
                "§a[NoctoInstance] §fСоздан временный инстанс §e%s §8(%s)§f. Вход: §7/nocto instance enter %s",
                handle.instanceId(), handle.dimensionKey().identifier(), handle.instanceId()
        )), false);
        return 1;
    }

    private static int executeInstanceEnter(CommandSourceStack src, String instanceId) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        NoctoInstanceManager.enterInstance(player, instanceId).thenAccept(ok -> src.getServer().execute(() -> {
            if (ok) {
                src.sendSuccess(() -> Component.literal("§a[NoctoInstance] §fВы вошли в инстанс §e" + instanceId), false);
            } else {
                src.sendFailure(Component.literal("§c[NoctoInstance] Инстанс '" + instanceId + "' не найден."));
            }
        }));
        return 1;
    }

    private static int executeInstanceLeave(CommandSourceStack src) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        NoctoInstanceManager.leaveInstance(player);
        src.sendSuccess(() -> Component.literal("§e[NoctoInstance] §fВозврат из инстанса выполнен."), false);
        return 1;
    }

    private static int executeInstanceDestroy(CommandSourceStack src, String instanceId) {
        boolean ok = NoctoInstanceManager.destroyInstance(src.getServer(), instanceId, "admin_command");
        if (ok) {
            src.sendSuccess(() -> Component.literal("§e[NoctoInstance] §fИнстанс §e" + instanceId + " §fзакрыт и выгружен из RAM."), false);
            return 1;
        }
        src.sendFailure(Component.literal("§c[NoctoInstance] Инстанс '" + instanceId + "' не найден."));
        return 0;
    }

    private static int executeWorldModeGet(CommandSourceStack src) {
        ServerLevel level = src.getLevel();
        String dimId = level.dimension().identifier().toString();
        WorldPersistenceMode mode = NoctoWorldProtectionConfig.getMode(dimId);
        int dirty = NoctoCowOverlayManager.dirtyBlockCount(level.dimension());
        src.sendSuccess(() -> Component.literal(String.format(
                "§b[NoctoWorldMode] §fМир §e%s §8| §7Режим: §a%s §8| §7CoW-изменений в RAM: §f%d",
                dimId, mode, dirty
        )), false);
        return 1;
    }

    private static int executeWorldModeSet(CommandSourceStack src, String modeRaw) {
        WorldPersistenceMode parsed;
        try {
            parsed = WorldPersistenceMode.valueOf(modeRaw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            src.sendFailure(Component.literal("Неизвестный режим: " + modeRaw + " (доступны: normal, read_only, copy_on_write)"));
            return 0;
        }
        String dimId = src.getLevel().dimension().identifier().toString();
        NoctoWorldProtectionConfig.setMode(dimId, parsed);
        src.sendSuccess(() -> Component.literal(String.format(
                "§a[NoctoWorldMode] §fДля мира §e%s §fустановлен режим §b%s",
                dimId, parsed
        )), false);
        return 1;
    }

    private static int executeWorldModeRollback(CommandSourceStack src, int radius) {
        ServerLevel level = src.getLevel();
        int restored;
        if (radius > 0) {
            restored = NoctoCowOverlayManager.rollbackRadius(level, net.minecraft.core.BlockPos.containing(src.getPosition()), radius);
        } else {
            restored = NoctoCowOverlayManager.rollbackDimension(level);
        }
        int finalRestored = restored;
        src.sendSuccess(() -> Component.literal(String.format(
                "§a[NoctoWorldMode] §fОткат CoW-оверлея завершён: восстановлено §e%d §fблоков.",
                finalRestored
        )), false);
        return 1;
    }

    private static int executeHitboxObb(CommandSourceStack src, double hx, double hy, double hz) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        net.minecraft.world.phys.Vec3 center = player.getEyePosition().add(look.scale(hz));
        long t0 = System.nanoTime();
        java.util.List<LivingEntity> hits = NoctoHitboxEngine.findInObb(
                src.getLevel(), center, player.getYRot(), player.getXRot(), hx, hy, hz, player
        );
        long us = (System.nanoTime() - t0) / 1_000L;
        return reportHitboxResult(src, "OBB", hits, us);
    }

    private static int executeHitboxCone(CommandSourceStack src, double range, double angleDeg) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        long t0 = System.nanoTime();
        java.util.List<LivingEntity> hits = NoctoHitboxEngine.findInCone(
                src.getLevel(), player.position(), player.getYRot(), range, angleDeg, 2.5, player
        );
        long us = (System.nanoTime() - t0) / 1_000L;
        return reportHitboxResult(src, String.format("CONE %.1fm/%.0f°", range, angleDeg), hits, us);
    }

    private static int executeHitboxRing(CommandSourceStack src, double innerR, double outerR) {
        ServerPlayer player = requirePlayer(src);
        if (player == null) return 0;
        long t0 = System.nanoTime();
        java.util.List<LivingEntity> hits = NoctoHitboxEngine.findInRing(
                src.getLevel(), player.position(), innerR, outerR, -2.0, 3.0, player
        );
        long us = (System.nanoTime() - t0) / 1_000L;
        return reportHitboxResult(src, String.format("RING %.1f..%.1fm", innerR, outerR), hits, us);
    }

    private static int reportHitboxResult(CommandSourceStack src, String label, java.util.List<LivingEntity> hits, long micros) {
        String names = hits.isEmpty() ? "—" : hits.stream()
                .limit(8)
                .map(e -> e.getName().getString())
                .collect(Collectors.joining(", "));
        src.sendSuccess(() -> Component.literal(String.format(
                "§b[NoctoHitbox %s] §fПопаданий: §a%d §7(%d мкс, Rust=%s) §8| §fЦели: §e%s",
                label, hits.size(), micros, NoctoNativeBridge.isLoaded(), names
        )), false);
        return hits.size();
    }

    private static ServerPlayer requirePlayer(CommandSourceStack src) {
        try {
            return src.getPlayerOrException();
        } catch (Exception e) {
            src.sendFailure(Component.literal("Эту команду нужно вызывать от имени игрока."));
            return null;
        }
    }

    private static NoctoDamageType parseDamageType(String input) {
        String norm = input.trim().toLowerCase(Locale.ROOT);
        for (NoctoDamageType t : NoctoDamageType.values()) {
            if (t.key().equals(norm) || t.name().toLowerCase(Locale.ROOT).equals(norm)) {
                return t;
            }
        }
        return null;
    }
}
