plugins {
    alias(libs.plugins.congressnavi.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    buildFeatures.buildConfig = true
    defaultConfig {
        val repository = providers.gradleProperty("congressnavi.releases.repository").get()
        buildConfigField("String", "REPOSITORY", "\"$repository\"")
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver3)
    testImplementation(libs.robolectric)
}
