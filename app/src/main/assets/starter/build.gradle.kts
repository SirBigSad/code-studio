// Top-level build file. AGP 9 compiles Kotlin itself (no kotlin-android plugin needed).
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
}
