import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "org.tommytube.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "org.tommytube.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        // the commit it was built from (-dirty: with changes not committed) and when; shown at the foot of Library
        versionName = providers.exec { commandLine("git", "describe", "--always", "--dirty") }.standardOutput.asText.get().trim() +
            " · " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    }
    buildTypes {
        release {
            // signed with the debug key until the app has a name and a key of its own
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}

// The catalogue that ships in the app (assets/catalog.ndjson.gz, not in git): fetched from where the server
// publishes it (catalog.js), only when it isn't the one already here, and checked against its SHA-256.
// Out of reach of the server, the file already here is used; with none, the build stops.
val fetchCatalog by tasks.registering {
    val base = "https://tommytube.duckdns.org:8443/catalog"
    val file = layout.projectDirectory.file("src/main/assets/catalog.ndjson.gz").asFile
    outputs.upToDateWhen { false } // the server decides whether there is something new
    doLast {
        fun sha(f: File) = MessageDigest.getInstance("SHA-256").let { d ->
            f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
            d.digest().joinToString("") { "%02x".format(it) }
        }
        fun open(url: String) = (URI(url).toURL().openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 60000 }
        try {
            val want = Regex("\"sha256\":\"([0-9a-f]{64})\"").find(open("$base/catalog.json").inputStream.bufferedReader().readText())?.groupValues?.get(1)
                ?: error("catalog.json names no sum")
            if (file.exists() && sha(file) == want) { logger.lifecycle("catalog: up to date"); return@doLast }
            val tmp = File(file.path + ".tmp")
            file.parentFile.mkdirs()
            open("$base/catalog.ndjson.gz").inputStream.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            if (sha(tmp) != want) { tmp.delete(); error("the fetched catalogue isn't the one announced") }
            file.delete(); tmp.renameTo(file)
            logger.lifecycle("catalog: fetched, ${file.length() / 1024} KB")
        } catch (e: Exception) {
            if (!file.exists()) throw GradleException("No catalogue to ship: ${e.message}. Put catalog.ndjson.gz in ${file.parent}.")
            logger.warn("catalog: keeping the one here (${e.message})")
        }
    }
}
tasks.named("preBuild") { dependsOn(fetchCatalog) }

// The release APK under a name to hand out: app/build/tommytube.apk (the build's own stays where it is).
val nameApk by tasks.registering(Copy::class) {
    from(layout.buildDirectory.file("outputs/apk/release/android-release.apk"))
    into(rootProject.layout.buildDirectory)
    rename { "tommytube.apk" }
}
afterEvaluate { tasks.named("assembleRelease") { finalizedBy(nameApk) } }
