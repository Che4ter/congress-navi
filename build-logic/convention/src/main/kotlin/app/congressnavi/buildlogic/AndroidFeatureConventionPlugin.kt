package app.congressnavi.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies

/** `congressnavi.android.feature`: a Compose library with what every feature screen needs. */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("congressnavi.android.library")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        dependencies {
            "implementation"(project(":core:data"))
            "implementation"(project(":core:designsystem"))
            "implementation"(project(":core:model"))
            "implementation"(libs.findLibrary("androidx-lifecycle-runtime-compose").get())
            "implementation"(libs.findLibrary("androidx-lifecycle-viewmodel-compose").get())
            "testImplementation"(project(":core:testing"))
            "testImplementation"(libs.findLibrary("kotlinx-coroutines-test").get())
            "testImplementation"(libs.findLibrary("turbine").get())
        }
    }
}
