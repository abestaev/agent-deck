plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

group = "fr.agentdeck"
version = "0.1.0"

kotlin { jvmToolchain(17) }

application {
    mainClass.set("fr.agentdeck.server.MainKt")
    applicationName = "agentdeck-server"
    applicationDefaultJvmArgs = listOf("-Xmx128m")
}

dependencies {
    implementation("fr.agentdeck:shared:0.1.0")
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.server.auth)
    implementation(libs.logback)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.ktor.server.test.host)
}

tasks.test { useJUnitPlatform() }
tasks.named<JavaExec>("run") { workingDir = rootDir.parentFile }
