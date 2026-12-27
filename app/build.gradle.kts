plugins {
    alias(libs.plugins.congressnavi.android.app)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.congressnavi"
    defaultConfig.applicationId = "app.congressnavi"

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "de", "es", "fr", "it", "nl", "pl", "ro", "ru", "uk")
    }
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:model"))
    implementation(project(":core:positioning"))
    implementation(project(":core:update"))
    implementation(project(":feature:map"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:update"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.ui)
    testImplementation(project(":core:testing"))
}
