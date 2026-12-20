import java.io.File

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.loot.android"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        ndk {
            // libloot is cross-compiled for 64-bit ARM Android only.
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// Chaquopy needs a build-time Python matching the runtime major/minor (3.13).
// The host default may be newer, so allow an explicit interpreter.
val buildPythonPath = System.getenv("LOOT_BUILD_PYTHON")
    ?: "/home/emmaodumodu/.android-builds/python313/bin/python3.13"
        .takeIf { File(it).canExecute() }

chaquopy {
    defaultConfig {
        version = "3.13"
        if (buildPythonPath != null) {
            buildPython(buildPythonPath)
        }
        pip {
            options("--find-links", file("src/main/wheels").absolutePath)
            install("libloot")
        }
    }
}

dependencies {
    implementation(project(":suite"))

    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}