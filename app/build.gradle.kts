plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing material is supplied through environment variables and is
// never stored in this public repository.
val releaseStoreFile = System.getenv("QINGGONG_RELEASE_STORE_FILE")
val releaseStorePassword = System.getenv("QINGGONG_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = System.getenv("QINGGONG_RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("QINGGONG_RELEASE_KEY_PASSWORD")

android {
    namespace = "org.miniworks.qinggong.kt"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "org.miniworks.qinggong.kt"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.2.2"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    flavorDimensions += "edition"
    productFlavors {
        create("shell") {
            dimension = "edition"
            applicationIdSuffix = ".shell"
            resValue("string", "app_name", "轻·zzuli")
        }
    }
    signingConfigs {
        if (
            releaseStoreFile != null && releaseStorePassword != null &&
            releaseKeyAlias != null && releaseKeyPassword != null
        ) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        // Local test package only. Distribution builds use release and a separate signing key.
        create("compact") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // The pinned Gradle distribution includes JUnit and Hamcrest even on offline machines.
    testImplementation(fileTree("${gradle.gradleHomeDir}/lib") {
        include("junit-4.*.jar", "hamcrest-core-*.jar")
    })
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3:1.3.1")
    implementation("androidx.compose.material:material-icons-core")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
}
