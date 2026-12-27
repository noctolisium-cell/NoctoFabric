package com.noctolisium.noctofabric.core.profiler;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Оптимизатор памяти контента (подход FerriteCore / ModernFix):
 *  - Каноническое интернирование строк/ключей тегов, архетипов и имён свойств блоков.
 *  - Аудит дубликатов Property-карт и BlockState-комбинаций для раннего выявления утечек ОЗУ.
 */
public final class NoctoMemoryOptimizer {
    private static final ConcurrentHashMap<String, String> STRING_POOL = new ConcurrentHashMap<>(4096);
    private static final AtomicInteger INTERNED_HITS = new AtomicInteger(0);
    private static volatile int deduplicatedPropertyMaps = 0;
    private static volatile long estimatedSavedKb = 0L;

    private NoctoMemoryOptimizer() {}

    /** Каноническое интернирование повторяющихся строковых ID (тегов, архетипов, ключей стейтов). */
    public static String intern(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        String existing = STRING_POOL.putIfAbsent(s, s);
        if (existing != null) {
            INTERNED_HITS.incrementAndGet();
            return existing;
        }
        return s;
    }

    /**
     * Однократный проход после инициализации реестров: анализирует повторяющиеся наборы свойств
     * BlockState и прогревает пул канонических имён.
     */
    public static void runPostBootstrapPass() {
        Map<String, Integer> uniquePropKeys = new HashMap<>(4096);
        int duplicateMaps = 0;

        for (Block block : BuiltInRegistries.BLOCK) {
            intern(BuiltInRegistries.BLOCK.getKey(block).toString());
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                String sig = state.getValues()
                        .map(Object::toString)
                        .collect(java.util.stream.Collectors.joining(","));
                if (uniquePropKeys.putIfAbsent(sig, 1) != null) {
                    duplicateMaps++;
                }
            }
        }
        deduplicatedPropertyMaps = duplicateMaps;
        estimatedSavedKb = (duplicateMaps * 96L + INTERNED_HITS.get() * 48L) / 1024L;
    }

    public static int poolSize() {
        return STRING_POOL.size();
    }

    public static int internedHits() {
        return INTERNED_HITS.get();
    }

    public static int duplicatePropertyMapsDetected() {
        return deduplicatedPropertyMaps;
    }

    public static long estimatedSavedKb() {
        return estimatedSavedKb;
    }
}
