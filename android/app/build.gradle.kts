plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.fractonica.clock"
    compileSdk = 36
    // Of :native: it strips what goes into the app.
    ndkVersion = "27.2.12479018"
    defaultConfig {
        minSdk = 24
        applicationId = "org.fractonica.clock"
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    lint { warningsAsErrors = false; abortOnError = true; checkDependencies = false }
    testOptions { unitTests.isReturnDefaultValues = true }
    // The private hub of the tests, shared with the modules that need one too.
    sourceSets.getByName("test") { kotlin.srcDir("../testhub/src/kotlin") }
    buildTypes {
        release {
            isMinifyEnabled = false
            // The owner's own phones: signed with the debug key until there is a store to publish in.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        // Libraries bring this one, :native does not build it: with a part of the libraries the app would start and fail.
        jniLibs.excludes += "lib/x86/**"
    }
}

kotlin { compilerOptions { allWarningsAsErrors = true } }

// The unit tests keep a journal on this machine: with the SQLite built for it, not for a phone.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        val sqlite = libs.sqlite.bundled.get()
        substitute(module("${sqlite.module}-android")).using(module("${sqlite.module}-jvm:${sqlite.version}"))
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(project(":kit"))
    implementation(project(":look"))
    implementation(libs.lifecycle.process)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.junit)
}
