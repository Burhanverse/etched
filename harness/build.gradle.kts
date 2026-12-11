plugins {
    id("com.android.application")
}

android {
    namespace = "com.etched.browser.harness"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.etched.browser.harness"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":aerium-api-stub"))
    implementation(project(":api-ext"))
    implementation(project(":ui"))
    implementation("androidx.annotation:annotation:1.9.1")
}
