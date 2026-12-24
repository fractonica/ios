plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

/**
 * The C core and the firmware's node for this machine, so that the unit tests of `:kit`, `:node` and `:app` run on it
 * with the very code the phone runs. Written to build/host-native.
 */
val hostNative = tasks.register<Exec>("hostNative") {
    group = "verification"
    description = "Builds libfrkit and libfrnode for this machine (unit tests load them)."
    commandLine("sh", "tools/host-native.sh")
}

subprojects {
    tasks.withType<Test>().configureEach {
        if (project.name in setOf("kit", "node", "instruments", "app", "device")) dependsOn(hostNative)
        systemProperty("java.library.path", rootDir.resolve("build/host-native").path)
        systemProperty("fractonica.devices", rootDir.resolve("../../devices").canonicalPath)
        testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        outputs.upToDateWhen { false }
    }
}
