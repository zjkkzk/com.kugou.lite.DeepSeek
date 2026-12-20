plugins {
    id("com.android.application")
}

android {
    namespace = "com.kugoulite.module"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kugoulite.module"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 模块无独立界面，签名只用于可安装；没有 release key 时用 debug 签名
            signingConfig = signingConfigs.getByName("debug")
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
