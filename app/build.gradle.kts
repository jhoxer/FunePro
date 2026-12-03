plugins {
    id("com.android.application")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

android {
    namespace = "com.funeingresos.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.funeingresos.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 64
        versionName = "1.5.31"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

