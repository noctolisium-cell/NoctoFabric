use std::env;
use std::fs;
use std::path::{Path, PathBuf};
use std::time::SystemTime;

fn main() {
    let out_dir = PathBuf::from(env::var("OUT_DIR").expect("OUT_DIR is not set"));
    let dest_jar = out_dir.join("installer.jar");

    let manifest_dir = PathBuf::from(env::var("CARGO_MANIFEST_DIR").expect("CARGO_MANIFEST_DIR is not set"));
    if let Some(parent) = manifest_dir.parent() {
        let libs_dir = parent.join("nocto-installer").join("build").join("libs");
        let gradle_props = parent.join("gradle.properties");
        println!("cargo:rerun-if-changed={}", libs_dir.display());
        println!("cargo:rerun-if-changed={}", gradle_props.display());
    }

    println!("cargo:rerun-if-env-changed=NOCTO_INSTALLER_JAR");

    let source_jar = find_installer_jar().unwrap_or_else(|| {
        panic!(
            "NoctoFabric-installer-*.jar not found! Run Gradle build first (build-core.bat) \
             or set NOCTO_INSTALLER_JAR."
        );
    });

    println!("cargo:rerun-if-changed={}", source_jar.display());
    if let Some(name) = source_jar.file_name().and_then(|s| s.to_str()) {
        println!("cargo:rustc-env=NOCTO_EMBEDDED_JAR_NAME={name}");
    }
    println!("cargo:warning=Embedding latest installer JAR: {}", source_jar.display());

    fs::copy(&source_jar, &dest_jar).unwrap_or_else(|e| {
        panic!(
            "Failed to copy {} to {}: {}",
            source_jar.display(),
            dest_jar.display(),
            e
        )
    });
}

fn find_installer_jar() -> Option<PathBuf> {
    if let Ok(explicit) = env::var("NOCTO_INSTALLER_JAR") {
        let p = PathBuf::from(&explicit);
        if p.is_file() {
            return Some(p);
        }
        panic!(
            "NOCTO_INSTALLER_JAR is set to '{}', but that file does not exist! Refusing to fall back to an older JAR.",
            explicit
        );
    }

    let manifest_dir = PathBuf::from(env::var("CARGO_MANIFEST_DIR").ok()?);
    let libs_dir = manifest_dir
        .parent()?
        .join("nocto-installer")
        .join("build")
        .join("libs");

    let mut candidates: Vec<(SystemTime, PathBuf)> = fs::read_dir(&libs_dir)
        .ok()?
        .flatten()
        .map(|e| e.path())
        .filter(|p| is_main_installer_jar(p))
        .map(|p| {
            let mtime = fs::metadata(&p)
                .and_then(|m| m.modified())
                .unwrap_or(SystemTime::UNIX_EPOCH);
            (mtime, p)
        })
        .collect();

    // Берём именно самый свежий собранный JAR по времени модификации
    candidates.sort_by_key(|(mtime, _)| *mtime);
    candidates.pop().map(|(_, p)| p)
}

fn is_main_installer_jar(path: &Path) -> bool {
    if !path.is_file() {
        return false;
    }
    let Some(name) = path.file_name().and_then(|s| s.to_str()) else {
        return false;
    };
    let lower = name.to_ascii_lowercase();
    lower.starts_with("noctofabric-installer-")
        && lower.ends_with(".jar")
        && !lower.ends_with("-sources.jar")
        && !lower.ends_with("-javadoc.jar")
}
