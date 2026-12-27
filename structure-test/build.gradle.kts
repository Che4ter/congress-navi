plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
    compilerOptions.allWarningsAsErrors = true
}

dependencies {
    testImplementation(libs.junit)
}

// The test reads the sources of every module, which Gradle does not see, so it runs each time.
tasks.test {
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("reads the sources of every module") { true }
}
