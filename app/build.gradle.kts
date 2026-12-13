import java.util.Properties

plugins {
    id("com.android.application")
}

val signingFile = rootProject.file("signing.properties")
val signing = Properties()
if (signingFile.exists()) signingFile.inputStream().use { signing.load(it) }

android {
    namespace = "app.dockclock"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.dockclock"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.0.3"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    signingConfigs {
        if (signingFile.exists()) create("production") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("production")
        }
    }
}
