plugins {
    java
}

tasks.named<Jar>("jar") {
    archiveBaseName.set("nocto-bootstrap")
    manifest {
        attributes(
            "Main-Class" to "com.noctolisium.noctofabric.bootstrap.NoctoServerBootstrap"
        )
    }
}
