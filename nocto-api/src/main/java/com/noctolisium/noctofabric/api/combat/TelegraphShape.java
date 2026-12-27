package com.noctolisium.noctofabric.api.combat;

/**
 * Форма 3D-телеграфа атаки босса или скилла (синхронизируется с Rust-хитбоксами OBB/Cone/Ring).
 */
public enum TelegraphShape {
    CIRCLE,
    CONE,
    BOX_LINE,
    RING;

    public static TelegraphShape fromOrdinal(int ord) {
        TelegraphShape[] vals = values();
        return (ord >= 0 && ord < vals.length) ? vals[ord] : CIRCLE;
    }
}
