import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Plain Kotlin without Android, so that the conversion can be used elsewhere too.
plugins {
    alias(libs.plugins.kotlin.jvm)
    // The code that compares two pages, for the tests here and for ComparePages in the app.
    `java-test-fixtures`
}

kotlin {
    // Everything public is part of what the app can use, so it has to say so.
    explicitApi()
    compilerOptions {
        // The oldest Android that the app supports has the functions of Java 17. Lint checks only the app, not this
        // module, so the compiler has to refuse newer ones here. They would crash on a phone.
        jvmTarget = JvmTarget.JVM_17
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

dependencies {
    testImplementation(libs.junit)
}
