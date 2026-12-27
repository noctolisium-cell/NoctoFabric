// Copyright © 2026 Noctolisium Team.
// Нативное off-heap ядро NoctoFabric на Rust (подключается из Java 25 через FFM API).
// Все вычисления урона, RNG гачи и кэши статов живут вне кучи JVM без нагрузки на GC.

use std::sync::atomic::{AtomicU64, Ordering};

mod hitbox;
mod upscaler;
mod zone;

static TOTAL_DAMAGE_CALCS: AtomicU64 = AtomicU64::new(0);
static TOTAL_GACHA_ROLLS: AtomicU64 = AtomicU64::new(0);

/// C-ABI структура входных данных для расчёта одного компонента урона (без аллокаций в куче).
#[repr(C)]
pub struct DamageInput {
    pub raw_amount: f64,
    pub damage_type_id: u32,     // 0=Physical, 10=Heat, 11=Electric, 12=Cryo, 13=Nature, 20=Aether, 99=TrueDamage
    pub defense: f64,            // Защита цели под этот тип урона
    pub resistance_pct: f64,     // Сопротивление (0.0 .. 0.90, может быть отрицательным при shred)
    pub armor_pen_pct: f64,      // Процентное пробитие защиты (0.0 .. 1.0)
    pub flat_pen: f64,           // Плоское пробитие защиты
    pub crit_chance: f64,        // 0.0 .. 1.0
    pub crit_multiplier: f64,    // Например, 1.5 или 2.0
    pub shield_amount: f64,      // Текущий щит цели
}

/// C-ABI результат расчёта урона.
#[repr(C)]
pub struct DamageOutput {
    pub final_hp_damage: f64,
    pub shield_absorbed: f64,
    pub remaining_shield: f64,
    pub was_crit: u8,
}

/// C-ABI результат одной крутки гачи.
#[repr(C)]
pub struct GachaRollOutput {
    pub rarity: u8,              // 3, 4 или 5 звёзд
    pub won_featured: u8,        // 1 = ивентовый 5★, 0 = стандартный (проигрыш 50/50)
    pub new_pity_5: u32,
    pub new_pity_4: u32,
    pub new_guaranteed_5: u8,
}

/// Возвращает упакованную версию нативного ядра (major * 10000 + minor * 100 + patch).
#[no_mangle]
pub extern "C" fn nocto_native_version() -> u32 {
    200 // 0.2.0
}

/// Криптостойкое случайное число u64 из системного CSPRNG (замена java.util.Random для гачи и критов).
#[no_mangle]
pub extern "C" fn nocto_csprng_u64() -> u64 {
    let mut buf = [0u8; 8];
    if getrandom::getrandom(&mut buf).is_ok() {
        u64::from_le_bytes(buf)
    } else {
        // Fallback на случай редкой системной ошибки
        0x9E37_79B9_7F4A_7C15
    }
}

/// Криптостойкий f64 в диапазоне [0.0, 1.0).
#[no_mangle]
pub extern "C" fn nocto_csprng_f64() -> f64 {
    let bits = nocto_csprng_u64() >> 11;
    (bits as f64) * (1.0 / ((1u64 << 53) as f64))
}

/// Ядровый расчёт урона NoctoDamagePipeline (выполняется полностью на стеке в Rust, 0 байт мусора в JVM).
#[no_mangle]
pub unsafe extern "C" fn nocto_compute_damage(
    input: *const DamageInput,
    output: *mut DamageOutput,
) -> i32 {
    if input.is_null() || output.is_null() {
        return -1;
    }

    let inp = &*input;
    TOTAL_DAMAGE_CALCS.fetch_add(1, Ordering::Relaxed);

    let mut dmg = inp.raw_amount.max(0.0);

    // 1. Крит (True Damage по умолчанию не критует, остальные — по crit_chance)
    let mut was_crit: u8 = 0;
    if inp.damage_type_id != 99 && inp.crit_chance > 0.0 {
        if nocto_csprng_f64() < inp.crit_chance.clamp(0.0, 1.0) {
            dmg *= inp.crit_multiplier.max(1.0);
            was_crit = 1;
        }
    }

    // 2. Защита и сопротивления (True Damage id=99 игнорирует защиту и резисты)
    if inp.damage_type_id != 99 {
        let effective_def = (inp.defense * (1.0 - inp.armor_pen_pct.clamp(0.0, 1.0)) - inp.flat_pen).max(0.0);
        // Плавная гиперболическая кривая защиты без ванильных "капов"
        let def_multiplier = 100.0 / (100.0 + effective_def);
        let res = inp.resistance_pct.clamp(-1.0, 0.90);
        let res_multiplier = if res < 0.0 {
            1.0 - (res * 0.5)
        } else {
            1.0 - res
        };
        dmg *= def_multiplier * res_multiplier;
    }

    // 3. Поглощение щитом
    let shield = inp.shield_amount.max(0.0);
    let absorbed = dmg.min(shield);
    let hp_damage = (dmg - absorbed).max(0.0);
    let remaining_shield = (shield - absorbed).max(0.0);

    *output = DamageOutput {
        final_hp_damage: hp_damage,
        shield_absorbed: absorbed,
        remaining_shield,
        was_crit,
    };

    0
}

/// Серверная крутка гачи с Soft/Hard Pity и правилом 50/50 на базе CSPRNG.
#[no_mangle]
pub unsafe extern "C" fn nocto_gacha_roll(
    pity_5: u32,
    pity_4: u32,
    guaranteed_5: u8,
    base_rate_5: f64,
    soft_pity_start: u32,
    hard_pity: u32,
    output: *mut GachaRollOutput,
) -> i32 {
    if output.is_null() {
        return -1;
    }

    TOTAL_GACHA_ROLLS.fetch_add(1, Ordering::Relaxed);

    let next_pity_5 = pity_5 + 1;
    let next_pity_4 = pity_4 + 1;

    // Расчёт актуального шанса 5★ с учётом Soft Pity и Hard Pity
    let rate_5 = if next_pity_5 >= hard_pity {
        1.0
    } else if next_pity_5 >= soft_pity_start {
        let steps = (next_pity_5 - soft_pity_start + 1) as f64;
        (base_rate_5 + steps * 0.06).min(1.0)
    } else {
        base_rate_5.clamp(0.0, 1.0)
    };

    let roll = nocto_csprng_f64();

    if roll < rate_5 {
        let won_featured = if guaranteed_5 != 0 {
            1
        } else if nocto_csprng_f64() < 0.5 {
            1
        } else {
            0
        };

        *output = GachaRollOutput {
            rarity: 5,
            won_featured,
            new_pity_5: 0,
            new_pity_4: next_pity_4,
            new_guaranteed_5: if won_featured == 1 { 0 } else { 1 },
        };
        return 0;
    }

    // 4★ гарант каждые 10 круток
    let rate_4 = if next_pity_4 >= 10 { 1.0 } else { 0.051 };
    if roll < (rate_5 + rate_4).min(1.0) {
        *output = GachaRollOutput {
            rarity: 4,
            won_featured: 1,
            new_pity_5: next_pity_5,
            new_pity_4: 0,
            new_guaranteed_5: guaranteed_5,
        };
        return 0;
    }

    *output = GachaRollOutput {
        rarity: 3,
        won_featured: 0,
        new_pity_5: next_pity_5,
        new_pity_4: next_pity_4,
        new_guaranteed_5: guaranteed_5,
    };
    0
}

#[no_mangle]
pub extern "C" fn nocto_stats_damage_calcs() -> u64 {
    TOTAL_DAMAGE_CALCS.load(Ordering::Relaxed)
}

#[no_mangle]
pub extern "C" fn nocto_stats_gacha_rolls() -> u64 {
    TOTAL_GACHA_ROLLS.load(Ordering::Relaxed)
}

/// Проверяет доступные рантаймы Vulkan / DX12 Interop / DLSS / FSR / XeSS (DLL в папке dir_utf8 или системном PATH).
#[no_mangle]
pub unsafe extern "C" fn nocto_upscaler_probe_runtimes(
    dir_utf8: *const u8,
    dir_len: u32,
) -> u32 {
    let search_dir = if !dir_utf8.is_null() && dir_len > 0 {
        let slice = std::slice::from_raw_parts(dir_utf8, dir_len as usize);
        std::str::from_utf8(slice).ok().map(std::path::PathBuf::from)
    } else {
        None
    };
    upscaler::probe_runtimes(search_dir)
}

/// Вычисляет субпиксельный джиттер Халтона (2, 3) и mip LOD bias на стеке без аллокаций JVM.
#[no_mangle]
pub unsafe extern "C" fn nocto_upscaler_halton_jitter(
    frame_index: u32,
    render_w: u32,
    render_h: u32,
    display_w: u32,
    display_h: u32,
    output: *mut upscaler::HaltonJitterOutput,
) -> i32 {
    if output.is_null() {
        return -1;
    }
    *output = upscaler::compute_halton_jitter(frame_index, render_w, render_h, display_w, display_h);
    0
}

/// Пакетная проверка 3D-хитбоксов (OBB / конус / кольцо) за один FFM-вызов. Возвращает число попаданий (>= 0).
#[no_mangle]
pub unsafe extern "C" fn nocto_hitbox_query_batch(
    query: *const hitbox::HitboxQuery,
    candidates: *const hitbox::CandidateEntity,
    count: u32,
    out_hits: *mut u8,
) -> i32 {
    if query.is_null() || candidates.is_null() || out_hits.is_null() {
        return -1;
    }
    if count == 0 {
        return 0;
    }
    let cand_slice = std::slice::from_raw_parts(candidates, count as usize);
    let hits_slice = std::slice::from_raw_parts_mut(out_hits, count as usize);
    hitbox::eval_batch(&*query, cand_slice, hits_slice)
}

/// Пространственный поиск всех зон, содержащих точку (px, py, pz), отсортированных по priority.
#[no_mangle]
pub unsafe extern "C" fn nocto_zone_query_point(
    px: f64,
    py: f64,
    pz: f64,
    zones: *const zone::NativeZoneBox,
    zone_count: u32,
    out_indices: *mut u32,
    max_out: u32,
) -> i32 {
    if zones.is_null() || out_indices.is_null() || zone_count == 0 || max_out == 0 {
        return 0;
    }
    let zone_slice = std::slice::from_raw_parts(zones, zone_count as usize);
    let out_slice = std::slice::from_raw_parts_mut(out_indices, max_out as usize);
    zone::query_point(px, py, pz, zone_slice, out_slice)
}
