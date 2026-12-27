plugins {
    `java-library`
    `maven-publish`
}

base {
    archivesName.set("${rootProject.property("archives_base_name")}-loader")
}

dependencies {
    api(libs.asm)
    api(libs.asm.commons)
    api(libs.asm.tree)
    api(libs.asm.util)
    api(libs.gson)
    api(libs.slf4j.api)
}

tasks.named<Jar>("jar") {
    manifest {
        attributes(
            "Main-Class" to "com.noctolisium.noctoloader.NoctoClientMain",
            "Implementation-Title" to "NoctoLoader",
            "Implementation-Version" to project.version.toString(),
            "Implementation-Vendor" to "Noctolisium Team"
        )
    }
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifactId = "nocto-loader"
        }
    }
}
