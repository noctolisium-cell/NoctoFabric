package com.noctolisium.noctofabric.api.gacha;

import java.util.ArrayList;
import java.util.List;

/**
 * Data-driven описание баннера гачи (загружается из JSON или регистрируется через API).
 * Несколько баннеров одного типа могут делить общий pityPoolId (перенос гаранта).
 */
public record GachaBanner(
        String bannerId,
        String pityPoolId,
        String displayName,
        double baseRate5,
        int softPityStart,
        int hardPity,
        long startEpochMillis,
        long endEpochMillis,
        List<String> featured5StarIds,
        List<String> standard5StarIds,
        List<String> pool4StarIds,
        List<String> pool3StarIds
) {
    /**
     * Проверяет, активен ли баннер в указанное серверное время.
     * Значения startEpochMillis <= 0 или endEpochMillis <= 0 означают отсутствие ограничения.
     */
    public boolean isActiveAt(long serverEpochMillis) {
        if (startEpochMillis > 0 && serverEpochMillis < startEpochMillis) {
            return false;
        }
        if (endEpochMillis > 0 && serverEpochMillis > endEpochMillis) {
            return false;
        }
        return true;
    }

    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (bannerId == null || bannerId.isBlank()) {
            errors.add("bannerId не может быть пустым");
        }
        if (pityPoolId == null || pityPoolId.isBlank()) {
            errors.add("pityPoolId не может быть пустым");
        }
        if (baseRate5 <= 0.0 || baseRate5 > 1.0) {
            errors.add("baseRate5 должен быть в диапазоне (0.0, 1.0]");
        }
        if (hardPity < 1) {
            errors.add("hardPity должен быть >= 1");
        }
        if (softPityStart < 1 || softPityStart > hardPity) {
            errors.add("softPityStart должен быть в диапазоне [1, hardPity]");
        }
        if (featured5StarIds == null || featured5StarIds.isEmpty()) {
            errors.add("featured5StarIds не может быть пустым");
        }
        if (standard5StarIds == null || standard5StarIds.isEmpty()) {
            errors.add("standard5StarIds не может быть пустым");
        }
        if (pool4StarIds == null || pool4StarIds.isEmpty()) {
            errors.add("pool4StarIds не может быть пустым");
        }
        if (pool3StarIds == null || pool3StarIds.isEmpty()) {
            errors.add("pool3StarIds не может быть пустым");
        }
        return errors;
    }
}
