plugins {
    id("com.android.library")
}

android {
    namespace = "com.etched.browser.ui"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly(project(":aerium-api-stub"))
    implementation(project(":api-ext"))
    implementation("androidx.annotation:annotation:1.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation(project(":aerium-api-stub"))
}
