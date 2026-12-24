plugins { alias(libs.plugins.kotlin.jvm) }

kotlin {
    // Whatever JDK runs Gradle, the classes are the same ones: two builds at once do not take them from under each other's tests.
    jvmToolchain(17)
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
    // The private hub of the tests, shared with the modules that need one too.
    sourceSets.test { kotlin.srcDir("../testhub/src/kotlin") }
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

dependencies {
    api(libs.coroutines.core)
    api(libs.okhttp)
    implementation(libs.sqlite.bundled)
    testImplementation(libs.junit)
}
