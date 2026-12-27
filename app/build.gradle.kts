import java.util.Properties

plugins {
    id("com.android.application")
}

val ksFile = rootProject.file("keystore.properties")
val ksProps = Properties()
if (ksFile.exists()) ksFile.inputStream().use { ksProps.load(it) }
val hasReleaseKey = ksProps.getProperty("storeFile") != null

android {
    namespace = "com.kugou.lite.DeepSeek"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.kugou.lite.DeepSeek"
        minSdk = 26
        targetSdk = 35
        versionCode = 50
        versionName = "1.18.3"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(ksProps.getProperty("storeFile"))
                storePassword = ksProps.getProperty("storePassword")
                keyAlias = ksProps.getProperty("keyAlias")
                keyPassword = ksProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (hasReleaseKey) {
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

dependencies {
    // libxposed Modern API 102（compileOnly，运行时由框架提供）
    compileOnly("io.github.libxposed:api:102.0.0")
}
