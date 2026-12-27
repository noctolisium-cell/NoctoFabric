#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use std::env;
use std::fs;
use std::path::{Path, PathBuf};
use std::process::{Command, ExitCode};

static EMBEDDED_JAR: &[u8] = include_bytes!(concat!(env!("OUT_DIR"), "/installer.jar"));

fn main() -> ExitCode {
    let args: Vec<String> = env::args().skip(1).collect();
    let is_cli = !args.is_empty();
    let exe_name = if is_cli { "java.exe" } else { "javaw.exe" };

    let Some(java_exe) = find_java_executable(exe_name) else {
        show_error(
            "NoctoFabric Installer — Java 25 не найдена",
            "Для запуска установщика NoctoFabric требуется Java 25 (Temurin / Adoptium / Zulu).\n\n\
             Установите JDK/JRE 25 или сначала запустите Minecraft 26.4.1 в Modrinth App / Minecraft Launcher, \
             чтобы лаунчер сам скачал Java 25, а затем запустите NoctoFabric-installer.exe снова.",
        );
        return ExitCode::from(1);
    };

    let jar_path = match extract_temp_jar() {
        Ok(p) => p,
        Err(e) => {
            show_error(
                "NoctoFabric Installer — Ошибка распаковки",
                &format!("Не удалось подготовить временный файл установщика:\n{e}"),
            );
            return ExitCode::from(1);
        }
    };

    let mut cmd = Command::new(&java_exe);
    cmd.arg("-jar").arg(&jar_path);
    for arg in &args {
        cmd.arg(arg);
    }

    let status = match cmd.status() {
        Ok(s) => s,
        Err(e) => {
            let _ = fs::remove_file(&jar_path);
            show_error(
                "NoctoFabric Installer — Ошибка запуска Java",
                &format!(
                    "Не удалось запустить {}:\n{e}\n\nПроверьте, что установлена Java 25.",
                    java_exe.display()
                ),
            );
            return ExitCode::from(1);
        }
    };

    let _ = fs::remove_file(&jar_path);

    if status.success() {
        ExitCode::SUCCESS
    } else {
        ExitCode::from(status.code().unwrap_or(1) as u8)
    }
}

fn extract_temp_jar() -> std::io::Result<PathBuf> {
    let dir = env::temp_dir().join("NoctoFabricInstaller");
    fs::create_dir_all(&dir)?;
    let pid = std::process::id();
    let jar_path = dir.join(format!("noctofabric-installer-{pid}.jar"));
    fs::write(&jar_path, EMBEDDED_JAR)?;
    Ok(jar_path)
}

fn find_java_executable(exe_name: &str) -> Option<PathBuf> {
    // 1. JAVA_HOME с Java 25
    if let Ok(java_home) = env::var("JAVA_HOME") {
        let p = PathBuf::from(&java_home).join("bin").join(exe_name);
        if p.is_file() && java_home.contains("25") {
            return Some(p);
        }
    }

    // 2. Папки с JDK 25 и встроенные рантаймы Modrinth App / Minecraft Launcher
    let mut search_roots: Vec<PathBuf> = Vec::new();
    if let Ok(profile) = env::var("USERPROFILE") {
        search_roots.push(PathBuf::from(&profile).join(".jdks"));
    }
    if let Ok(appdata) = env::var("APPDATA") {
        search_roots.push(PathBuf::from(&appdata).join("ModrinthApp").join("meta").join("java_versions"));
    }
    if let Ok(local) = env::var("LOCALAPPDATA") {
        search_roots.push(
            PathBuf::from(&local)
                .join("Packages")
                .join("Microsoft.4297127D64EC6_8wekyb3d8bbwe")
                .join("LocalCache")
                .join("Local")
                .join("runtime"),
        );
    }

    for static_root in [
        r"C:\Program Files\Eclipse Adoptium",
        r"C:\Program Files\Java",
        r"C:\Program Files\Microsoft",
        r"C:\Program Files\Zulu",
        r"C:\Program Files\BellSoft",
        r"C:\Program Files\Amazon Corretto",
        r"C:\Program Files\JetBrains",
        r"C:\Program Files\Semeru",
        r"C:\Program Files (x86)\Minecraft Launcher\runtime",
        r"D:\Java",
        r"D:\jdks",
    ] {
        search_roots.push(PathBuf::from(static_root));
    }

    // Сначала ищем именно Java 25
    for root in &search_roots {
        if let Some(found) = scan_for_java(root, exe_name, true, 0) {
            return Some(found);
        }
    }

    // 3. Любой JAVA_HOME
    if let Ok(java_home) = env::var("JAVA_HOME") {
        let p = PathBuf::from(java_home).join("bin").join(exe_name);
        if p.is_file() {
            return Some(p);
        }
    }

    // 4. Поиск в PATH
    if let Ok(path_var) = env::var("PATH") {
        for entry in env::split_paths(&path_var) {
            let candidate = entry.join(exe_name);
            if candidate.is_file() {
                return Some(candidate);
            }
        }
    }

    // 5. Fallback: любой установленный рантайм в найденных папках
    for root in &search_roots {
        if let Some(found) = scan_for_java(root, exe_name, false, 0) {
            return Some(found);
        }
    }

    None
}

fn scan_for_java(dir: &Path, exe_name: &str, require_25: bool, depth: u8) -> Option<PathBuf> {
    if depth > 3 || !dir.is_dir() {
        return None;
    }

    let entries = fs::read_dir(dir).ok()?;
    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_dir() {
            continue;
        }
        let name = path
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("")
            .to_ascii_lowercase();

        let direct = path.join("bin").join(exe_name);
        if direct.is_file() && (!require_25 || name.contains("25")) {
            return Some(direct);
        }

        if let Some(nested) = scan_for_java(&path, exe_name, require_25 && !name.contains("25"), depth + 1) {
            return Some(nested);
        }
    }
    None
}

#[cfg(windows)]
fn show_error(title: &str, message: &str) {
    use std::ffi::OsStr;
    use std::os::windows::ffi::OsStrExt;

    #[link(name = "user32")]
    extern "system" {
        fn MessageBoxW(
            hwnd: *mut std::ffi::c_void,
            lp_text: *const u16,
            lp_caption: *const u16,
            u_type: u32,
        ) -> i32;
    }

    let text_w: Vec<u16> = OsStr::new(message).encode_wide().chain(Some(0)).collect();
    let title_w: Vec<u16> = OsStr::new(title).encode_wide().chain(Some(0)).collect();
    const MB_OK: u32 = 0x0000_0000;
    const MB_ICONERROR: u32 = 0x0000_0010;
    unsafe {
        MessageBoxW(std::ptr::null_mut(), text_w.as_ptr(), title_w.as_ptr(), MB_OK | MB_ICONERROR);
    }
}

#[cfg(not(windows))]
fn show_error(title: &str, message: &str) {
    eprintln!("{title}: {message}");
}
