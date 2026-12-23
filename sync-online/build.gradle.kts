plugins {
    id("com.android.library")
}

android {
    namespace = "com.etched.browser.synconline"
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    api(project(":browser"))
    implementation("com.github.bitfireAT:dav4jvm:5.0.0") {
        // Android ships org.xmlpull.v1.XmlPullParser in the platform SDK.
        exclude(group = "org.ogce", module = "xpp3")
    }
    implementation("io.ktor:ktor-client-core:3.6.0")
    implementation("io.ktor:ktor-client-okhttp:3.6.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    testImplementation("org.ogce:xpp3:1.1.6")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
