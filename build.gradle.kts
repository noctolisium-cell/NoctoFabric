import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication

val rawCoreVersion = rootProject.property("core_version").toString().trim()
val isBuildTask = gradle.startParameter.taskNames.any { name ->
    val shortName = if (name.contains(':')) name.substringAfterLast(':') else name
    shortName in setOf("build", "jar", "assemble")
}

var currentCoreVersion = rawCoreVersion
if (isBuildTask && !project.hasProperty("noBump")) {
    val match = Regex("""^(\d+)\.(\d+)\.(\d+)(.*)$""").matchEntire(currentCoreVersion)
    if (match != null) {
        var major = match.groupValues[1].toInt()
        var minor = match.groupValues[2].toInt()
        var patch = match.groupValues[3].toInt()
        val suffix = match.groupValues[4]

        when (project.findProperty("bump")?.toString()?.lowercase() ?: "patch") {
            "major" -> {
                major++
                minor = 0
                patch = 0
            }
            "minor" -> {
                minor++
                patch = 0
            }
            else -> {
                patch++
                if (patch >= 10) {
                    patch = 0
                    minor++
                    if (minor >= 10) {
                        minor = 0
                        major++
                    }
                }
            }
        }

        val nextVersion = "$major.$minor.$patch$suffix"
        val propsFile = file("gradle.properties")
        val propsText = propsFile.readText(Charsets.UTF_8)
        val updatedText = propsText.replaceFirst(Regex("(?m)^core_version=.*$"), "core_version=$nextVersion")
        if (updatedText != propsText) {
            propsFile.writeText(updatedText, Charsets.UTF_8)
        }
        currentCoreVersion = nextVersion
        logger.lifecycle("Auto-bumped core_version -> $currentCoreVersion")
    }
}

val noctoMavenDirPath = providers.gradleProperty("noctoMavenDir")
    .orElse(providers.environmentVariable("NOCTO_MAVEN_DIR"))
    .orElse(rootProject.file("../NoctoMaven").absolutePath)

allprojects {
    group = rootProject.property("maven_group").toString()
    version = currentCoreVersion

    repositories {
        mavenLocal()
        maven {
            name = "NoctoFabric"
            url = uri("https://noctolisium-cell.github.io/maven/")
        }
        mavenCentral()
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net/")
        }
    }
}

subprojects {
    plugins.withType<JavaPlugin>().configureEach {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_25
            targetCompatibility = JavaVersion.VERSION_25
            withSourcesJar()
        }

        tasks.withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
            options.release.set(25)
        }
    }

    plugins.withId("maven-publish") {
        extensions.configure<PublishingExtension> {
            repositories {
                maven {
                    name = "noctoPages"
                    url = uri(rootProject.file(noctoMavenDirPath.get()))
                }
            }
            publications.withType<MavenPublication>().configureEach {
                pom {
                    name.set(project.name)
                    description.set("NoctoFabric modular Minecraft 26.4.1 core & loader (${project.name})")
                    url.set("https://github.com/noctolisium-cell/NoctoFabric")
                    licenses {
                        license {
                            name.set("MIT License")
                        }
                    }
                    developers {
                        developer {
                            id.set("noctolisium")
                            name.set("Noctolisium Team")
                            email.set("noctolisium@gmail.com")
                        }
                    }
                }
            }
        }
    }
}

val cleanOldJars = tasks.register("cleanOldJars") {
    group = "cleanup"
    description = "Оставляет только 3 последние версии JAR в build/libs всех подпроектов"
    doLast {
        subprojects.forEach { sub ->
            val libsDir = sub.layout.buildDirectory.dir("libs").get().asFile
            if (!libsDir.isDirectory) return@forEach
            val jars = libsDir.listFiles { f -> f.isFile && f.name.endsWith(".jar", ignoreCase = true) }
                ?: return@forEach
            jars.groupBy { f ->
                val n = f.name.lowercase()
                when {
                    n.endsWith("-sources.jar") -> "-sources.jar"
                    n.endsWith("-javadoc.jar") -> "-javadoc.jar"
                    n.endsWith("-purejava.jar") -> "-purejava.jar"
                    else -> ".jar"
                }
            }.values.forEach { group ->
                group.sortedWith(
                    compareByDescending<File> { it.lastModified() }
                        .thenByDescending { it.name }
                ).drop(3).forEach { oldJar ->
                    if (oldJar.delete()) {
                        logger.lifecycle("[Cleanup] Removed old JAR: ${sub.name}/build/libs/${oldJar.name}")
                    }
                }
            }
        }
    }
}

subprojects {
    tasks.matching { it.name == "build" || it.name == "jar" }.configureEach {
        finalizedBy(cleanOldJars)
    }
}
