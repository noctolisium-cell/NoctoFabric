// Модуль динамического загрузчика DLL апскейлеров (Vulkan 26.4.1 + DX12 Interop)
// и расчёта субпиксельного джиттера Халтона (2, 3) без аллокаций в JVM.

use std::path::PathBuf;

// Биты возможностей, возвращаемые nocto_upscaler_probe_runtimes
pub const CAP_VULKAN_RUNTIME: u32   = 1 << 0; // vulkan-1.dll / libvulkan.so.1
pub const CAP_DX12_INTEROP: u32     = 1 << 1; // d3d12.dll (Windows DX12 Interop)
pub const CAP_NVIDIA_STREAMLINE: u32 = 1 << 2; // sl.interposer.dll
pub const CAP_DLSS_SR: u32          = 1 << 3; // nvngx_dlss.dll
pub const CAP_DLSS_FG: u32          = 1 << 4; // nvngx_dlssg.dll
pub const CAP_FSR_VK: u32           = 1 << 5; // amd_fidelityfx_vk.dll
pub const CAP_FSR_DX12: u32         = 1 << 6; // amd_fidelityfx_dx12.dll
pub const CAP_XESS_SR: u32          = 1 << 7; // libxess.dll
pub const CAP_XESS_FG: u32          = 1 << 8; // libxess_fg.dll

#[repr(C)]
pub struct HaltonJitterOutput {
    pub jitter_px_x: f32,
    pub jitter_px_y: f32,
    pub proj_ndc_x: f32,
    pub proj_ndc_y: f32,
    pub mip_lod_bias: f32,
    pub phase_count: u32,
}

fn halton(mut index: u32, base: u32) -> f32 {
    let mut f = 1.0f32;
    let mut r = 0.0f32;
    let base_f = base as f32;
    while index > 0 {
        f /= base_f;
        r += f * ((index % base) as f32);
        index /= base;
    }
    r
}

/// Расчёт субпиксельного джиттера по последовательности Халтона (2, 3) по спецификации DLSS/FSR/XeSS.
pub fn compute_halton_jitter(
    frame_index: u32,
    render_w: u32,
    render_h: u32,
    display_w: u32,
    display_h: u32,
) -> HaltonJitterOutput {
    let rw = render_w.max(64) as f32;
    let rh = render_h.max(64) as f32;
    let dw = display_w.max(64) as f32;
    let _dh = display_h.max(64) as f32;

    let ratio = (dw / rw).max(1.0);
    let phase_count = ((8.0 * ratio * ratio).ceil() as u32).clamp(8, 64);
    let phase_idx = (frame_index % phase_count) + 1;

    let jx = halton(phase_idx, 2) - 0.5;
    let jy = halton(phase_idx, 3) - 0.5;

    let proj_ndc_x = (2.0 * jx) / rw;
    let proj_ndc_y = (2.0 * jy) / rh;
    let mip_lod_bias = (rw / dw).log2() - 1.0;

    HaltonJitterOutput {
        jitter_px_x: jx,
        jitter_px_y: jy,
        proj_ndc_x,
        proj_ndc_y,
        mip_lod_bias,
        phase_count,
    }
}

#[cfg(target_os = "windows")]
mod win_loader {
    use std::ffi::OsStr;
    use std::os::windows::ffi::OsStrExt;
    use std::path::Path;

    #[link(name = "kernel32")]
    extern "system" {
        fn LoadLibraryW(lp_lib_file_name: *const u16) -> *mut core::ffi::c_void;
        fn FreeLibrary(h_lib_module: *mut core::ffi::c_void) -> i32;
    }

    pub fn try_load_dll(base_dir: Option<&Path>, dll_name: &str) -> bool {
        // Сначала проверяем папку config/noctofabric/upscalers/<dll_name>, затем системный PATH
        if let Some(dir) = base_dir {
            let candidate = dir.join(dll_name);
            if candidate.exists() && probe_wide(candidate.as_os_str()) {
                return true;
            }
        }
        probe_wide(OsStr::new(dll_name))
    }

    fn probe_wide(name: &OsStr) -> bool {
        let mut wide: Vec<u16> = name.encode_wide().collect();
        wide.push(0);
        unsafe {
            let handle = LoadLibraryW(wide.as_ptr());
            if !handle.is_null() {
                FreeLibrary(handle);
                true
            } else {
                false
            }
        }
    }
}

/// Проверяет наличие и реальную загружаемость рантаймов Vulkan, DX12 Interop, DLSS, FSR и XeSS.
pub fn probe_runtimes(search_dir: Option<PathBuf>) -> u32 {
    #[cfg(target_os = "windows")]
    {
        let dir_ref = search_dir.as_deref();
        let mut mask = 0u32;
        if win_loader::try_load_dll(dir_ref, "vulkan-1.dll") { mask |= CAP_VULKAN_RUNTIME; }
        if win_loader::try_load_dll(dir_ref, "d3d12.dll") { mask |= CAP_DX12_INTEROP; }
        if win_loader::try_load_dll(dir_ref, "sl.interposer.dll") { mask |= CAP_NVIDIA_STREAMLINE; }
        if win_loader::try_load_dll(dir_ref, "nvngx_dlss.dll") { mask |= CAP_DLSS_SR; }
        if win_loader::try_load_dll(dir_ref, "nvngx_dlssg.dll") { mask |= CAP_DLSS_FG; }
        if win_loader::try_load_dll(dir_ref, "amd_fidelityfx_vk.dll") { mask |= CAP_FSR_VK; }
        if win_loader::try_load_dll(dir_ref, "amd_fidelityfx_dx12.dll") { mask |= CAP_FSR_DX12; }
        if win_loader::try_load_dll(dir_ref, "libxess.dll") { mask |= CAP_XESS_SR; }
        if win_loader::try_load_dll(dir_ref, "libxess_fg.dll") { mask |= CAP_XESS_FG; }
        mask
    }

    #[cfg(not(target_os = "windows"))]
    {
        let mut mask = 0u32;
        if let Some(dir) = search_dir {
            if dir.join("libamd_fidelityfx_vk.so").exists() || dir.join("libamd_fidelityfx_vk.dylib").exists() {
                mask |= CAP_FSR_VK;
            }
            if dir.join("libnvidia-ngx-dlss.so").exists() {
                mask |= CAP_DLSS_SR;
            }
        }
        // На Linux/macOS считаем Vulkan доступным через системный загрузчик (проверяется Blaze3D)
        mask |= CAP_VULKAN_RUNTIME;
        mask
    }
}
