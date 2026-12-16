import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}

val signingProperties = Properties()
val signingPropertiesFile = File(
    (project.findProperty("funepro.signing.properties") as String?)
        ?: "${System.getProperty("user.home")}/fune-keystore/keystore.properties"
)
if (signingPropertiesFile.isFile) {
    signingPropertiesFile.inputStream().use { signingProperties.load(it) }
}

val releaseStore: File? = signingProperties.getProperty("storeFile")
    ?.let { path -> File(path) }
    ?.takeIf { it.isFile }
val releaseStorePassword = signingProperties.getProperty("storePassword")
val releaseKeyAlias = signingProperties.getProperty("keyAlias")
val releaseKeyPassword = signingProperties.getProperty("keyPassword")

val hayFirmaRelease = releaseStore != null &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "com.funeingresos.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.funeingresos.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 66
        versionName = "1.5.33"
    }

    signingConfigs {
        if (hayFirmaRelease) {
            create("release") {
                storeFile = releaseStore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (hayFirmaRelease) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
