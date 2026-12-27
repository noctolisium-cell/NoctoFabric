pluginManagement {
    repositories {
        maven {
            name = "Fabric"
            url = uri("https://maven.fabricmc.net/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "NoctoFabric"

include(
    "nocto-patch",
    "nocto-loader",
    "nocto-agent",
    "nocto-api",
    "nocto-core",
    "nocto-bootstrap",
    "nocto-installer"
)
