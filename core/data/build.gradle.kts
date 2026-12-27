plugins {
    alias(libs.plugins.congressnavi.kmp.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:model"))
            api(libs.kotlinx.coroutines.core)
            api(libs.okio)
            implementation(libs.androidx.datastore.preferences)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.okhttp)
        }
        commonTest.dependencies {
            implementation(project(":core:testing"))
        }
        jvmTest.dependencies {
            implementation(libs.okhttp.mockwebserver3)
            implementation(libs.turbine)
        }
    }
}

// Not a test, but it lives next to them because the app does not need it. See SignalReplay.kt.
tasks.register<JavaExec>("replay") {
    description = "Sends a signal log through the positioning of today."
    group = "help"
    val tests = kotlin.jvm().compilations["test"]
    classpath(tests.output.allOutputs, tests.runtimeDependencyFiles)
    mainClass = "app.congressnavi.core.data.SignalReplayKt"
    jvmArgs("-Dstdout.encoding=UTF-8")
}
