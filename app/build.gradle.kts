import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// The release workflow sets this to the version tag, such as 0.2.0. Other builds have no version of their own.
val releaseVersion = providers.gradleProperty("releaseVersion").orNull

/** Android only installs an update with a higher number than before: 0.2.0 gives 200, and 1.2.3 gives 10203. */
fun versionCodeOf(version: String): Int {
    val (major, minor, patch) = version.split(".").map { it.toInt() }
    require(minor < 100 && patch < 100) { "The second and third number of version $version must be below 100." }
    return major * 10_000 + minor * 100 + patch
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
        versionCode = releaseVersion?.let(::versionCodeOf) ?: 1
        versionName = releaseVersion ?: "dev"
    }

    androidResources {
        // Drops the libraries' other translations, so the app never mixes in a
        // third language.
        localeFilters += listOf("en", "cs")
    }

    packaging {
        // PDFjet brings 8 MB of fonts, which printing images does not need, and instructions for coding assistants.
        resources.excludes += listOf("com/pdfjet/fonts/**", "llms-java.txt")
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
        // Gradle gives a test worker 512 MB. The tests keep about 300 MB alive; 1 GB leaves room for the full-size
        // images of ComparePages. The JVM fills the heap before it collects, so this is about what a run takes.
        // Converting the test pages does four at a time, and gets more.
        val convertsPages = System.getenv("PAGES_CONVERT") == "yes"
        unitTests.all { it.maxHeapSize = if (convertsPages) "3g" else "1g" }
        // Runs several test classes at a time, each in a worker with that much memory. Half the processors are left for
        // the threads that each worker starts.
        val workers = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        unitTests.all { it.maxParallelForks = if (convertsPages) 1 else workers }
    }

    lint {
        // A warning left in a report goes unread, so every warning fails the build.
        warningsAsErrors = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(project(":coloringpage"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.viewmodel.navigation3)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.core.ktx)
    implementation(libs.pdfjet)
    implementation(libs.zoomable)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":coloringpage")))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
}

// Kotlin is compiled by AGP's built-in Kotlin support, so no Kotlin Android
// plugin is applied and jvmTarget follows compileOptions.targetCompatibility.
