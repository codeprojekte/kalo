plugins {
    // AGP 9 bringt Kotlin-Unterstützung selbst mit ("built-in Kotlin"), daher kein kotlin-android-Plugin.
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
