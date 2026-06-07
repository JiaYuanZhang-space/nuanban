plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.nuanban.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.nuanban.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 开发期后端地址：模拟器访问宿主机用 10.0.2.2；真机填局域网 IP
        buildConfigField("String", "BACKEND_HTTP", "\"http://49.235.137.148:8080\"")
        buildConfigField("String", "BACKEND_WS", "\"ws://49.235.137.148:8080\"")
        // TURN 中转（跨网络通话用）。部署 coturn 后填：URL 如 "turn:1.2.3.4:3478"。
        // 留空则只用 STUN（仅同局域网/易穿透网络可通）。
        buildConfigField("String", "TURN_URL", "\"turn:49.235.137.148:3478\"")
        buildConfigField("String", "TURN_USER", "\"nuanban\"")
        buildConfigField("String", "TURN_PASS", "\"17806765326\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.datastore.preferences)
    implementation(libs.coroutines.android)
    implementation(libs.zxing.embedded)
    implementation(libs.zxing.core)
    implementation(libs.stream.webrtc)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
    testImplementation("org.json:json:20240303")
}
