plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.chester.detox"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chester.detox"
        minSdk = 26
        targetSdk = 35
        versionCode = 110
        versionName = "1.1.0"

        buildConfigField("String", "UPDATE_REPO", "\"Zeki-wq/Chester_Detox\"")
    }

    signingConfigs {
        create("release") {
            val ksFile = rootProject.file("../keystore/chester-detox-release.jks")
            if (ksFile.exists()) {
                storeFile = ksFile
                storePassword = System.getenv("CHESTER_KS_PASS") ?: "chesterdetox2026"
                keyAlias = "chesterdetox"
                keyPassword = System.getenv("CHESTER_KEY_PASS") ?: "chesterdetox2026"
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            val ksFile = rootProject.file("../keystore/chester-detox-release.jks")
            signingConfig = if (ksFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.05.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
