plugins {
    id("com.android.application")
}

android {
    namespace = "dev.phantom.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.phantom.app"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.14"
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

dependencies {
    testImplementation("junit:junit:4.13.2")
}
