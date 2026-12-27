package com.noctolisium.noctofabric.core.damage;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;

/**
 * Перемаппинг стандартных DamageTypes Minecraft 26.4.1 в ядровые типы урона
 * по модели Arknights: Endfield (Physical, Heat, Electric, Cryo, Nature, Aether) + True Damage.
 */
public final class VanillaDamageRemapper {
    private VanillaDamageRemapper() {}

    public static NoctoDamageType remap(DamageSource source) {
        if (source == null) {
            return NoctoDamageType.PHYSICAL;
        }

        // Чистый урон (проходит сквозь защиту и все резисты)
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD)
                || source.is(DamageTypes.GENERIC_KILL)
                || source.is(DamageTypes.STARVE)) {
            return NoctoDamageType.TRUE_DAMAGE;
        }

        // Heat (Arts)
        if (source.is(DamageTypes.IN_FIRE)
                || source.is(DamageTypes.ON_FIRE)
                || source.is(DamageTypes.LAVA)
                || source.is(DamageTypes.HOT_FLOOR)
                || source.is(DamageTypes.CAMPFIRE)
                || source.is(DamageTypes.FIREBALL)
                || source.is(DamageTypes.UNATTRIBUTED_FIREBALL)) {
            return NoctoDamageType.HEAT;
        }

        // Electric (Arts)
        if (source.is(DamageTypes.LIGHTNING_BOLT)) {
            return NoctoDamageType.ELECTRIC;
        }

        // Cryo (Arts)
        if (source.is(DamageTypes.FREEZE)) {
            return NoctoDamageType.CRYO;
        }

        // Nature (Arts)
        if (source.is(DamageTypes.DROWN)
                || source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypes.STING)
                || source.is(DamageTypes.THORNS)
                || source.is(DamageTypes.MAGIC)
                || source.is(DamageTypes.INDIRECT_MAGIC)) {
            return NoctoDamageType.NATURE;
        }

        // Aether
        if (source.is(DamageTypes.SONIC_BOOM)
                || source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.WITHER_SKULL)
                || source.is(DamageTypes.DRAGON_BREATH)) {
            return NoctoDamageType.AETHER;
        }

        // Physical (ближний бой, стрелы, падения, взрывы и остальной физ. урон)
        return NoctoDamageType.PHYSICAL;
    }
}
