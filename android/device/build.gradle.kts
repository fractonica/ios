plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.fractonica.device"
    compileSdk = 36
    // Of :native: it strips what goes into the app.
    ndkVersion = "27.2.12479018"
    defaultConfig {
        minSdk = 26
        applicationId = "org.fractonica.device"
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

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(project(":look"))
    testImplementation(libs.junit)
}
