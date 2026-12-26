import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
plugins {
    kotlin("multiplatform") version "2.5.0"
    id("org.jetbrains.compose") version "1.13.0"
    kotlin("plugin.compose") version "2.5.0"
}
kotlin {
    js { outputModuleName = "spike"; browser { commonWebpackConfig { outputFileName = "spike.js" } }; binaries.executable() }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { outputModuleName = "spike"; browser { commonWebpackConfig { outputFileName = "spike.js" } }; binaries.executable() }
    applyDefaultHierarchyTemplate()
    sourceSets {
        all { languageSettings { optIn("org.jetbrains.skiko.ExperimentalSkikoApi"); optIn("org.jetbrains.skiko.InternalSkikoApi"); optIn("kotlin.js.ExperimentalWasmJsInterop"); optIn("androidx.compose.ui.ExperimentalComposeUiApi") } }
        val webMain by getting {
            dependencies {
                implementation("org.jetbrains.compose.runtime:runtime:1.13.0")
                implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
                implementation("org.jetbrains.compose.ui:ui:1.13.0")
                implementation("org.jetbrains.compose.ui:ui-skiko:1.13.0")
                implementation("org.jetbrains.kotlinx:kotlinx-browser:0.6.1")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            }
        }
    }
}
