// Top-level build file where you can add configuration options common to all sub-projects/modules.
/*
 * The version of the phone app and of the watch app that ships inside it, in
 * one place. The watch has to move with the phone: it is installed and updated
 * from the phone's own APK (see app/build.gradle.kts), and Android refuses an
 * update whose versionCode is lower than the one installed.
 *
 * No "v" in the name — the in-app updater reads it as a number; the "v" is the
 * release tag's alone.
 */
extra["prismtubeVersionCode"] =
    providers.gradleProperty("prismtube.versionCode").orNull?.trim()?.toIntOrNull() ?: 9
extra["prismtubeVersionName"] =
    providers.gradleProperty("prismtube.versionName").orNull?.trim()?.takeIf { it.isNotEmpty() } ?: "1.0.0"

/*
 * Bump this by hand before cutting each sideloaded test build ("beta2",
 * "beta3", ...) or override via -Pprismtube.betaSuffix=... in CI.
 */
extra["prismtubeBetaSuffix"] =
    providers.gradleProperty("prismtube.betaSuffix").orNull?.trim() ?: "beta9"

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.kotlin.multiplatform.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.5.0" apply false
    id("org.jetbrains.kotlin.jvm") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.5.0" apply false
    id("org.jetbrains.compose") version "1.12.2" apply false
}
