plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.fractonica.instruments"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    lint { warningsAsErrors = false; abortOnError = true; checkDependencies = false }
    testOptions { unitTests.isReturnDefaultValues = true }
    // The private hub of the tests, shared with the modules that need one too.
    sourceSets.getByName("test") { kotlin.srcDir("../testhub/src/kotlin") }
}

kotlin { compilerOptions { allWarningsAsErrors = true } }

dependencies {
    coreLibraryDesugaring(libs.desugar)
    api(project(":link"))
    api(project(":node"))
    api(project(":native"))
    api(libs.coroutines.android)
    api(libs.core.ktx)
    // Its state is read by pages: `mutableStateOf`, nothing drawn.
    api(libs.compose.ui)
    // The person is asked through an activity (`ActivityPermissions`).
    api(libs.activity.compose)
    implementation(libs.zxing)
    // The hub's page as the screen: messages from its main frame only, and a script before it starts.
    implementation(libs.webkit)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.junit)
    testImplementation(libs.junit)
}
