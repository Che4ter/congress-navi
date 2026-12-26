plugins {
    alias(libs.plugins.congressnavi.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:data"))
            api(project(":core:positioning"))
        }
    }
}
