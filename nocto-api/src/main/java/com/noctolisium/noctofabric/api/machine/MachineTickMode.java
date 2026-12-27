package com.noctolisium.noctofabric.api.machine;

/**
 * Режим тикинга механизма в планировщике NoctoMachineEngine.
 */
public enum MachineTickMode {
    /** Игрок рядом: тикает с базовым интервалом машины. */
    ACTIVE_NEAR,
    /** Загруженный чанк вдалеке от игроков: тикает пакетом с накопленным deltaTicks (до 20x меньше нагрузки на CPU). */
    ACTIVE_FAR_BATCHED,
    /** Машина простаивает (нет входа/энергии или выход полон): 0 CPU до пробуждения событием. */
    SLEEPING
}
