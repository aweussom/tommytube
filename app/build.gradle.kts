plugins {
    id("com.android.application") version "9.2.1" apply false
    // not applied anywhere (the Android plugin has Kotlin built in): named so that it compiles with this version
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    id("org.jetbrains.kotlin.jvm") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
