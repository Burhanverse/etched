import java.io.File
import java.util.Properties

plugins {
    id("com.android.library")
}

val rustCrateDir = layout.projectDirectory.dir("src/main/rust/website_blocker")
val rustCargoToml = rustCrateDir.file("Cargo.toml").asFile
val rustTargetDir = layout.buildDirectory.dir("rust-target")
val rustJniLibsDir = layout.buildDirectory.dir("generated/rustJniLibs")
val rustLocalPropsFile = rootProject.file("local.properties")
val rustSdkDir: String? = System.getenv("ANDROID_HOME")
    ?: System.getenv("ANDROID_SDK_ROOT")
    ?: run {
        if (rustLocalPropsFile.isFile) {
            Properties().apply { rustLocalPropsFile.inputStream().use { load(it) } }.getProperty("sdk.dir")
        } else {
            null
        }
    }
val rustOutputSo = rustTargetDir.get().file("aarch64-linux-android/release/libetched_website_blocker.so").asFile
val rustDstSo = rustJniLibsDir.get().file("arm64-v8a/libetched_website_blocker.so").asFile
val rustCargoBin = listOf(
    File(System.getProperty("user.home"), ".cargo/bin/cargo"),
    File("/usr/bin/cargo"),
).firstOrNull { it.isFile }
val rustLinker = rustSdkDir?.let { File(it, "ndk") }?.takeIf { it.isDirectory }
    ?.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }?.firstOrNull()
    ?.let { File(it, "toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android31-clang") }
    ?.takeIf { it.isFile }

val buildWebsiteBlockerRust = tasks.register("buildWebsiteBlockerRust") {
    inputs.dir(rustCrateDir.dir("src"))
    inputs.file(rustCrateDir.file("Cargo.toml"))
    outputs.dir(rustJniLibsDir)
    val cargoExe = rustCargoBin?.absolutePath
    val linkerExe = rustLinker?.absolutePath
    val manifestPath = rustCargoToml.absolutePath
    val targetDirPath = rustTargetDir.get().asFile.absolutePath
    val builtSoPath = rustOutputSo.absolutePath
    val dstSoPath = rustDstSo.absolutePath
    doLast {
        if (cargoExe == null || linkerExe == null) {
            println("cargo or Android NDK arm64 clang not found; skipping libetched_website_blocker.so build")
            return@doLast
        }
        val pb = ProcessBuilder(
            cargoExe,
            "build",
            "--manifest-path",
            manifestPath,
            "--release",
            "--target",
            "aarch64-linux-android",
            "-j",
            "2",
        ).apply {
            environment()["CARGO_TARGET_DIR"] = targetDirPath
            environment()["CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"] = linkerExe
            redirectErrorStream(true)
        }
        val proc = pb.start()
        val out = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        if (code != 0) {
            throw GradleException("Rust website blocker build failed ($code):\n$out")
        }
        val builtSo = File(builtSoPath)
        val dst = File(dstSoPath)
        dst.parentFile.mkdirs()
        builtSo.copyTo(dst, overwrite = true)
    }
}

android {
    namespace = "com.etched.browser.browser"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 31
    }

    sourceSets.getByName("main").jniLibs.directories.add(rustJniLibsDir.get().asFile.absolutePath)

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.matching { it.name == "mergeDebugJniLibFolders" || it.name == "mergeReleaseJniLibFolders" }.configureEach {
    dependsOn(buildWebsiteBlockerRust)
}

dependencies {
    implementation(project(":engine-api"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("androidx.annotation:annotation:1.9.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
