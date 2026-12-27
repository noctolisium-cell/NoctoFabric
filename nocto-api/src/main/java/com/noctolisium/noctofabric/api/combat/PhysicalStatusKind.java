package com.noctolisium.noctofabric.api.combat;

/**
 * Физические статусы ядра (модель Arknights: Endfield).
 */
public enum PhysicalStatusKind {
    VULNERABLE,  // Базовый стак уязвимости (до 4)
    CRUSH,       // Сжигает все стаки Vulnerable ради огромного физ. урона (100/150/200/250%)
    BREACH,      // Сжигает все стаки Vulnerable и повышает входящий физ. урон (11/14/17/20%)
    LIFT,        // Добавляет стак Vulnerable и подбрасывает цель вверх
    KNOCK_DOWN   // Добавляет стак Vulnerable и сбивает цель с ног
}
