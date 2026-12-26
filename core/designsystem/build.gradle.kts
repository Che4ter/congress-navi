plugins {
    alias(libs.plugins.congressnavi.android.library)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    api(project(":core:model"))
}
