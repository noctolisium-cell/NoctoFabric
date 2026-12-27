package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.api.combat.CombatFeelImpulse;
import com.noctolisium.noctofabric.api.combat.TelegraphShape;
import com.noctolisium.noctofabric.api.combat.TelegraphSpec;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.foundation.NoctoNetChannel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Серверная точка отправки боевых ощущений (Hitstop, Camera Shake, FOV-рывок)
 * и 3D-телеграфов атак боссов/скиллов на клиент одной строкой.
 */
public final class NoctoCombatFeelNet {
    private static volatile boolean registered = false;

    private NoctoCombatFeelNet() {}

    public record CombatFeelS2C(
            int hitstopMs,
            float shakeIntensity,
            int shakeDurationMs,
            float fovKickDeg
    ) implements CustomPacketPayload {
        public static final Type<CombatFeelS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "combat_feel"));

        public static final StreamCodec<RegistryFriendlyByteBuf, CombatFeelS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeVarInt(p.hitstopMs());
                            buf.writeFloat(p.shakeIntensity());
                            buf.writeVarInt(p.shakeDurationMs());
                            buf.writeFloat(p.fovKickDeg());
                        },
                        buf -> new CombatFeelS2C(
                                buf.readVarInt(),
                                buf.readFloat(),
                                buf.readVarInt(),
                                buf.readFloat()
                        )
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record TelegraphS2C(
            String id,
            byte shapeOrd,
            double x,
            double y,
            double z,
            float yawDeg,
            float radiusOrLength,
            float widthOrInnerRadius,
            float angleDeg,
            int durationTicks,
            int argbColor
    ) implements CustomPacketPayload {
        public static final Type<TelegraphS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "telegraph_3d"));

        public static final StreamCodec<RegistryFriendlyByteBuf, TelegraphS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeUtf(p.id(), 64);
                            buf.writeByte(p.shapeOrd());
                            buf.writeDouble(p.x());
                            buf.writeDouble(p.y());
                            buf.writeDouble(p.z());
                            buf.writeFloat(p.yawDeg());
                            buf.writeFloat(p.radiusOrLength());
                            buf.writeFloat(p.widthOrInnerRadius());
                            buf.writeFloat(p.angleDeg());
                            buf.writeVarInt(p.durationTicks());
                            buf.writeInt(p.argbColor());
                        },
                        buf -> new TelegraphS2C(
                                buf.readUtf(64),
                                buf.readByte(),
                                buf.readDouble(),
                                buf.readDouble(),
                                buf.readDouble(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readFloat(),
                                buf.readVarInt(),
                                buf.readInt()
                        )
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public TelegraphSpec toSpec() {
            return new TelegraphSpec(
                    id, TelegraphShape.fromOrdinal(shapeOrd & 0xFF),
                    x, y, z, yawDeg, radiusOrLength, widthOrInnerRadius,
                    angleDeg, durationTicks, argbColor
            );
        }
    }

    public static synchronized void registerCommon() {
        if (registered) {
            return;
        }
        registered = true;
        NoctoNetChannel.registerS2C(CombatFeelS2C.TYPE, CombatFeelS2C.CODEC);
        NoctoNetChannel.registerS2C(TelegraphS2C.TYPE, TelegraphS2C.CODEC);
    }

    public static void sendFeel(ServerPlayer player, CombatFeelImpulse impulse) {
        if (player == null || impulse == null) {
            return;
        }
        NoctoNetChannel.sendToPlayer(player, new CombatFeelS2C(
                impulse.hitstopMs(),
                impulse.shakeIntensity(),
                impulse.shakeDurationMs(),
                impulse.fovKickDeg()
        ));
    }

    public static void broadcastTelegraph(ServerLevel level, TelegraphSpec spec) {
        if (level == null || spec == null) {
            return;
        }
        TelegraphS2C pkt = new TelegraphS2C(
                spec.id(),
                (byte) spec.shape().ordinal(),
                spec.x(), spec.y(), spec.z(),
                spec.yawDeg(),
                spec.radiusOrLength(),
                spec.widthOrInnerRadius(),
                spec.angleDeg(),
                spec.durationTicks(),
                spec.argbColor()
        );
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - spec.x();
            double dz = p.getZ() - spec.z();
            if (dx * dx + dz * dz <= 96.0 * 96.0) {
                NoctoNetChannel.sendToPlayer(p, pkt);
            }
        }
    }
}
