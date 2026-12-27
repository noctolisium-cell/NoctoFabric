package com.noctolisium.noctofabric.core.client;

import com.noctolisium.noctofabric.api.client.NoctoClientState;
import com.noctolisium.noctofabric.api.config.DefenseMode;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.DamageNumberReceivedEvent;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.DefenseStateSyncedEvent;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.LocalStatsSyncedEvent;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.ReactionStateSyncedEvent;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.core.network.NoctoNetSync;
import com.noctolisium.noctofabricapi.client.hud.NoctoHudRegistry;
import com.noctolisium.noctofabricapi.command.NoctoClientCommandRegistry;
import com.noctolisium.noctofabricapi.lifecycle.NoctoClientLifecycleEvents;
import com.noctolisium.noctofabricapi.networking.NoctoClientNetworking;
import net.fabricmc.api.ClientModInitializer;

/**
 * Клиентская точка входа ядра NoctoFabric:
 * принимает дельта-пакеты от NoctoNetSync, обновляет NoctoClientState
 * и публикует события в NoctoEventBus.CORE для сторонних HUD/VFX-модов.
 */
public final class NoctoFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        com.noctolisium.noctofabric.core.client.render.NoctoUpscalerRuntime.init();
        com.noctolisium.noctofabric.core.client.input.NoctoKeybindRegistry.initDefaults();
        com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine.init();

        NoctoHudRegistry.addLast(
                net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        com.noctolisium.noctofabric.core.NoctoFabricCore.CORE_ID,
                        "party_hud"
                ),
                com.noctolisium.noctofabric.core.client.gui.NoctoPartyHudOverlay::render
        );

        NoctoHudRegistry.addLast(
                net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        com.noctolisium.noctofabric.core.NoctoFabricCore.CORE_ID,
                        "dev_overlay"
                ),
                com.noctolisium.noctofabric.core.client.gui.NoctoDevOverlay::render
        );

        com.noctolisium.noctofabric.core.foundation.NoctoClientLifecycle.onClientTickEnd(mc -> {
            com.noctolisium.noctofabric.core.client.input.NoctoKeybindRegistry.tickClient(mc);
            com.noctolisium.noctofabric.core.client.render.NoctoDynamicLightsEngine.tickClient(mc);
            com.noctolisium.noctofabric.core.client.render.NoctoCombatFeelClient.tickClient(mc);
            com.noctolisium.noctofabric.core.client.gui.NoctoDevOverlay.tickClient(mc);
        });

        // Регистрируем собственные кнопки ядра в OptionsScreen через публичный NoctoScreenRegistry API (нативная вставка в GridLayout)
        com.noctolisium.noctofabric.api.NoctoBuilders.screenButton("noctofabric:options_settings")
                .onScreen(com.noctolisium.noctofabric.api.ui.ScreenTarget.OPTIONS)
                .insertInGridAfter(4)
                .priority(10)
                .size(150, 20)
                .label("NoctoFabric...")
                .onClick(s -> com.noctolisium.noctofabric.core.client.gui.NoctoSettingsScreen.open((net.minecraft.client.gui.screens.Screen) s))
                .register();

        com.noctolisium.noctofabric.api.NoctoBuilders.screenButton("noctofabric:options_mods")
                .onScreen(com.noctolisium.noctofabric.api.ui.ScreenTarget.OPTIONS)
                .insertInGridAfter(4)
                .priority(20)
                .size(150, 20)
                .label(() -> "Моды (" + com.noctolisium.noctofabric.core.client.gui.NoctoModsScreen.countVisibleMods() + ")...")
                .onClick(s -> com.noctolisium.noctofabric.core.client.gui.NoctoModsScreen.open((net.minecraft.client.gui.screens.Screen) s))
                .register();

        NoctoClientCommandRegistry.register(dispatcher -> {
            dispatcher.register(NoctoClientCommandRegistry.literal("noctoui")
                    .executes(ctx -> {
                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                        mc.execute(() -> com.noctolisium.noctofabric.core.client.gui.NoctoSettingsScreen.open(mc.gui.screen()));
                        return 1;
                    }));
            dispatcher.register(NoctoClientCommandRegistry.literal("noctomods")
                    .executes(ctx -> {
                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                        mc.execute(() -> com.noctolisium.noctofabric.core.client.gui.NoctoModsScreen.open(mc.gui.screen()));
                        return 1;
                    }));
            dispatcher.register(NoctoClientCommandRegistry.literal("noctocutscene")
                    .executes(ctx -> {
                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                        mc.execute(() -> com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine.playPreview(mc.gui.screen()));
                        return 1;
                    })
                    .then(NoctoClientCommandRegistry.literal("preview")
                            .executes(ctx -> {
                                net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                                mc.execute(() -> com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine.playPreview(mc.gui.screen()));
                                return 1;
                            }))
                    .then(NoctoClientCommandRegistry.literal("reload")
                            .executes(ctx -> {
                                boolean ok = com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine.reloadFromConfig();
                                ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(
                                        ok ? "§a[NoctoCutscene] Конфиг config/noctofabric_loading_cutscene.json перезагружен."
                                                : "§e[NoctoCutscene] Используется встроенная катсцена (проверь config/noctofabric_loading_cutscene.json)."
                                ));
                                return 1;
                            }))
                    .then(NoctoClientCommandRegistry.literal("toggle")
                            .executes(ctx -> {
                                boolean next = !com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry.isGloballyEnabled();
                                com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry.setGloballyEnabled(next);
                                ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(
                                        next ? "§a[NoctoCutscene] Загрузочные катсцены ВКЛЮЧЕНЫ."
                                                : "§7[NoctoCutscene] Загрузочные катсцены выключены."
                                ));
                                return 1;
                            })));
            dispatcher.register(NoctoClientCommandRegistry.literal("noctokeys")
                    .executes(ctx -> {
                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                        mc.execute(() -> com.noctolisium.noctofabric.core.client.gui.NoctoKeyboardScreen.open(mc.gui.screen()));
                        return 1;
                    }));
            dispatcher.register(NoctoClientCommandRegistry.literal("noctodev")
                    .executes(ctx -> {
                        boolean on = com.noctolisium.noctofabric.core.client.gui.NoctoDevOverlay.toggle();
                        ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(
                                on ? "§a[NoctoDev] Визуальный Dev-режим ВКЛЮЧЁН (оверлей + 3D-границы зон)."
                                        : "§7[NoctoDev] Визуальный Dev-режим выключен."
                        ));
                        return 1;
                    }));
            // Клиентская обходная команда /noctoparty для локального мира даже без включённых читов
            dispatcher.register(NoctoClientCommandRegistry.literal("noctoparty")
                    .executes(ctx -> {
                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                        mc.execute(() -> com.noctolisium.noctofabric.core.client.gui.NoctoPartyScreen.open(mc.gui.screen()));
                        return 1;
                    })
                    .then(NoctoClientCommandRegistry.literal("ui")
                            .executes(ctx -> {
                                net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                                mc.execute(() -> com.noctolisium.noctofabric.core.client.gui.NoctoPartyScreen.open(mc.gui.screen()));
                                return 1;
                            }))
                    .then(NoctoClientCommandRegistry.literal("info")
                            .executes(ctx -> {
                                var state = NoctoClientState.getLocalParty();
                                StringBuilder sb = new StringBuilder("§b[NoctoParty Local] Активный слот: #" + (state.activeSlotIndex() + 1) + "\n");
                                for (var s : state.allSlots()) {
                                    String mark = (s.slotIndex() == state.activeSlotIndex()) ? "§a▶ " : "§7  ";
                                    sb.append(mark).append("#").append(s.slotIndex() + 1).append(": ")
                                            .append(s.isEmpty() ? "§8<пусто>" : "§f" + s.displayName() + " §7[" + s.classId() + "]")
                                            .append("\n");
                                }
                                ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(sb.toString().trim()));
                                return 1;
                            }))
                    .then(NoctoClientCommandRegistry.literal("swap")
                            .then(NoctoClientCommandRegistry.argument("slot", net.minecraft.commands.arguments.IntegerArgument.integer(1, 4))
                                    .executes(ctx -> {
                                        int idx = net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "slot") - 1;
                                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                                        if (NoctoClientNetworking.canSend(com.noctolisium.noctofabric.core.party.NoctoPartyNet.PartySwapC2S.TYPE)) {
                                            NoctoClientNetworking.send(new com.noctolisium.noctofabric.core.party.NoctoPartyNet.PartySwapC2S((byte) idx));
                                        } else if (mc.getSingleplayerServer() != null && mc.player != null) {
                                            java.util.UUID uuid = mc.player.getUUID();
                                            mc.getSingleplayerServer().execute(() -> {
                                                var sp = mc.getSingleplayerServer().getPlayerList().getPlayer(uuid);
                                                if (sp != null) {
                                                    com.noctolisium.noctofabric.core.party.NoctoPartyEngine.swapToSlot(sp, idx);
                                                }
                                            });
                                        }
                                        return 1;
                                    })))
                    .then(NoctoClientCommandRegistry.literal("set")
                            .then(NoctoClientCommandRegistry.argument("slot", net.minecraft.commands.arguments.IntegerArgument.integer(1, 4))
                                    .then(NoctoClientCommandRegistry.argument("heroId", net.minecraft.commands.arguments.StringArgument.word())
                                            .then(NoctoClientCommandRegistry.argument("classId", net.minecraft.commands.arguments.StringArgument.word())
                                                    .executes(ctx -> {
                                                        int idx = net.minecraft.commands.arguments.IntegerArgument.getInteger(ctx, "slot") - 1;
                                                        String heroId = net.minecraft.commands.arguments.StringArgument.getString(ctx, "heroId");
                                                        String classId = net.minecraft.commands.arguments.StringArgument.getString(ctx, "classId");
                                                        net.minecraft.client.Minecraft mc = ctx.getSource().getClient();
                                                        if (mc.getSingleplayerServer() != null && mc.player != null) {
                                                            java.util.UUID uuid = mc.player.getUUID();
                                                            mc.getSingleplayerServer().execute(() -> {
                                                                var sp = mc.getSingleplayerServer().getPlayerList().getPlayer(uuid);
                                                                if (sp != null) {
                                                                    float maxHp = sp.getMaxHealth();
                                                                    var hero = new com.noctolisium.noctofabric.api.party.HeroSlotData(
                                                                            idx, heroId, heroId, classId, maxHp, maxHp, 100f, 100f, 0, true
                                                                    );
                                                                    com.noctolisium.noctofabric.core.party.NoctoPartyEngine.setHeroSlot(sp, idx, hero);
                                                                }
                                                            });
                                                            ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.literal(
                                                                    "§a[NoctoParty Local] Слот #" + (idx + 1) + " назначен: §f" + heroId + " §7[" + classId + "]"
                                                            ));
                                                            return 1;
                                                        }
                                                        ctx.getSource().sendError(net.minecraft.network.chat.Component.literal(
                                                                "§c/noctoparty set доступен в локальном мире; на сервере используйте /nocto party set"
                                                        ));
                                                        return 0;
                                                    }))))));
        });

        NoctoClientNetworking.registerReceiver(NoctoNetSync.DamageNumberS2C.TYPE, (payload, client) ->
                NoctoEventBus.CORE.post(new DamageNumberReceivedEvent(
                        payload.entityId(),
                        payload.x(),
                        payload.y(),
                        payload.z(),
                        NoctoDamageType.fromNativeId(payload.damageTypeNativeId() & 0xFF),
                        payload.hpDamage(),
                        payload.shieldAbsorbed(),
                        payload.crit()
                ))
        );

        NoctoClientNetworking.registerReceiver(com.noctolisium.noctofabric.core.state.NoctoStateNet.StateSyncS2C.TYPE, (payload, client) -> {
            String val = payload.cleared() ? null : payload.value();
            var scope = payload.scope();
            NoctoClientState.updateSyncedState(scope, payload.ownerId(), payload.key(), val);
            NoctoEventBus.CORE.post(new com.noctolisium.noctofabric.api.event.StateEvents.ClientStateSyncedEvent(
                    scope, payload.ownerId(), payload.key(), val
            ));
        });

        NoctoClientNetworking.registerReceiver(NoctoNetSync.ReactionDeltaS2C.TYPE, (payload, client) -> {
            NoctoDamageType element = payload.artsElementNativeId() >= 0
                    ? NoctoDamageType.fromNativeId(payload.artsElementNativeId() & 0xFF)
                    : null;
            ReactionStateSyncedEvent event = new ReactionStateSyncedEvent(
                    payload.entityId(),
                    element,
                    payload.artsStacks() & 0xFF,
                    payload.vulnerableStacks() & 0xFF,
                    payload.activeReactionMask() & 0xFF
            );
            NoctoClientState.updateEntityReactions(event);
            NoctoEventBus.CORE.post(event);
        });

        NoctoClientNetworking.registerReceiver(NoctoNetSync.StatDeltaSyncS2C.TYPE, (payload, client) -> {
            LocalStatsSyncedEvent prev = NoctoClientState.getLocalStats();
            int mask = payload.dirtyMask();

            DefenseMode mode = prev.defenseMode();
            if ((mask & NoctoNetSync.BIT_DEFENSE_MODE) != 0) {
                DefenseMode[] modes = DefenseMode.values();
                int ord = payload.defenseModeOrdinal() & 0xFF;
                if (ord < modes.length) {
                    mode = modes[ord];
                }
            }

            float[] res = prev.resistances().clone();
            if ((mask & NoctoNetSync.BIT_RES_PHYSICAL) != 0) res[0] = payload.resPhysical();
            if ((mask & NoctoNetSync.BIT_RES_HEAT) != 0) res[1] = payload.resHeat();
            if ((mask & NoctoNetSync.BIT_RES_ELECTRIC) != 0) res[2] = payload.resElectric();
            if ((mask & NoctoNetSync.BIT_RES_CRYO) != 0) res[3] = payload.resCryo();
            if ((mask & NoctoNetSync.BIT_RES_NATURE) != 0) res[4] = payload.resNature();
            if ((mask & NoctoNetSync.BIT_RES_AETHER) != 0) res[5] = payload.resAether();

            LocalStatsSyncedEvent updated = new LocalStatsSyncedEvent(
                    mode,
                    (mask & NoctoNetSync.BIT_DEFENSE) != 0 ? payload.defense() : prev.defense(),
                    (mask & NoctoNetSync.BIT_ATK) != 0 ? payload.atk() : prev.atk(),
                    (mask & NoctoNetSync.BIT_CRIT_CHANCE) != 0 ? payload.critChance() : prev.critChance(),
                    (mask & NoctoNetSync.BIT_CRIT_MULT) != 0 ? payload.critMultiplier() : prev.critMultiplier(),
                    (mask & NoctoNetSync.BIT_ARMOR_PEN) != 0 ? payload.armorPenPct() : prev.armorPenPct(),
                    (mask & NoctoNetSync.BIT_FLAT_PEN) != 0 ? payload.flatPen() : prev.flatPen(),
                    res
            );
            NoctoClientState.updateLocalStats(updated);
            NoctoEventBus.CORE.post(updated);
        });

        NoctoClientNetworking.registerReceiver(NoctoNetSync.DefenseDeltaS2C.TYPE, (payload, client) -> {
            DefenseStateSyncedEvent event = new DefenseStateSyncedEvent(
                    payload.entityId(),
                    payload.totalShield(),
                    payload.maxShield(),
                    payload.staggerCurrent(),
                    payload.staggerMax(),
                    payload.staggered(),
                    payload.staggerTicksLeft()
            );
            NoctoClientState.updateEntityDefense(event);
            NoctoEventBus.CORE.post(event);
        });

        NoctoClientNetworking.registerReceiver(NoctoNetSync.FastTeleportHintS2C.TYPE, (payload, client) -> {
            NoctoClientState.markFastTeleportWindow(payload.durationMs());
            NoctoClientState.clearEntityCachesOnly();
        });

        NoctoClientNetworking.registerReceiver(com.noctolisium.noctofabric.core.party.NoctoPartyNet.PartySyncS2C.TYPE, (payload, client) -> {
            com.noctolisium.noctofabric.api.party.PartyState state = new com.noctolisium.noctofabric.api.party.PartyState();
            state.setActiveSlotIndex(payload.activeSlot() & 0xFF);
            state.setGlobalSwapCooldownTicks(payload.globalCooldownTicks());
            for (com.noctolisium.noctofabric.api.party.HeroSlotData slot : payload.slots()) {
                state.setSlot(slot.slotIndex(), slot);
            }
            NoctoClientState.updateLocalParty(state);
            NoctoEventBus.CORE.post(new com.noctolisium.noctofabric.api.event.PartyEvents.PartySyncedClientEvent(state));
        });

        NoctoClientNetworking.registerReceiver(com.noctolisium.noctofabric.core.combat.NoctoCombatFeelNet.CombatFeelS2C.TYPE, (payload, client) ->
                com.noctolisium.noctofabric.core.client.render.NoctoCombatFeelClient.triggerImpulse(
                        new com.noctolisium.noctofabric.api.combat.CombatFeelImpulse(
                                payload.hitstopMs(),
                                payload.shakeIntensity(),
                                payload.shakeDurationMs(),
                                payload.fovKickDeg()
                        )
                )
        );

        NoctoClientNetworking.registerReceiver(com.noctolisium.noctofabric.core.combat.NoctoCombatFeelNet.TelegraphS2C.TYPE, (payload, client) ->
                com.noctolisium.noctofabric.core.client.render.NoctoCombatFeelClient.spawnTelegraph(
                        payload.toSpec()
                )
        );

        NoctoClientLifecycleEvents.CLIENT_DISCONNECT.register(client ->
                client.execute(() -> {
                    NoctoClientState.clearAll();
                    com.noctolisium.noctofabric.core.client.render.NoctoDynamicLightsEngine.clearAll(client);
                    com.noctolisium.noctofabric.core.client.render.NoctoCombatFeelClient.clearAll();
                })
        );

        com.noctolisium.noctofabric.core.loader.NoctoModLoader.initializeClientMods();
    }
}
