plugins {
    id("com.android.library")
}

android {
    namespace = "com.etched.browser.enginegecko"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 31
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":engine-api"))
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:${libs.versions.geckoview.get()}")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.core:core:1.18.0")
    testImplementation("junit:junit:4.13.2")
}
