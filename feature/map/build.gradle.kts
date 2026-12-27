plugins {
    alias(libs.plugins.congressnavi.android.feature)
}

dependencies {
    implementation(project(":core:positioning"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
}
