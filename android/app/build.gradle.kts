plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("app.cash.paparazzi")
}

android {
    namespace = "pt.driveriq.advisor"
    compileSdk = 35

    defaultConfig {
        applicationId = "pt.driveriq.advisor"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // org.json ships with Android; the JVM unit tests need a real copy.
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}
