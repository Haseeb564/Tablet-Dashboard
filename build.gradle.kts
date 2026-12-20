// AGP 9 compiles Kotlin itself, so there is no kotlin-android plugin here.
// The Compose compiler plugin's version also sets the Kotlin version.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
