import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "io.github.rastislavpapp.paperrescue"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.rastislavpapp.paperrescue"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    androidResources {
        // Drops the libraries' other translations, so the app never mixes in a
        // third language.
        localeFilters += listOf("en", "cs")
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeType = "PKCS12"
            }
        }
    }

    buildFeatures {
        compose = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")

            // AGP stamps the current git commit into the APK by default. F-Droid
            // builds from a shallow checkout of the release tag, so that stamp
            // would differ from ours and the build would not be reproducible.
            vcsInfo { include = false }

            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    testOptions {
        // Lets Robolectric read the app's strings and manifest.
        unitTests.isIncludeAndroidResources = true
        // robolectric.properties lists the Android versions to test on. -PnewestAndroidOnly keeps just the newest.
        if (providers.gradleProperty("newestAndroidOnly").isPresent) {
            unitTests.all { it.systemProperty("robolectric.enabledSdks", "37") }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    // FileProvider, for sharing an image with another app.
    implementation("androidx.core:core-ktx:1.20.0")
    // PrintHelper, for sending an image to the Android print dialog.
    implementation("androidx.print:print:1.1.0")
    // Reads and writes the list of collections.
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    testImplementation("junit:junit:4.13.2")
    // Runs Android code on the computer, so the tests need no phone or emulator.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
}

// Kotlin is compiled by AGP's built-in Kotlin support, so no Kotlin Android
// plugin is applied and jvmTarget follows compileOptions.targetCompatibility.
