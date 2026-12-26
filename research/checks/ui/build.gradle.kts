plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.compose") version "2.5.0"
}
dependencies {
    testImplementation("io.coil-kt.coil3:coil-compose:3.7.0")
    testImplementation("org.jetbrains.compose.foundation:foundation:1.13.0")
    testImplementation("org.jetbrains.compose.ui:ui:1.13.0")
    testImplementation("org.jetbrains.compose.ui:ui-test-junit4:1.13.0")
    testImplementation("org.jetbrains.compose.desktop:desktop-jvm-linux-x64:1.13.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))
}
tasks.test {
    useJUnit()
    systemProperty("java.awt.headless", "true")
    systemProperty("skiko.renderApi", "SOFTWARE")
    testLogging { events("passed", "failed", "standardOut"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT }
    outputs.upToDateWhen { false }
}
