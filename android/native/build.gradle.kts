// libfrkit.so (the C core, ../../core) and libfrnode.so (the firmware's node, ../../devices), with their JNI glue.
plugins { alias(libs.plugins.android.library) }

/** The processors built for: every phone of the last years, and an old one. `-Pabi=arm64-v8a` builds one, faster. */
val abis = (findProperty("abi") as String?)?.split(",") ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64")

android {
    namespace = "org.fractonica.natives"
    compileSdk = 36
    ndkVersion = "27.2.12479018"
    defaultConfig {
        minSdk = 26
        ndk { abiFilters += abis }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static") } }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
}
