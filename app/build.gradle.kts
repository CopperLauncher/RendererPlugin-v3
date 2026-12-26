import com.launchers_plugin.renderer.buildscript.loadRendererPack
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.launchers_plugin.renderer.dsl")
    alias(libs.plugins.android.application)
    id("com.google.devtools.ksp")
    id("kotlinx-serialization")
}

// Every renderer in <repo>/renderers ends up in this one APK, see README.md
val rendererFiles = rootDir.resolve(".gradle/renderer-files")
val rendererPack = loadRendererPack(rootDir.resolve("renderers"), rendererFiles)

android {
    namespace = "com.launchers_plugin.renderer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.launchers_plugin.renderer"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "3.0"

        // App name
        resValue("string", "app_name", "Renderer Pack")
        // All renderers, for launchers that read the V3 format
        resValue("string", "config_v3", rendererPack.v3ResValue())
        // Only the default renderer, for launchers that read V2 or V1
        resValue("string", "config", rendererPack.v2ResValue())
        manifestPlaceholders.putAll(rendererPack.legacyPlaceholders())
    }

    sourceSets.getByName("main") {
        jniLibs.srcDir(rendererFiles.resolve("jniLibs"))
        assets.srcDir(rendererFiles.resolve("assets"))
    }

    buildFeatures {
        resValues = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            pickFirsts += "**/*.so"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
        }
        configureEach {
            // Package name suffix, change it so your pack can be installed next to others
            applicationIdSuffix = ".pack"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_1_8)
    }
}

dependencies {
    implementation(libs.androidx.annotation)
}
