package com.noctolisium.noctofabric.core.profiler;

import com.noctolisium.noctofabric.core.machine.NoctoMachineEngine;
import com.noctolisium.noctofabric.core.weapon.NoctoWeaponRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Аудитор масштабируемости контента (BlockState-взрыв, механизмы, архетипы оружий):
 * помогает заранее выявлять «тяжёлые» блоки с сотнями BlockState-комбинаций
 * и следить за бюджетом тиков фабрик и кэшем оружий.
 */
public final class NoctoContentAuditor {
    private static final int HEAVY_BLOCKSTATE_THRESHOLD = 64;

    private NoctoContentAuditor() {}

    public static String formatScaleReport() {
        int blockCount = 0;
        int totalBlockStates = 0;
        List<BlockWeight> heavyBlocks = new ArrayList<>();

        for (Block block : BuiltInRegistries.BLOCK) {
            blockCount++;
            int states = block.getStateDefinition().getPossibleStates().size();
            totalBlockStates += states;
            if (states >= HEAVY_BLOCKSTATE_THRESHOLD) {
                heavyBlocks.add(new BlockWeight(BuiltInRegistries.BLOCK.getKey(block).toString(), states));
            }
        }
        heavyBlocks.sort(Comparator.comparingInt(BlockWeight::states).reversed());

        int itemCount = BuiltInRegistries.ITEM.size();
        int weaponArchetypes = NoctoWeaponRegistry.archetypeCount();
        int weaponCache = NoctoWeaponRegistry.cacheSize();
        double hitRate = NoctoWeaponRegistry.cacheHitRatePercent();

        int totalMachines = NoctoMachineEngine.totalMachines();
        int activeMachines = NoctoMachineEngine.activeMachines();
        int sleepingMachines = NoctoMachineEngine.sleepingMachines();
        int deferredMachines = NoctoMachineEngine.lastDeferredCount();
        long machineMicros = NoctoMachineEngine.lastTickMicros();

        StringBuilder sb = new StringBuilder();
        sb.append("§b[NoctoScale Auditor] Масштабируемость контента:\n");
        sb.append(String.format(Locale.ROOT,
                "§7Блоков: §f%d §8| §7BlockStates: §e%d §8(тяжёлых >=%d: §c%d§8)\n",
                blockCount, totalBlockStates, HEAVY_BLOCKSTATE_THRESHOLD, heavyBlocks.size()));
        sb.append(String.format(Locale.ROOT,
                "§7Предметов: §f%d §8| §7Архетипов оружий: §a%d §8| §7Кэш статов: §f%d §8(hit %.1f%%)\n",
                itemCount, weaponArchetypes, weaponCache, hitRate));
        sb.append(String.format(Locale.ROOT,
                "§7Механизмы: §a%d активн. §8/ §b%d спят (0 CPU) §8/ §f%d всего §8| §7Отложено: §e%d §8| §7Тик: §f%d мкс\n",
                activeMachines, sleepingMachines, totalMachines, deferredMachines, machineMicros));
        sb.append(String.format(Locale.ROOT,
                "§7Оптимизация ОЗУ: §a%d интерн. §8/ §e%d дубл. карт §8| §7Дроп слито: §f%d §8| §7Инстанс-сундуков: §f%d",
                NoctoMemoryOptimizer.poolSize(),
                NoctoMemoryOptimizer.duplicatePropertyMapsDetected(),
                com.noctolisium.noctofabric.core.world.NoctoDropMergeEngine.totalMergedStacks(),
                com.noctolisium.noctofabric.core.world.NoctoInstancedLootEngine.chestCount()));

        if (!heavyBlocks.isEmpty()) {
            sb.append("\n§7Топ тяжёлых блоков по BlockState:");
            int limit = Math.min(5, heavyBlocks.size());
            for (int i = 0; i < limit; i++) {
                BlockWeight bw = heavyBlocks.get(i);
                sb.append("\n§8  - §f").append(bw.id()).append(" §e(").append(bw.states()).append(" states)");
            }
        }
        return sb.toString();
    }

    private record BlockWeight(String id, int states) {}
}
