plugins {
    `java-library`
}

dependencies {
    implementation(project(":nocto-patch"))
    implementation(libs.asm)
    implementation(libs.asm.commons)
}

tasks.named<Jar>("jar") {
    dependsOn(":nocto-patch:jar")
    archiveBaseName.set("nocto-agent")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes(
            "Premain-Class" to "com.noctolisium.noctofabric.agent.NoctoAgent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true"
        )
    }
    // Вшиваем ASM внутрь fat-JAR, чтобы -javaagent:nocto-agent.jar работал автономно без classpath
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class")
    }
}
