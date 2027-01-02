import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.etched.browser"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    val updaterEnabled = (findProperty("etched.updaterEnabled")?.toString()?.toBooleanStrictOrNull()) ?: true

    defaultConfig {
        applicationId = "com.etched.browser"
        minSdk = 31
        targetSdk = 36
        versionCode = 14
        versionName = "0.7.2-beta.1"

        val gitCommit = providers.exec {
            commandLine("git", "rev-parse", "--short", "HEAD")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }.getOrElse("unknown")
        buildConfigField("String", "GIT_COMMIT", "\"$gitCommit\"")
        buildConfigField("String", "GECKO_VERSION", "\"${libs.versions.geckoview.get()}\"")
        buildConfigField("boolean", "UPDATER_ENABLED", updaterEnabled.toString())

        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    if (updaterEnabled) {
        sourceSets.getByName("release").manifest.srcFile("src/updater/AndroidManifest.xml")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Release signing comes from the git-ignored local.properties
    // (keystore.path, keystore.password, key.alias, key.password).
    // Without them, release falls back to the debug key so CI and other machines still build.
    val localProps = Properties().apply {
        rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
    }
    val keystorePath = localProps.getProperty("keystore.path")?.trim()?.takeIf { it.isNotEmpty() }
    val releaseKeystore = keystorePath?.let { path ->
        File(path).let { if (it.isAbsolute) it else rootProject.file(path) }
    }?.takeIf { it.isFile }
    val releaseStorePassword = localProps.getProperty("keystore.password")?.trim()
    val releaseKeyAlias = localProps.getProperty("key.alias")?.trim()
    val releaseKeyPassword = (localProps.getProperty("key.password") ?: localProps.getProperty("key.pass"))?.trim()
    val hasReleaseSigning = releaseKeystore != null &&
        !releaseStorePassword.isNullOrEmpty() &&
        !releaseKeyAlias.isNullOrEmpty() &&
        !releaseKeyPassword.isNullOrEmpty()
    if (hasReleaseSigning) {
        signingConfigs {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName(if (hasReleaseSigning) "release" else "debug")
        }
    }
}

dependencies {
    implementation(project(":engine-api"))
    implementation(project(":engine-gecko"))
    implementation(project(":browser"))
    implementation(project(":sync-online"))
    implementation(project(":sync-mozilla"))
    implementation(project(":core-ui"))

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.window:window:1.5.0")

    testImplementation("junit:junit:4.13.2")
}
