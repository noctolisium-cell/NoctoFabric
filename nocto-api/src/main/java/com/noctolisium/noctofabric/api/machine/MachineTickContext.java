package com.noctolisium.noctofabric.api.machine;

/**
 * Контекст одного адаптивного тика механизма.
 * {@code deltaTicks} показывает, сколько игровых тиков накопилось с прошлого вызова —
 * умножайте прогресс крафта/генерации энергии на {@code deltaTicks}, чтобы далёкие машины
 * работали с той же точностью, но в 10–20 раз реже.
 */
public record MachineTickContext(
        String dimensionId,
        int x,
        int y,
        int z,
        long packedPos,
        String machineTypeId,
        int deltaTicks,
        MachineTickMode mode,
        Object serverLevel
) {}
