import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.modloader.tools"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.modloader.tools"
        minSdk = 26
        // X-Tools runs box64/wine from the app's data directory. Android blocks
        // executing files there for apps targeting API 29+, so the app targets
        // 28, matching Winlator/Alliance. The rest of the tools do not need the
        // newer target behaviour.
        targetSdk = 28
        versionCode = 10
        versionName = "0.1.9"
        ndk {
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

    // X-Tools (:tools:xtools) builds the Winlator engine from source, so the app
    // needs the same NDK and must keep the engine's native libraries extracted.
    ndkVersion = "24.0.8215888"

    // X-Tools requires targetSdk 28 (exec from app data), which the Play-only
    // ExpiredTargetSdkVersion lint check blocks. This build is side-loaded.
    lint {
        checkReleaseBuilds = false
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val keystoreProperties = rootProject.file("keystore.properties")
            if (keystoreProperties.isFile) {
                signingConfig = signingConfigs.create("release") {
                    val props = Properties().apply {
                        keystoreProperties.inputStream().use { load(it) }
                    }
                    storeFile = rootProject.file(props.getProperty("storeFile"))
                    storePassword = props.getProperty("storePassword")
                    keyAlias = props.getProperty("keyAlias")
                    keyPassword = props.getProperty("keyPassword")
                }
            }
        }
    }
}

dependencies {
    implementation(project(":suite"))
    implementation(project(":tools:body"))
    implementation(project(":tools:loot"))
    implementation(project(":tools:resaver"))
    implementation(project(":tools:xtools"))

    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
}
