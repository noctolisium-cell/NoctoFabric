//! Пространственный off-heap движок зон огромной карты (AABB / сфера / цилиндр).
//! Выполняет пакетный поиск всех зон, содержащих точку (px, py, pz), с сортировкой по приоритету
//! без единой аллокации в куче JVM.

#[allow(dead_code)]
pub const ZONE_SHAPE_AABB: u32 = 0;
pub const ZONE_SHAPE_SPHERE: u32 = 1;
pub const ZONE_SHAPE_CYLINDER: u32 = 2;

#[repr(C)]
#[derive(Clone, Copy)]
pub struct NativeZoneBox {
    pub min_x: f64,
    pub min_y: f64,
    pub min_z: f64,
    pub max_x: f64,
    pub max_y: f64,
    pub max_z: f64,
    pub shape: u32,
    pub priority: i32,
    pub flags_mask: u32,
    pub zone_index: u32,
}

#[inline]
fn contains_point(z: &NativeZoneBox, px: f64, py: f64, pz: f64) -> bool {
    match z.shape {
        ZONE_SHAPE_SPHERE => {
            let dx = px - z.min_x;
            let dy = py - z.min_y;
            let dz = pz - z.min_z;
            let r = z.max_x.max(0.0);
            (dx * dx + dy * dy + dz * dz) <= (r * r)
        }
        ZONE_SHAPE_CYLINDER => {
            if py < z.min_y || py > z.max_y {
                return false;
            }
            let dx = px - z.min_x;
            let dz = pz - z.min_z;
            let r = z.max_x.max(0.0);
            (dx * dx + dz * dz) <= (r * r)
        }
        _ => {
            px >= z.min_x
                && px <= z.max_x
                && py >= z.min_y
                && py <= z.max_y
                && pz >= z.min_z
                && pz <= z.max_z
        }
    }
}

/// Находит все зоны, содержащие точку (px, py, pz), сортирует их по убыванию priority
/// и записывает индексы `zone_index` в `out_indices`. Возвращает число найденных зон.
pub fn query_point(
    px: f64,
    py: f64,
    pz: f64,
    zones: &[NativeZoneBox],
    out_indices: &mut [u32],
) -> i32 {
    if zones.is_empty() || out_indices.is_empty() {
        return 0;
    }

    // Небольшой стековый буфер для сортировки по приоритету (обычно точка входит в 1..16 зон)
    let cap = out_indices.len().min(64);
    let mut matched: [(i32, u32); 64] = [(0, 0); 64];
    let mut count: usize = 0;

    for z in zones {
        if contains_point(z, px, py, pz) {
            if count < cap {
                matched[count] = (z.priority, z.zone_index);
                count += 1;
            } else {
                // Заменяем элемент с минимальным приоритетом, если новая зона приоритетнее
                let mut min_pos = 0;
                for i in 1..count {
                    if matched[i].0 < matched[min_pos].0 {
                        min_pos = i;
                    }
                }
                if z.priority > matched[min_pos].0 {
                    matched[min_pos] = (z.priority, z.zone_index);
                }
            }
        }
    }

    // Сортировка вставками по убыванию priority (идеальна для N <= 64)
    for i in 1..count {
        let key = matched[i];
        let mut j = i;
        while j > 0 && matched[j - 1].0 < key.0 {
            matched[j] = matched[j - 1];
            j -= 1;
        }
        matched[j] = key;
    }

    for i in 0..count {
        out_indices[i] = matched[i].1;
    }
    count as i32
}
