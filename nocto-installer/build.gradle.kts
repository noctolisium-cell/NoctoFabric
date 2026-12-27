plugins {
    java
}

base {
    archivesName.set("${rootProject.property("archives_base_name")}-installer")
}

val noctoApiProjectDir: File = providers.gradleProperty("noctoApiDir")
    .map { file(it) }
    .orElse(rootProject.projectDir.parentFile.resolve("NoctoFabricAPI"))
    .get()

fun readNoctoApiVersion(apiDir: File): String {
    val propsFile = apiDir.resolve("gradle.properties")
    if (propsFile.isFile) {
        propsFile.readLines(Charsets.UTF_8).forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("api_version=")) {
                return trimmed.substringAfter("api_version=").trim()
            }
        }
    }
    return "0.1.0-alpha+26.4.1"
}

fun findLatestJar(libsDir: File, prefix: String): File? {
    if (!libsDir.isDirectory) return null
    return libsDir.listFiles { f ->
        f.isFile &&
            f.name.startsWith(prefix, ignoreCase = true) &&
            f.name.endsWith(".jar", ignoreCase = true) &&
            !f.name.endsWith("-sources.jar", ignoreCase = true) &&
            !f.name.endsWith("-javadoc.jar", ignoreCase = true) &&
            !f.name.endsWith("-dev.jar", ignoreCase = true)
    }?.maxByOrNull { it.lastModified() }
}

val resolvedNoctoApiVersion: String = readNoctoApiVersion(noctoApiProjectDir)

tasks.named<ProcessResources>("processResources") {
    val coreVer = project.version.toString()
    val mcVer = libs.versions.minecraft.get()
    val loaderVer = libs.versions.fabric.loader.get()
    val apiVer = libs.versions.fabric.api.get()
    val noctoApiVer = resolvedNoctoApiVersion

    inputs.property("core_version", coreVer)
    inputs.property("minecraft_version", mcVer)
    inputs.property("fabric_loader_version", loaderVer)
    inputs.property("fabric_api_version", apiVer)
    inputs.property("nocto_api_version", noctoApiVer)

    filesMatching("nocto-installer.properties") {
        expand(
            "core_version" to coreVer,
            "minecraft_version" to mcVer,
            "fabric_loader_version" to loaderVer,
            "fabric_api_version" to apiVer,
            "nocto_api_version" to noctoApiVer
        )
    }
}

evaluationDependsOn(":nocto-core")
evaluationDependsOn(":nocto-loader")
evaluationDependsOn(":nocto-agent")
evaluationDependsOn(":nocto-bootstrap")

val coreJarTask = project(":nocto-core").tasks.named<Jar>("jar")
val loaderJarTask = project(":nocto-loader").tasks.named<Jar>("jar")
val agentJarTask = project(":nocto-agent").tasks.named<Jar>("jar")
val bootstrapJarTask = project(":nocto-bootstrap").tasks.named<Jar>("jar")

tasks.named<Jar>("jar") {
    dependsOn(coreJarTask, loaderJarTask, agentJarTask, bootstrapJarTask)
    outputs.upToDateWhen { false }

    val latestNoctoApiJar = findLatestJar(noctoApiProjectDir.resolve("build/libs"), "NoctoFabricAPI-")
    val latestCompatJar = findLatestJar(noctoApiProjectDir.resolve("nocto-fabric-compat/build/libs"), "NoctoFabricAPI-fabric-compat-")

    manifest {
        attributes(
            "Main-Class" to "com.noctolisium.noctofabric.installer.NoctoInstallerMain",
            "Implementation-Title" to "NoctoFabric Installer",
            "Implementation-Version" to project.version.toString(),
            "Implementation-Vendor" to "Noctolisium Team"
        )
    }

    // Вшиваем самые свежие собранные JAR-ы ядра, загрузчика и NoctoFabricAPI внутрь установщика
    from(coreJarTask.flatMap { it.archiveFile }) {
        into("bundled")
        rename { "nocto-core.jar" }
    }
    from(loaderJarTask.flatMap { it.archiveFile }) {
        into("bundled")
        rename { "nocto-loader.jar" }
    }
    from(agentJarTask.flatMap { it.archiveFile }) {
        into("bundled")
        rename { "nocto-agent.jar" }
    }
    from(bootstrapJarTask.flatMap { it.archiveFile }) {
        into("bundled")
        rename { "nocto-bootstrap.jar" }
    }

    if (latestNoctoApiJar != null) {
        logger.lifecycle("[NoctoInstaller] Embedding latest NoctoFabricAPI: ${latestNoctoApiJar.absolutePath}")
        from(latestNoctoApiJar) {
            into("bundled")
            rename { "nocto-fabric-api.jar" }
        }
    } else {
        logger.warn("[NoctoInstaller] NoctoFabricAPI JAR not found in ${noctoApiProjectDir.resolve("build/libs")}. Run build-api.bat or build-core.bat.")
    }

    if (latestCompatJar != null) {
        logger.lifecycle("[NoctoInstaller] Embedding latest nocto-fabric-compat: ${latestCompatJar.absolutePath}")
        from(latestCompatJar) {
            into("bundled")
            rename { "nocto-fabric-compat.jar" }
        }
    }
}
