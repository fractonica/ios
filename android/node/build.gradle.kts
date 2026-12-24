plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
    // The private hub of the tests, shared with the modules that need one too.
    sourceSets.test { kotlin.srcDir("../testhub/src/kotlin") }
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    api(project(":link"))
    api(libs.coroutines.core)
    testImplementation(libs.junit)
}
