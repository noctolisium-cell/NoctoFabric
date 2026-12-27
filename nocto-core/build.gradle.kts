plugins {
    alias(libs.plugins.fabric.loom)
    `maven-publish`
}

base {
    archivesName.set("${rootProject.property("archives_base_name")}-core")
}

val noctoApiPropsFile = rootProject.file("../NoctoFabricAPI/gradle.properties")
val noctoApiVersion: String = if (noctoApiPropsFile.exists()) {
    Regex("""(?m)^api_version\s*=\s*(.+)$""")
        .find(noctoApiPropsFile.readText(Charsets.UTF_8))
        ?.groupValues?.get(1)?.trim()
        ?: "0.1.4-alpha+26.4.1"
} else {
    "0.1.4-alpha+26.4.1"
}

dependencies {
    minecraft(libs.minecraft)
    implementation(libs.fabric.loader)
    if (!project.hasProperty("skipNoctoApi")) {
        implementation("com.noctolisium.noctofabricapi:noctofabric-api:$noctoApiVersion")
    }

    implementation(project(":nocto-api"))
    include(project(":nocto-api"))
    implementation(project(":nocto-patch"))
    include(project(":nocto-patch"))

    // Встроенный SQLite для одиночки и малых серверов
    implementation(libs.sqlite.jdbc)
    include(libs.sqlite.jdbc)

    // PostgreSQL + HikariCP для Supabase и продакшен-серверов
    implementation(libs.postgresql)
    include(libs.postgresql)
    implementation(libs.hikaricp)
    include(libs.hikaricp)
}

val buildRustNative = tasks.register<Exec>("buildRustNative") {
    group = "build"
    description = "Компилирует nocto-native (Rust FFM) в release-режиме и копирует бинарник в resources/natives"
    workingDir = rootProject.file("nocto-native")
    commandLine("cargo", "build", "--release")

    doLast {
        val osName = System.getProperty("os.name").lowercase()
        val (libName, targetSubdir) = when {
            osName.contains("win") -> "nocto_core.dll" to "windows-x86_64"
            osName.contains("mac") -> "libnocto_core.dylib" to "macos-aarch64"
            else -> "libnocto_core.so" to "linux-x86_64"
        }
        val builtLib = rootProject.file("nocto-native/target/release/$libName")
        if (builtLib.exists()) {
            val destDir = file("src/main/resources/natives/$targetSubdir")
            destDir.mkdirs()
            builtLib.copyTo(destDir.resolve(libName), overwrite = true)
            logger.lifecycle("NoctoNative: скопировано ${builtLib.name} -> ${destDir.absolutePath}")
        }
    }
}

val excludeNatives = providers.gradleProperty("nocto.noNatives")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)

tasks.named<ProcessResources>("processResources") {
    val coreVer = project.version.toString()
    val mcVer = libs.versions.minecraft.get()
    val loaderVer = libs.versions.fabric.loader.get()

    inputs.property("version", coreVer)
    inputs.property("minecraft_version", mcVer)
    inputs.property("loader_version", loaderVer)
    inputs.property("exclude_natives", excludeNatives.get())

    if (excludeNatives.get()) {
        exclude("natives/**")
    }

    filesMatching(listOf("fabric.mod.json", "NoctoFabricMod.json")) {
        expand(
            "version" to coreVer,
            "minecraft_version" to mcVer,
            "loader_version" to loaderVer
        )
    }
}

tasks.named<Jar>("jar") {
    if (excludeNatives.get()) {
        archiveClassifier.set("purejava")
    }
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifactId = "nocto-core"
        }
    }
}
