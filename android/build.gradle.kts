// Root build file for the OSMO Android app.
// AGP 9.x ships built-in Kotlin support: we intentionally do NOT apply
// org.jetbrains.kotlin.android. Kotlin compilation is driven by
// com.android.application itself; the compose compiler plugin is applied
// separately with a version matching the KGP line AGP 9.4 supports.
plugins {
    id("com.android.application") version "9.4.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
    id("com.google.devtools.ksp") version "2.3.13" apply false
}

