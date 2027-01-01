import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}

// players.json (the repository's root, shared with the server) ships inside the app
tasks.processResources { from(rootDir.resolve("../players.json")) }

tasks.test {
    useJUnitPlatform()
    // the same saved answers the server's tests use (test/fixtures in the repository)
    systemProperty("fixtures", rootDir.resolve("../test/fixtures").absolutePath)
}
