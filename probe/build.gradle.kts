plugins {
    id("com.android.application")
}

android {
    namespace = "dev.phantom.probe"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.phantom.probe"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.1"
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
}
