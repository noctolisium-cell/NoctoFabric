package com.noctolisium.noctofabric.api.combat;

/**
 * Ядровые боевые реакции по модели Arknights: Endfield.
 */
public enum CombatReactionType {
    // Одноэлементные Arts Bursts (повторное наложение той же стихии)
    HEAT_BURST,
    ELECTRIC_BURST,
    CRYO_BURST,
    NATURE_BURST,

    // Разноэлементные Arts Reactions (определяются ПОСЛЕДНЕЙ наложенной стихией)
    COMBUSTION,       // ... + Heat     -> взрыв + Heat DoT
    ELECTRIFICATION,  // ... + Electric -> повышенный входящий Arts-урон
    SOLIDIFICATION,   // ... + Cryo     -> заморозка + окно под Shatter
    CORROSION,        // ... + Nature   -> постепенное снижение всех резистов

    // Физическая комбо-реакция
    SHATTER           // Solidification + Physical Status -> массивный физ. урон
}
