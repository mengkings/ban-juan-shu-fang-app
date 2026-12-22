plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mengwei.banjuan"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mengwei.banjuan"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    // 老板定：安卓只出一个手机通用 APK，不做电视版、不分架构双包
    splits { abi { isEnable = false } }
    buildTypes {
        release {
            // 先用 debug 签名可直装；正式分发再换自己的 keystore
            signingConfig = signingConfigs.getByName("debug")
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
}

dependencies {
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("com.google.android.material:material:1.12.0") // Material 3 原生底栏
}
