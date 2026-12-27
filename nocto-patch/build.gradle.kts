plugins {
    `java-library`
    `maven-publish`
}

base {
    archivesName.set("nocto-patch")
}

// Чистый Java 25 (java.lang.classfile) — 0 сторонних зависимостей, без ASM и SpongePowered Mixin.
dependencies {
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            artifactId = "nocto-patch"
        }
    }
}
