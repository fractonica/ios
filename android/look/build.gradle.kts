plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.fractonica.look"
    compileSdk = 36
    defaultConfig {
        minSdk = 24

    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    lint { warningsAsErrors = false; abortOnError = true; checkDependencies = false }
    testOptions { unitTests.isReturnDefaultValues = true }

}

kotlin { compilerOptions { allWarningsAsErrors = true } }

dependencies {
    coreLibraryDesugaring(libs.desugar)
    api(project(":instruments"))
    api(libs.compose.foundation)
    api(libs.compose.animation)
    api(libs.compose.ui)
    api(libs.activity.compose)
    api(libs.lifecycle.runtime.compose)
    testImplementation(libs.junit)
}
