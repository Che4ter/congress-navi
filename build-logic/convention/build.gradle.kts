plugins {
    `kotlin-dsl`
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
    compilerOptions { allWarningsAsErrors = true }
}

// compileOnly: the root build puts these plugins on the shared classpath.
dependencies {
    compileOnly(libs.gradlePlugin.android)
    compileOnly(libs.gradlePlugin.kotlin)
    compileOnly(libs.gradlePlugin.roborazzi)
}

gradlePlugin {
    plugins {
        register("androidApp") {
            id = "congressnavi.android.app"
            implementationClass = "app.congressnavi.buildlogic.AndroidAppConventionPlugin"
        }
        register("androidFeature") {
            id = "congressnavi.android.feature"
            implementationClass = "app.congressnavi.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("androidLibrary") {
            id = "congressnavi.android.library"
            implementationClass = "app.congressnavi.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("kmpLibrary") {
            id = "congressnavi.kmp.library"
            implementationClass = "app.congressnavi.buildlogic.KmpLibraryConventionPlugin"
        }
    }
}
