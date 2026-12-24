import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

val githubRepo: String = (
    System.getenv("GITHUB_REPOSITORY")?.takeIf { it.isNotBlank() }
        ?: (project.findProperty("KOMADRIFT_GITHUB_REPO") as String?)
        ?: "SoloMooRe/KomaDrift-PC"
    ).trim()

val releaseVersionName: String = (
    System.getenv("RELEASE_VERSION_NAME")?.takeIf { it.isNotBlank() }
        ?: "1.7.1"
    ).removePrefix("v").removePrefix("V")

val releaseVersionCode: Int = (
    System.getenv("RELEASE_VERSION_CODE")?.toIntOrNull()
        ?: 10
    )

// MSI/jpackage requires strictly numeric MAJOR.MINOR.PATCH with MAJOR >= 1
val packageVer: String = run {
    val nums = releaseVersionName.substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
    val maj = (nums.getOrElse(0) { 1 }).coerceAtLeast(1)
    val min = nums.getOrElse(1) { 0 }.coerceAtLeast(0)
    val pat = nums.getOrElse(2) { 0 }.coerceAtLeast(0)
    "$maj.$min.$pat"
}

group = "com.komadrift.pc"
version = releaseVersionName

val generatedSrcDir = layout.buildDirectory.dir("generated/komadrift")

val generateBuildConfig by tasks.registering {
    val outDir = generatedSrcDir
    val verName = releaseVersionName
    val verCode = releaseVersionCode
    val repo = githubRepo.replace("\"", "")
    outputs.dir(outDir)
    doLast {
        val pkgDir = outDir.get().asFile.resolve("com/mangaflow/app")
        pkgDir.mkdirs()
        pkgDir.resolve("BuildConfig.kt").writeText(
            """
            package com.mangaflow.app

            object BuildConfig {
                const val VERSION_NAME: String = "$verName"
                const val VERSION_CODE: Int = $verCode
                const val GITHUB_REPO: String = "$repo"
            }
            """.trimIndent() + "\n"
        )
    }
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        main {
            kotlin.srcDir(generatedSrcDir)
        }
    }
}

tasks.named("compileKotlin") {
    dependsOn(generateBuildConfig)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(compose.foundation)
    implementation(compose.ui)

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // Networking & Parsing
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.jsoup:jsoup:1.18.1")

    // Images (Coil 3 Multiplatform Desktop + OkHttp)
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")

    // Local SQLite database (offline library, categories, reading progress, downloads)
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")

    // Unit testing
    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "com.mangaflow.app.MainKt"

        jvmArgs(
            "-Dfile.encoding=UTF-8",
            "-Dsun.java2d.dpiaware=true",
            "-Dskiko.vsync.enabled=true"
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "KomaDrift PC"
            packageVersion = packageVer
            description = "KomaDrift PC - Desktop Manga and Light Novel Reader"
            vendor = "KomaDrift"
            copyright = "Copyright 2026 KomaDrift"
            licenseFile.set(project.file("LICENSE"))

            modules(
                "java.instrument",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "java.scripting",
                "java.sql",
                "java.xml",
                "jdk.charsets",
                "jdk.crypto.cryptoki",
                "jdk.crypto.ec",
                "jdk.localedata",
                "jdk.unsupported"
            )

            windows {
                menu = true
                menuGroup = "KomaDrift"
                shortcut = true
                perUserInstall = true
                dirChooser = true
                upgradeUuid = "c7d4a5e2-91f0-4a83-b81b-3f9e62a01d47"
                iconFile.set(project.file("packaging/icon.ico"))
            }
        }
    }
}
