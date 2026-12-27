package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.config.NoctoIFrameConfig;
import com.noctolisium.noctofabric.api.damage.DamagePacket;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.damage.NoctoDamagePipeline;
import com.noctolisium.noctofabric.core.damage.VanillaDamageRemapper;
import com.noctolisium.noctofabric.core.item.NoctoEquipmentSync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ядровый Mixin-перехват конвейера урона LivingEntity под Minecraft 26.4.1:
 * - управляет настраиваемыми i-frames по типу урона (NoctoIFrameConfig) и флагом ignoresIFrames в DamagePacket;
 * - перенаправляет расчёт итогового урона в NoctoDamagePipeline -> Rust (NoctoNativeBridge);
 * - отключает повторное ванильное снижение урона бронёй и чарами, чтобы урон не резался дважды.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {

    @Inject(method = "hurtServer", at = @At("HEAD"))
    private void nocto$prepareIFrames(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (NoctoFabricCore.getConfig() != null && !NoctoFabricCore.getConfig().enableCoreDamageOverhaul()) {
            return;
        }
        DamagePacket packet = NoctoDamagePipeline.peekActivePacket();
        NoctoDamageType type = nocto$resolveDamageType(source, packet);
        boolean bypass = (packet != null && packet.ignoresIFrames()) || NoctoIFrameConfig.bypassesExistingIFrames(type);
        if (bypass) {
            LivingEntity self = (LivingEntity) (Object) this;
            ((EntityAccessor) self).nocto$setInvulnerableTime(0);
        }
    }

    @ModifyVariable(method = "actuallyHurt", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float nocto$overrideDamageAmount(float amount, ServerLevel level, DamageSource source) {
        LivingEntity self = (LivingEntity) (Object) this;
        return NoctoDamagePipeline.processDamage(level, self, source, amount);
    }

    @Inject(method = "getDamageAfterArmorAbsorb", at = @At("HEAD"), cancellable = true)
    private void nocto$bypassVanillaArmor(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        if (NoctoFabricCore.getConfig() == null || NoctoFabricCore.getConfig().enableCoreDamageOverhaul()) {
            cir.setReturnValue(amount);
        }
    }

    @Inject(method = "getDamageAfterMagicAbsorb", at = @At("HEAD"), cancellable = true)
    private void nocto$bypassVanillaMagicProtection(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        if (NoctoFabricCore.getConfig() == null || NoctoFabricCore.getConfig().enableCoreDamageOverhaul()) {
            cir.setReturnValue(amount);
        }
    }

    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void nocto$applyCustomIFrames(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (!Boolean.TRUE.equals(cir.getReturnValue())) {
            return;
        }
        if (NoctoFabricCore.getConfig() != null && !NoctoFabricCore.getConfig().enableCoreDamageOverhaul()) {
            return;
        }
        LivingEntity self = (LivingEntity) (Object) this;
        DamagePacket packet = NoctoDamagePipeline.peekActivePacket();
        if (packet != null) {
            ((EntityAccessor) self).nocto$setInvulnerableTime(packet.customIFrameTicks());
        } else if (NoctoIFrameConfig.isEnabled()) {
            NoctoDamageType type = nocto$resolveDamageType(source, null);
            ((EntityAccessor) self).nocto$setInvulnerableTime(NoctoIFrameConfig.getTicks(type));
        }
    }

    @Unique
    private static NoctoDamageType nocto$resolveDamageType(DamageSource source, DamagePacket packet) {
        if (packet != null && !packet.components().isEmpty()) {
            return packet.components().getFirst().type();
        }
        if (source != null && source.getEntity() instanceof LivingEntity attacker) {
            NoctoDamageType weaponElem = NoctoEquipmentSync.resolveWeaponElement(attacker);
            if (weaponElem != null) {
                return weaponElem;
            }
        }
        return VanillaDamageRemapper.remap(source);
    }
}
