plugins {
    id("com.android.application") version "9.5.3" apply false
    // Also sets the Kotlin version, overriding the older one built into the
    // Android Gradle plugin. The serialization plugin needs the same version.
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
}
