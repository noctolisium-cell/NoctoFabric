plugins {
    `java-library`
    `maven-publish`
}

base {
    archivesName.set("${rootProject.property("archives_base_name")}-api")
}

tasks.named<Jar>("jar") {
    from(rootProject.file("LICENSE")) {
        rename { "${it}_${base.archivesName.get()}" }
    }
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifactId = "nocto-api"
        }
    }
}
