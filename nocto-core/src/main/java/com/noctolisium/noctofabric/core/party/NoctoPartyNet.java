package com.noctolisium.noctofabric.core.party;

import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabricapi.networking.NoctoNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Сетевые пакеты отряда из 4 героев под Minecraft 26.4.1 (CustomPacketPayload + StreamCodec):
 *  - PartySwapC2S: клиент запрашивает переключение на слот 0..3.
 *  - PartySyncS2C: сервер отправляет актуальное состояние всех 4 героев и активный слот.
 */
public final class NoctoPartyNet {
    private static volatile boolean registered = false;

    private NoctoPartyNet() {}

    public record PartySwapC2S(byte targetSlot) implements CustomPacketPayload {
        public static final Type<PartySwapC2S> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "party_swap_c2s"));

        public static final StreamCodec<RegistryFriendlyByteBuf, PartySwapC2S> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeByte(p.targetSlot()),
                buf -> new PartySwapC2S(buf.readByte())
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PartyReorderC2S(byte slotA, byte slotB) implements CustomPacketPayload {
        public static final Type<PartyReorderC2S> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "party_reorder_c2s"));

        public static final StreamCodec<RegistryFriendlyByteBuf, PartyReorderC2S> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeByte(p.slotA());
                    buf.writeByte(p.slotB());
                },
                buf -> new PartyReorderC2S(buf.readByte(), buf.readByte())
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record PartySyncS2C(
            byte activeSlot,
            int globalCooldownTicks,
            List<HeroSlotData> slots
    ) implements CustomPacketPayload {
        public static final Type<PartySyncS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "party_sync_s2c"));

        public static final StreamCodec<RegistryFriendlyByteBuf, PartySyncS2C> CODEC = StreamCodec.of(
                (buf, p) -> {
                    buf.writeByte(p.activeSlot());
                    buf.writeVarInt(p.globalCooldownTicks());
                    buf.writeByte(Math.min(PartyState.MAX_SLOTS, p.slots().size()));
                    for (int i = 0; i < Math.min(PartyState.MAX_SLOTS, p.slots().size()); i++) {
                        HeroSlotData s = p.slots().get(i);
                        buf.writeByte(s.slotIndex());
                        buf.writeUtf(s.heroId() != null ? s.heroId() : "");
                        buf.writeUtf(s.displayName() != null ? s.displayName() : "");
                        buf.writeUtf(s.classId() != null ? s.classId() : "");
                        buf.writeFloat(s.currentHp());
                        buf.writeFloat(s.maxHp());
                        buf.writeFloat(s.energy());
                        buf.writeFloat(s.maxEnergy());
                        buf.writeVarInt(s.swapCooldownTicks());
                        buf.writeBoolean(s.alive());
                    }
                },
                buf -> {
                    byte active = buf.readByte();
                    int globalCd = buf.readVarInt();
                    int count = buf.readByte() & 0xFF;
                    List<HeroSlotData> list = new ArrayList<>(PartyState.MAX_SLOTS);
                    for (int i = 0; i < count; i++) {
                        list.add(new HeroSlotData(
                                buf.readByte() & 0xFF,
                                buf.readUtf(),
                                buf.readUtf(),
                                buf.readUtf(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readVarInt(),
                                buf.readBoolean()
                        ));
                    }
                    return new PartySyncS2C(active, globalCd, list);
                }
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void registerCommon() {
        if (registered) {
            return;
        }
        registered = true;

        NoctoNetworking.registerC2S(PartySwapC2S.TYPE, PartySwapC2S.CODEC, (payload, player) ->
                NoctoPartyEngine.swapToSlot(player, payload.targetSlot() & 0xFF)
        );
        NoctoNetworking.registerC2S(PartyReorderC2S.TYPE, PartyReorderC2S.CODEC, (payload, player) ->
                NoctoPartyEngine.reorderSlots(player, payload.slotA() & 0xFF, payload.slotB() & 0xFF)
        );
        NoctoNetworking.registerS2C(PartySyncS2C.TYPE, PartySyncS2C.CODEC);
    }

    public static void sendPartySync(ServerPlayer player, PartyState state) {
        if (player == null || state == null || !NoctoNetworking.canSendToPlayer(player, PartySyncS2C.TYPE)) {
            return;
        }
        NoctoNetworking.sendToPlayer(player, new PartySyncS2C(
                (byte) state.activeSlotIndex(),
                state.globalSwapCooldownTicks(),
                state.allSlots()
        ));
    }
}
