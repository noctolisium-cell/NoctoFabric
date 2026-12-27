package com.noctolisium.noctofabric.api.combat.formula;

/**
 * Единая точка подмены боевых формул ядра NoctoFabric в 1 строку (Strategy SPI).
 *
 * Примеры:
 *   NoctoCombatFormulas.setDamageFormula(myCustomFormula);
 *   NoctoCombatFormulas.setStaggerFormula(myStaggerFormula);
 *   NoctoCombatFormulas.setReactionTable(myReactionTable);
 *   NoctoCombatFormulas.resetAllDefaults();
 */
public final class NoctoCombatFormulas {
    private static volatile DamageFormula customDamageFormula = null; // null = нативный Rust FFM Endfield
    private static volatile StaggerFormula staggerFormula = StaggerFormula.DEFAULT_ENDFIELD;
    private static volatile ReactionTable reactionTable = ReactionTable.DEFAULT_ENDFIELD;

    private NoctoCombatFormulas() {}

    public static void setDamageFormula(DamageFormula formula) {
        customDamageFormula = formula;
    }

    public static void resetDamageFormulaToRustEndfield() {
        customDamageFormula = null;
    }

    public static DamageFormula customDamageFormula() {
        return customDamageFormula;
    }

    public static void setStaggerFormula(StaggerFormula formula) {
        staggerFormula = formula != null ? formula : StaggerFormula.DEFAULT_ENDFIELD;
    }

    public static StaggerFormula staggerFormula() {
        return staggerFormula;
    }

    public static void setReactionTable(ReactionTable table) {
        reactionTable = table != null ? table : ReactionTable.DEFAULT_ENDFIELD;
    }

    public static ReactionTable reactionTable() {
        return reactionTable;
    }

    public static void resetAllDefaults() {
        customDamageFormula = null;
        staggerFormula = StaggerFormula.DEFAULT_ENDFIELD;
        reactionTable = ReactionTable.DEFAULT_ENDFIELD;
    }
}
