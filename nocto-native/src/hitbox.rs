// Быстрый off-heap движок 3D-хитбоксов для AoE-ударов (OBB, конус/сектор, кольцо).
// Вся узкая фаза выполняется за один пакетный FFM-вызов без аллокаций в куче JVM.

pub const SHAPE_OBB: u32  = 0;
pub const SHAPE_CONE: u32 = 1;
pub const SHAPE_RING: u32 = 2;

/// Унифицированный C-ABI запрос 3D-геометрии хитбокса (64 байта, выровнен по 8 байт).
#[repr(C)]
pub struct HitboxQuery {
    pub shape_kind: u32,      // 0 = OBB, 1 = CONE, 2 = RING
    pub _pad: u32,
    pub origin_x: f64,        // Центр OBB / кольца или вершина конуса
    pub origin_y: f64,
    pub origin_z: f64,
    pub param0: f64,          // OBB: half_x       | CONE: dir_x (norm) | RING: inner_radius
    pub param1: f64,          // OBB: half_y       | CONE: dir_z (norm) | RING: outer_radius
    pub param2: f64,          // OBB: half_z       | CONE: max_radius   | RING: min_y_offset
    pub param3: f64,          // OBB: yaw_rad      | CONE: cos_half_ang | RING: max_y_offset
    pub param4: f64,          // OBB: pitch_rad    | CONE: half_height  | RING: unused
}

/// Кандидат на попадание (цилиндр/AABB сущности, 40 байт).
#[repr(C)]
pub struct CandidateEntity {
    pub x: f64,
    pub y: f64,               // Нижняя точка ног сущности
    pub z: f64,
    pub radius: f64,          // Половина ширины (bbWidth * 0.5)
    pub height: f64,          // Высота (bbHeight)
}

pub fn eval_batch(
    query: &HitboxQuery,
    candidates: &[CandidateEntity],
    out_hits: &mut [u8],
) -> i32 {
    let count = candidates.len().min(out_hits.len());
    let mut hit_count: i32 = 0;

    match query.shape_kind {
        SHAPE_OBB => {
            let (sin_y, cos_y) = (-query.param3).sin_cos();
            let (sin_p, cos_p) = (-query.param4).sin_cos();
            let hx = query.param0.max(0.0);
            let hy = query.param1.max(0.0);
            let hz = query.param2.max(0.0);

            for i in 0..count {
                let c = &candidates[i];
                let mid_y = c.y + c.height * 0.5;
                let dx = c.x - query.origin_x;
                let dy = mid_y - query.origin_y;
                let dz = c.z - query.origin_z;

                // Обратный поворот по yaw (вокруг Y)
                let rx1 = dx * cos_y - dz * sin_y;
                let rz1 = dx * sin_y + dz * cos_y;
                // Обратный поворот по pitch (вокруг X)
                let ry2 = dy * cos_p - rz1 * sin_p;
                let rz2 = dy * sin_p + rz1 * cos_p;

                let half_h = c.height * 0.5;
                let hit = rx1.abs() <= (hx + c.radius)
                    && ry2.abs() <= (hy + half_h)
                    && rz2.abs() <= (hz + c.radius);
                out_hits[i] = if hit { hit_count += 1; 1 } else { 0 };
            }
        }
        SHAPE_CONE => {
            let dir_x = query.param0;
            let dir_z = query.param1;
            let max_r = query.param2.max(0.0);
            let cos_half = query.param3.clamp(-1.0, 1.0);
            let half_h = query.param4.max(0.1);

            for i in 0..count {
                let c = &candidates[i];
                let min_y = query.origin_y - half_h;
                let max_y = query.origin_y + half_h;
                if (c.y + c.height) < min_y || c.y > max_y {
                    out_hits[i] = 0;
                    continue;
                }

                let dx = c.x - query.origin_x;
                let dz = c.z - query.origin_z;
                let dist_sq = dx * dx + dz * dz;
                let reach = max_r + c.radius;
                if dist_sq > reach * reach {
                    out_hits[i] = 0;
                    continue;
                }

                // Если цель вплотную к центру удара — засчитываем попадание сразу
                if dist_sq <= c.radius * c.radius + 1e-6 {
                    out_hits[i] = 1;
                    hit_count += 1;
                    continue;
                }

                let dist = dist_sq.sqrt();
                let dot = (dx * dir_x + dz * dir_z) / dist;
                // Учитываем радиус хитбокса цели для честного края сектора
                let angular_pad = (c.radius / dist).min(0.5);
                let hit = (dot + angular_pad) >= cos_half;
                out_hits[i] = if hit { hit_count += 1; 1 } else { 0 };
            }
        }
        SHAPE_RING => {
            let inner_r = query.param0.max(0.0);
            let outer_r = query.param1.max(inner_r);
            let min_y = query.origin_y + query.param2;
            let max_y = query.origin_y + query.param3;

            for i in 0..count {
                let c = &candidates[i];
                if (c.y + c.height) < min_y || c.y > max_y {
                    out_hits[i] = 0;
                    continue;
                }
                let dx = c.x - query.origin_x;
                let dz = c.z - query.origin_z;
                let dist = (dx * dx + dz * dz).sqrt();
                let hit = (dist + c.radius) >= inner_r && (dist - c.radius) <= outer_r;
                out_hits[i] = if hit { hit_count += 1; 1 } else { 0 };
            }
        }
        _ => return -2,
    }

    hit_count
}
