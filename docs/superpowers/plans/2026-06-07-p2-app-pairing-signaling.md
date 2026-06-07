# 暖伴 P2：App 骨架 + 配对 + 信令客户端 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 搭出暖伴安卓客户端最小可跑版本——选角色、当面配对（老人出二维码 / 儿女扫码绑定，走 P1 HTTP API）、信令客户端（OkHttp WebSocket 连 P1，完成 auth 与呼叫信令收发）。**不含 WebRTC 音视频**（留 P3）。

**Architecture:** 单 Activity + Jetpack Compose。MVVM：Compose 屏幕 ← ViewModel(StateFlow) ← 数据层（ApiClient / SignalingClient / CredentialStore）。手动 DI（AppContainer）。可测核心（信令消息编解码、配对载荷、ApiClient、SignalingClient、ViewModel 逻辑）全部纯 JVM 单测（MockWebServer + fakes）；Android 框架相关（Compose UI、相机扫码、SharedPreferences）真机/手动验证。

**Tech Stack（T0 实测落定，2026-06-07）:** Kotlin 2.2.10, Jetpack Compose (BOM 2024.12.01) + Material3, **AGP 9.2.1, Gradle 9.4.1**, minSdk 26 / **compileSdk 36 / targetSdk 36**, OkHttp 4.12 (HTTP + WebSocket), kotlinx.serialization 1.7.3, zxing-android-embedded 4.3.0（扫码）+ zxing core（生成二维码），AndroidX DataStore Preferences 1.1.1（凭据存储），JUnit4 + okhttp mockwebserver + kotlinx-coroutines-test。

> **T0 偏离说明：** 计划原定 AGP 8.7.2 / Gradle 8.9 / compileSdk 35。但本机只装了 SDK platform android-36（无 sdkmanager 拿 android-35），故升到 AGP 9.2.1 + Gradle 9.4.1 + compileSdk 36。AGP 9.x 内置 KGP，`app/build.gradle.kts` 不再 apply `kotlin.android` 插件、删 `kotlinOptions{}` 块（用 `compileOptions` Java17 即可）；`gradle.properties` 加 `android.overridePathCheck=true`（仓库路径含中文「暖伴」）。下文 Task 0 步骤里的旧版本号以此为准覆盖。

**环境（已就绪，2026-06-07）：** `JAVA_HOME=D:\MySoft\Environment\jdk\JDK17`，`ANDROID_HOME=C:\Users\48605\AppData\Local\Android\Sdk`。命令行 gradle 若没继承到用户级环境变量，在命令前内联设置：PowerShell `$env:JAVA_HOME='D:\MySoft\Environment\jdk\JDK17'; $env:ANDROID_HOME='C:\Users\48605\AppData\Local\Android\Sdk';`。

**工作目录：** `D:\AI-project\nuanban\app`（git 仓库根 `D:\AI-project\nuanban`）。

> **路径变更（2026-06-07）：** 仓库目录从 `暖伴` 改名为 ASCII `nuanban`——中文路径导致 JDK17 Windows 测试 worker argfile 编码错乱（GBK vs UTF-8）→ ClassNotFoundException。改 ASCII 后 T1 里那段 build.gradle 编码绕过 hack 已删，gradle.properties 清回干净版。App 显示名仍为「暖伴」。改名时 git 历史被重置，T0+T1 成果合并进单个 baseline commit。后续 gradle 命令在仓库根跑 `.\gradlew.bat`，先内联设 `$env:JAVA_HOME='D:\MySoft\Environment\jdk\JDK17'; $env:ANDROID_HOME='C:\Users\48605\AppData\Local\Android\Sdk'`。

**引用 P1 契约（不可改）：**
- HTTP：`POST /api/devices/register {role,name}→{deviceId,token}`；`POST /api/pairing/start`(Bearer 老人token)`→{code}`；`POST /api/bindings`(Bearer 儿女token)`{code}→{elderId}`；`GET /api/peers`(Bearer)`→{peers:[{deviceId,name,role}]}`。
- WS：连后发 `{type:'auth',deviceId,token}`→`{type:'auth-ok'}`；之后 `call/accept/reject/hangup/offer/answer/ice`（带 `to`）。服务器回 `incoming-call/accepted/rejected/hangup/offer/answer/ice`（带 `from`）、`peer-offline`、`auth-fail`、`error`。详见 `2026-06-07-nuanban-design.md` 协议节。

---

## 文件结构（锁定边界）

```
app/
├─ build.gradle.kts                 模块构建
├─ proguard-rules.pro
├─ src/main/AndroidManifest.xml     权限(INTERNET/CAMERA) + Application + Activity
├─ src/main/java/com/nuanban/app/
│  ├─ NuanbanApp.kt                 Application，建 AppContainer
│  ├─ AppContainer.kt               手动 DI（构造各数据层 + 提供 backend baseUrl）
│  ├─ MainActivity.kt               Compose 宿主 + 导航（state-based）
│  ├─ data/
│  │  ├─ Credentials.kt             data class + CredentialStore 接口
│  │  ├─ DataStoreCredentialStore.kt DataStore 实现
│  │  ├─ Dtos.kt                    @Serializable 请求/响应
│  │  └─ ApiClient.kt               OkHttp + kotlinx.serialization，4 个 HTTP 调用
│  ├─ signaling/
│  │  ├─ SignalingMessage.kt        sealed 类 + encode/parse（镜像服务器协议）
│  │  └─ SignalingClient.kt         OkHttp WebSocket，Flow<Incoming> + send 方法
│  ├─ pairing/
│  │  └─ PairingPayload.kt          二维码内容 encode/decode（elderId|code）
│  └─ ui/
│     ├─ AppNav.kt                  顶层可组合，按状态切屏
│     ├─ role/RoleScreen.kt + RoleViewModel.kt
│     ├─ elder/ElderHomeScreen.kt + ElderViewModel.kt
│     ├─ helper/HelperHomeScreen.kt + HelperViewModel.kt
│     └─ theme/Theme.kt
└─ src/test/java/com/nuanban/app/   JVM 单测
   ├─ signaling/SignalingMessageTest.kt
   ├─ signaling/SignalingClientTest.kt
   ├─ pairing/PairingPayloadTest.kt
   ├─ data/ApiClientTest.kt
   ├─ data/FakeCredentialStore.kt   测试替身（也供 ViewModel 测试复用）
   ├─ ui/elder/ElderViewModelTest.kt
   └─ ui/helper/HelperViewModelTest.kt
```

顶层 `settings.gradle.kts` / `build.gradle.kts` / `gradle/libs.versions.toml` / wrapper 在仓库根的 Task 0 建立（与 `server/` 平级，单模块 `:app`）。

---

## 信令消息镜像（Kotlin 侧，贯穿 P2/P3）

```kotlin
sealed interface Incoming {              // 服务器→客户端
  object AuthOk : Incoming
  data class AuthFail(val reason: String) : Incoming
  data class IncomingCall(val from: String) : Incoming
  data class Accepted(val from: String) : Incoming
  data class Rejected(val from: String) : Incoming
  data class Hangup(val from: String) : Incoming
  data class Offer(val from: String, val sdp: String) : Incoming
  data class Answer(val from: String, val sdp: String) : Incoming
  data class Ice(val from: String, val candidate: String) : Incoming  // candidate 透传为 JSON 字符串
  data class PeerOffline(val to: String) : Incoming
  data class Err(val reason: String) : Incoming
}
```
P2 只用到 AuthOk/AuthFail/IncomingCall/Accepted/Rejected/Hangup/PeerOffline/Err；Offer/Answer/Ice 先解析占位，P3 接 WebRTC 时用。`candidate` 在 P2 以原始 JSON 文本透传（不解析结构）。

---

## Task 0：Gradle / Android 工程骨架

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`（仓库根）
- Create: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`
- Create: `app/build.gradle.kts`, `app/proguard-rules.pro`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/com/nuanban/app/NuanbanApp.kt`, `MainActivity.kt`
- Create: `app/src/main/res/values/strings.xml`, `themes.xml`
- Modify: `.gitignore`（加 Android 忽略项）

- [ ] **Step 1: 确保 SDK 平台 android-35 + build-tools 35**

当前只装了 android-36/build-tools 36。本计划用 compileSdk 35（稳定矩阵）。用 sdkmanager 安装（license 已接受）：

Run (PowerShell)：
```
& "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat" "platforms;android-35" "build-tools;35.0.0"
```
若 `cmdline-tools\latest` 不存在，改用 Android Studio 的 SDK Manager GUI 勾选 “Android 15 (API 35)” + “Android SDK Build-Tools 35”。
Expected: 安装完成；`$env:ANDROID_HOME\platforms\android-35` 与 `build-tools\35.0.0` 存在。

> 备选：若团队不想下 API 35，可改用已装的 compileSdk/targetSdk 36 + AGP 8.7.2 起步；如遇 AGP 不支持 36 的报错，再升 AGP 到 8.9.x。优先按 35 走。

- [ ] **Step 2: 根 `gradle/libs.versions.toml`**

```toml
[versions]
agp = "8.7.2"
kotlin = "2.0.21"
coreKtx = "1.13.1"
lifecycle = "2.8.7"
activityCompose = "1.9.3"
composeBom = "2024.12.01"
okhttp = "4.12.0"
serialization = "1.7.3"
datastore = "1.1.1"
zxingEmbedded = "4.3.0"
zxingCore = "3.5.3"
coroutines = "1.9.0"
junit = "4.13.2"

[libraries]
core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }
activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
compose-ui = { group = "androidx.compose.ui", name = "ui" }
compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
compose-material3 = { group = "androidx.compose.material3", name = "material3" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
okhttp-mockwebserver = { group = "com.squareup.okhttp3", name = "mockwebserver", version.ref = "okhttp" }
kotlinx-serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "serialization" }
datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastore" }
zxing-embedded = { group = "com.journeyapps", name = "zxing-android-embedded", version.ref = "zxingEmbedded" }
zxing-core = { group = "com.google.zxing", name = "core", version.ref = "zxingCore" }
coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "coroutines" }
junit = { group = "junit", name = "junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

- [ ] **Step 3: 根 `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "Nuanban"
include(":app")
```

- [ ] **Step 4: 根 `build.gradle.kts`**

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
```

- [ ] **Step 5: 根 `gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

- [ ] **Step 6: Gradle wrapper**

用已装的 Android Studio 内含 gradle，或系统 gradle 生成 wrapper（版本 8.9）。若有 gradle：
```
gradle wrapper --gradle-version 8.9
```
若无独立 gradle，从 Android Studio 安装目录的 gradle 或手动创建 `gradle/wrapper/gradle-wrapper.properties`：
```properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip
networkTimeout=10000
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
```
并放入 `gradle-wrapper.jar`（从 Studio 自带或 gradle 发行版拷贝）。`gradlew.bat` 同样从标准发行版获取。
Expected: `.\gradlew.bat --version` 打印 Gradle 8.9、JVM 17。

- [ ] **Step 7: `app/build.gradle.kts`**

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.nuanban.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nuanban.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 开发期后端地址：模拟器访问宿主机用 10.0.2.2；真机填局域网 IP
        buildConfigField("String", "BACKEND_HTTP", "\"http://10.0.2.2:8080\"")
        buildConfigField("String", "BACKEND_WS", "\"ws://10.0.2.2:8080\"")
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
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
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

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.coroutines.test)
}
```

- [ ] **Step 8: `app/proguard-rules.pro`**（空占位）

```pro
# 保留默认规则
```

- [ ] **Step 9: `AndroidManifest.xml`**

`app/src/main/AndroidManifest.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />

    <application
        android:name=".NuanbanApp"
        android:allowBackup="true"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.Nuanban"
        android:usesCleartextTraffic="true">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```
> `usesCleartextTraffic=true` 仅为开发期连本地 HTTP 后端；上线换 HTTPS 后移除。

- [ ] **Step 10: res 文件**

`app/src/main/res/values/strings.xml`:
```xml
<resources>
    <string name="app_name">暖伴</string>
</resources>
```
`app/src/main/res/values/themes.xml`:
```xml
<resources>
    <style name="Theme.Nuanban" parent="android:Theme.Material.Light.NoActionBar" />
</resources>
```

- [ ] **Step 11: Application + MainActivity（占位 Compose）**

`app/src/main/java/com/nuanban/app/NuanbanApp.kt`:
```kotlin
package com.nuanban.app

import android.app.Application

class NuanbanApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
```

`app/src/main/java/com/nuanban/app/AppContainer.kt`（Task 0 先建最小版，后续任务往里加字段）:
```kotlin
package com.nuanban.app

import android.content.Context

// 手动依赖容器。后续任务在此装配 ApiClient / SignalingClient / CredentialStore。
class AppContainer(private val appContext: Context) {
    val backendHttp: String = BuildConfig.BACKEND_HTTP
    val backendWs: String = BuildConfig.BACKEND_WS
}
```

`app/src/main/java/com/nuanban/app/MainActivity.kt`:
```kotlin
package com.nuanban.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface { Text("暖伴") }
            }
        }
    }
}
```

- [ ] **Step 12: 更新根 `.gitignore`**

在仓库根 `.gitignore`（已存在 server 的；这是仓库根级，新建或追加）追加 Android 项：
```
# Android / Gradle
.gradle/
**/build/
local.properties
*.iml
.idea/
captures/
.cxx/
```

- [ ] **Step 13: 编译 + 空测试验证**

Run（仓库根，PowerShell；内联设环境兜底）：
```
$env:JAVA_HOME='D:\MySoft\Environment\jdk\JDK17'; $env:ANDROID_HOME='C:\Users\48605\AppData\Local\Android\Sdk'; .\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```
Expected: `assembleDebug` BUILD SUCCESSFUL（生成 `app/build/outputs/apk/debug/app-debug.apk`）；`testDebugUnitTest` BUILD SUCCESSFUL（无测试或 0 测试通过）。
若 AGP/SDK/wrapper 版本不匹配报错：按报错调 AGP（8.7.2↔8.9.x）或补装对应 build-tools/platform；这是骨架引导的预期排障点，记录所做调整。

- [ ] **Step 14: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle/ gradlew gradlew.bat app/ .gitignore
git commit -m "chore(app): android+compose project skeleton, builds debug apk"
```

---

## Task 1：信令消息镜像 + 编解码（SignalingMessage.kt）

纯 Kotlin，JVM 单测，先做（其他模块依赖它）。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/signaling/SignalingMessage.kt`
- Test: `app/src/test/java/com/nuanban/app/signaling/SignalingMessageTest.kt`

- [ ] **Step 1: 写失败测试**

`app/src/test/java/com/nuanban/app/signaling/SignalingMessageTest.kt`:
```kotlin
package com.nuanban.app.signaling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalingMessageTest {

    @Test fun encodes_auth() {
        val json = encodeOutgoing(Outgoing.Auth("d1", "t1"))
        assertEquals("""{"type":"auth","deviceId":"d1","token":"t1"}""", json)
    }

    @Test fun encodes_call() {
        assertEquals("""{"type":"call","to":"d2"}""", encodeOutgoing(Outgoing.Call("d2")))
    }

    @Test fun encodes_accept_reject_hangup() {
        assertEquals("""{"type":"accept","to":"d2"}""", encodeOutgoing(Outgoing.Accept("d2")))
        assertEquals("""{"type":"reject","to":"d2"}""", encodeOutgoing(Outgoing.Reject("d2")))
        assertEquals("""{"type":"hangup","to":"d2"}""", encodeOutgoing(Outgoing.Hangup("d2")))
    }

    @Test fun parses_auth_ok() {
        assertEquals(Incoming.AuthOk, parseIncoming("""{"type":"auth-ok"}"""))
    }

    @Test fun parses_auth_fail() {
        assertEquals(Incoming.AuthFail("bad token"), parseIncoming("""{"type":"auth-fail","reason":"bad token"}"""))
    }

    @Test fun parses_incoming_call() {
        assertEquals(Incoming.IncomingCall("d9"), parseIncoming("""{"type":"incoming-call","from":"d9"}"""))
    }

    @Test fun parses_accepted_rejected_hangup() {
        assertEquals(Incoming.Accepted("a"), parseIncoming("""{"type":"accepted","from":"a"}"""))
        assertEquals(Incoming.Rejected("a"), parseIncoming("""{"type":"rejected","from":"a"}"""))
        assertEquals(Incoming.Hangup("a"), parseIncoming("""{"type":"hangup","from":"a"}"""))
    }

    @Test fun parses_peer_offline_and_error() {
        assertEquals(Incoming.PeerOffline("x"), parseIncoming("""{"type":"peer-offline","to":"x"}"""))
        assertEquals(Incoming.Err("nope"), parseIncoming("""{"type":"error","reason":"nope"}"""))
    }

    @Test fun parses_offer_answer_ice() {
        assertEquals(Incoming.Offer("a", "SDP"), parseIncoming("""{"type":"offer","from":"a","sdp":"SDP"}"""))
        assertEquals(Incoming.Answer("a", "SDP"), parseIncoming("""{"type":"answer","from":"a","sdp":"SDP"}"""))
        // candidate 透传为原始 JSON 文本
        val ice = parseIncoming("""{"type":"ice","from":"a","candidate":{"x":1}}""")
        assertTrue(ice is Incoming.Ice && (ice as Incoming.Ice).from == "a")
    }

    @Test fun returns_null_for_garbage() {
        assertEquals(null, parseIncoming("not json"))
        assertEquals(null, parseIncoming("""{"type":"weird"}"""))
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run（仓库根）：`.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.signaling.SignalingMessageTest"`
Expected: 编译失败（未定义 Outgoing/Incoming/encodeOutgoing/parseIncoming）。

- [ ] **Step 3: 实现**

`app/src/main/java/com/nuanban/app/signaling/SignalingMessage.kt`:
```kotlin
package com.nuanban.app.signaling

import org.json.JSONObject

// 客户端→服务器
sealed interface Outgoing {
    data class Auth(val deviceId: String, val token: String) : Outgoing
    data class Call(val to: String) : Outgoing
    data class Accept(val to: String) : Outgoing
    data class Reject(val to: String) : Outgoing
    data class Hangup(val to: String) : Outgoing
    data class Offer(val to: String, val sdp: String) : Outgoing
    data class Answer(val to: String, val sdp: String) : Outgoing
    data class Ice(val to: String, val candidateJson: String) : Outgoing
}

// 服务器→客户端
sealed interface Incoming {
    object AuthOk : Incoming
    data class AuthFail(val reason: String) : Incoming
    data class IncomingCall(val from: String) : Incoming
    data class Accepted(val from: String) : Incoming
    data class Rejected(val from: String) : Incoming
    data class Hangup(val from: String) : Incoming
    data class Offer(val from: String, val sdp: String) : Incoming
    data class Answer(val from: String, val sdp: String) : Incoming
    data class Ice(val from: String, val candidateJson: String) : Incoming
    data class PeerOffline(val to: String) : Incoming
    data class Err(val reason: String) : Incoming
}

// 用 org.json（Android 自带，JVM 单测下 ok：用 robolectric? -> 不需要，org.json 在 JVM 测试也可用，
// 但 android.jar 的 org.json 在 unit test 是 stub。改用手写最小拼装 + 解析以脱离 android stub。）
fun encodeOutgoing(msg: Outgoing): String = when (msg) {
    is Outgoing.Auth -> """{"type":"auth","deviceId":${q(msg.deviceId)},"token":${q(msg.token)}}"""
    is Outgoing.Call -> """{"type":"call","to":${q(msg.to)}}"""
    is Outgoing.Accept -> """{"type":"accept","to":${q(msg.to)}}"""
    is Outgoing.Reject -> """{"type":"reject","to":${q(msg.to)}}"""
    is Outgoing.Hangup -> """{"type":"hangup","to":${q(msg.to)}}"""
    is Outgoing.Offer -> """{"type":"offer","to":${q(msg.to)},"sdp":${q(msg.sdp)}}"""
    is Outgoing.Answer -> """{"type":"answer","to":${q(msg.to)},"sdp":${q(msg.sdp)}}"""
    is Outgoing.Ice -> """{"type":"ice","to":${q(msg.to)},"candidate":${msg.candidateJson}}"""
}

fun parseIncoming(raw: String): Incoming? {
    val obj = try { JSONObject(raw) } catch (e: Exception) { return null }
    return when (obj.optString("type")) {
        "auth-ok" -> Incoming.AuthOk
        "auth-fail" -> Incoming.AuthFail(obj.optString("reason"))
        "incoming-call" -> Incoming.IncomingCall(obj.optString("from"))
        "accepted" -> Incoming.Accepted(obj.optString("from"))
        "rejected" -> Incoming.Rejected(obj.optString("from"))
        "hangup" -> Incoming.Hangup(obj.optString("from"))
        "offer" -> Incoming.Offer(obj.optString("from"), obj.optString("sdp"))
        "answer" -> Incoming.Answer(obj.optString("from"), obj.optString("sdp"))
        "ice" -> Incoming.Ice(obj.optString("from"), obj.optJSONObject("candidate")?.toString() ?: "{}")
        "peer-offline" -> Incoming.PeerOffline(obj.optString("to"))
        "error" -> Incoming.Err(obj.optString("reason"))
        else -> null
    }
}

private fun q(s: String): String {
    val sb = StringBuilder("\"")
    for (c in s) when (c) {
        '"' -> sb.append("\\\"")
        '\\' -> sb.append("\\\\")
        '\n' -> sb.append("\\n")
        '\r' -> sb.append("\\r")
        '\t' -> sb.append("\\t")
        else -> sb.append(c)
    }
    return sb.append("\"").toString()
}
```

> **关于 org.json 单测：** Android 单元测试默认 `android.jar` 里 `org.json` 是抛异常的 stub。为让 `parseIncoming` 在 JVM 单测可跑，在 `app/build.gradle.kts` 的 `android{}` 加：
> ```kotlin
> testOptions { unitTests { isReturnDefaultValues = true } }
> ```
> 并在 `dependencies` 加 `testImplementation("org.json:json:20240303")`（真 org.json 实现，覆盖 stub）。本步骤需同时改 build.gradle.kts 加这两项；提交时一并带上。

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.signaling.SignalingMessageTest"`
Expected: 12 测试全过。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/signaling/SignalingMessage.kt app/src/test/java/com/nuanban/app/signaling/SignalingMessageTest.kt app/build.gradle.kts
git commit -m "feat(app): signaling message encode/parse mirroring server protocol"
```

---

## Task 2：配对载荷（PairingPayload.kt）

二维码内容：老人端把 `elderId` + 配对 `code` 编进二维码；儿女端扫码解出。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/pairing/PairingPayload.kt`
- Test: `app/src/test/java/com/nuanban/app/pairing/PairingPayloadTest.kt`

- [ ] **Step 1: 写失败测试**

`app/src/test/java/com/nuanban/app/pairing/PairingPayloadTest.kt`:
```kotlin
package com.nuanban.app.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingPayloadTest {
    @Test fun round_trips() {
        val s = PairingPayload.encode(elderId = "elder-123", code = "ABC234")
        val p = PairingPayload.decode(s)
        assertEquals(PairingPayload("elder-123", "ABC234"), p)
    }

    @Test fun encode_format_is_prefixed() {
        assertEquals("nuanban:v1:elder-123:ABC234", PairingPayload.encode("elder-123", "ABC234"))
    }

    @Test fun decode_rejects_wrong_prefix() {
        assertNull(PairingPayload.decode("https://evil.example/x"))
        assertNull(PairingPayload.decode("nuanban:v2:a:b"))
    }

    @Test fun decode_rejects_malformed() {
        assertNull(PairingPayload.decode("nuanban:v1:onlyone"))
        assertNull(PairingPayload.decode(""))
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.pairing.PairingPayloadTest"`
Expected: 编译失败（未定义 PairingPayload）。

- [ ] **Step 3: 实现**

`app/src/main/java/com/nuanban/app/pairing/PairingPayload.kt`:
```kotlin
package com.nuanban.app.pairing

// 二维码内容：nuanban:v1:<elderId>:<code>
data class PairingPayload(val elderId: String, val code: String) {
    companion object {
        private const val PREFIX = "nuanban:v1:"

        fun encode(elderId: String, code: String): String = "$PREFIX$elderId:$code"

        fun decode(raw: String): PairingPayload? {
            if (!raw.startsWith(PREFIX)) return null
            val rest = raw.removePrefix(PREFIX)
            val parts = rest.split(":")
            if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return null
            return PairingPayload(parts[0], parts[1])
        }
    }
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.pairing.PairingPayloadTest"`
Expected: 4 测试全过。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/pairing/PairingPayload.kt app/src/test/java/com/nuanban/app/pairing/PairingPayloadTest.kt
git commit -m "feat(app): pairing payload encode/decode for QR content"
```

---

## Task 3：HTTP API 客户端（Dtos.kt, ApiClient.kt）

**Files:**
- Create: `app/src/main/java/com/nuanban/app/data/Dtos.kt`
- Create: `app/src/main/java/com/nuanban/app/data/ApiClient.kt`
- Test: `app/src/test/java/com/nuanban/app/data/ApiClientTest.kt`

- [ ] **Step 1: 写失败测试（MockWebServer）**

`app/src/test/java/com/nuanban/app/data/ApiClientTest.kt`:
```kotlin
package com.nuanban.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient

    @Before fun setup() {
        server = MockWebServer()
        server.start()
        api = ApiClient(server.url("/").toString().trimEnd('/'))
    }
    @After fun teardown() { server.shutdown() }

    @Test fun register_posts_and_parses() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"deviceId":"d1","token":"t1"}"""))
        val res = api.register("elder", "奶奶")
        assertEquals(RegisterResponse("d1", "t1"), res)

        val req: RecordedRequest = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/register", req.path)
        assertTrue(req.body.readUtf8().contains("\"role\":\"elder\""))
    }

    @Test fun start_pairing_sends_bearer() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"code":"ABC234"}"""))
        val code = api.startPairing("t-elder")
        assertEquals("ABC234", code)
        val req = server.takeRequest()
        assertEquals("/api/pairing/start", req.path)
        assertEquals("Bearer t-elder", req.getHeader("Authorization"))
    }

    @Test fun create_binding_posts_code() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"elderId":"d-elder"}"""))
        val elderId = api.createBinding("t-helper", "ABC234")
        assertEquals("d-elder", elderId)
        val req = server.takeRequest()
        assertEquals("/api/bindings", req.path)
        assertEquals("Bearer t-helper", req.getHeader("Authorization"))
        assertTrue(req.body.readUtf8().contains("\"code\":\"ABC234\""))
    }

    @Test fun list_peers_parses_array() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"peers":[{"deviceId":"d1","name":"奶奶","role":"elder"}]}"""))
        val peers = api.listPeers("t-helper")
        assertEquals(listOf(Peer("d1", "奶奶", "elder")), peers)
    }

    @Test fun non_2xx_throws_ApiException() {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"bad"}"""))
        var threw = false
        try { runBlocking { api.register("robot", "x") } } catch (e: ApiException) { threw = true; assertEquals(400, e.code) }
        assertTrue(threw)
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.data.ApiClientTest"`
Expected: 编译失败（未定义 ApiClient/DTO）。

- [ ] **Step 3: 实现 DTOs**

`app/src/main/java/com/nuanban/app/data/Dtos.kt`:
```kotlin
package com.nuanban.app.data

import kotlinx.serialization.Serializable

@Serializable data class RegisterRequest(val role: String, val name: String)
@Serializable data class RegisterResponse(val deviceId: String, val token: String)
@Serializable data class PairingStartResponse(val code: String)
@Serializable data class BindRequest(val code: String)
@Serializable data class BindResponse(val elderId: String)
@Serializable data class Peer(val deviceId: String, val name: String, val role: String)
@Serializable data class PeersResponse(val peers: List<Peer>)
```

- [ ] **Step 4: 实现 ApiClient**

`app/src/main/java/com/nuanban/app/data/ApiClient.kt`:
```kotlin
package com.nuanban.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ApiException(val code: Int, message: String) : Exception(message)

class ApiClient(
    private val baseUrl: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val JSON = "application/json; charset=utf-8".toMediaType()

    suspend fun register(role: String, name: String): RegisterResponse {
        val body = json.encodeToString(RegisterRequest.serializer(), RegisterRequest(role, name))
        return post("/api/devices/register", body, null, RegisterResponse.serializer())
    }

    suspend fun startPairing(elderToken: String): String {
        return post("/api/pairing/start", "{}", elderToken, PairingStartResponse.serializer()).code
    }

    suspend fun createBinding(helperToken: String, code: String): String {
        val body = json.encodeToString(BindRequest.serializer(), BindRequest(code))
        return post("/api/bindings", body, helperToken, BindResponse.serializer()).elderId
    }

    suspend fun listPeers(token: String): List<Peer> {
        return get("/api/peers", token, PeersResponse.serializer()).peers
    }

    private suspend fun <T> post(
        path: String, body: String, bearer: String?,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(baseUrl + path)
            .post(body.toRequestBody(JSON))
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        execute(req, deserializer)
    }

    private suspend fun <T> get(
        path: String, bearer: String?,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(baseUrl + path)
            .get()
            .apply { if (bearer != null) header("Authorization", "Bearer $bearer") }
            .build()
        execute(req, deserializer)
    }

    private fun <T> execute(
        req: Request, deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T {
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw ApiException(resp.code, text)
            return json.decodeFromString(deserializer, text)
        }
    }
}
```

- [ ] **Step 5: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.data.ApiClientTest"`
Expected: 5 测试全过。

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/Dtos.kt app/src/main/java/com/nuanban/app/data/ApiClient.kt app/src/test/java/com/nuanban/app/data/ApiClientTest.kt
git commit -m "feat(app): HTTP ApiClient for register/pairing/bind/peers"
```

---

## Task 4：凭据存储（Credentials.kt, DataStoreCredentialStore.kt, FakeCredentialStore）

**Files:**
- Create: `app/src/main/java/com/nuanban/app/data/Credentials.kt`
- Create: `app/src/main/java/com/nuanban/app/data/DataStoreCredentialStore.kt`
- Create: `app/src/test/java/com/nuanban/app/data/FakeCredentialStore.kt`
- Test: `app/src/test/java/com/nuanban/app/data/FakeCredentialStoreTest.kt`

- [ ] **Step 1: 写失败测试**

`app/src/test/java/com/nuanban/app/data/FakeCredentialStoreTest.kt`:
```kotlin
package com.nuanban.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FakeCredentialStoreTest {
    @Test fun starts_empty() = runBlocking {
        assertNull(FakeCredentialStore().load())
    }

    @Test fun saves_and_loads() = runBlocking {
        val store = FakeCredentialStore()
        val c = Credentials(deviceId = "d1", token = "t1", role = "elder", name = "奶奶")
        store.save(c)
        assertEquals(c, store.load())
    }

    @Test fun clear_removes() = runBlocking {
        val store = FakeCredentialStore()
        store.save(Credentials("d1", "t1", "elder", "奶奶"))
        store.clear()
        assertNull(store.load())
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.data.FakeCredentialStoreTest"`
Expected: 编译失败（未定义 Credentials/CredentialStore/FakeCredentialStore）。

- [ ] **Step 3: 实现接口 + DataStore 实现 + Fake**

`app/src/main/java/com/nuanban/app/data/Credentials.kt`:
```kotlin
package com.nuanban.app.data

data class Credentials(
    val deviceId: String,
    val token: String,
    val role: String,   // "elder" | "helper"
    val name: String,
)

interface CredentialStore {
    suspend fun load(): Credentials?
    suspend fun save(c: Credentials)
    suspend fun clear()
}
```

`app/src/main/java/com/nuanban/app/data/DataStoreCredentialStore.kt`:
```kotlin
package com.nuanban.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "nuanban_creds")

class DataStoreCredentialStore(private val context: Context) : CredentialStore {
    private val K_ID = stringPreferencesKey("deviceId")
    private val K_TOKEN = stringPreferencesKey("token")
    private val K_ROLE = stringPreferencesKey("role")
    private val K_NAME = stringPreferencesKey("name")

    override suspend fun load(): Credentials? {
        val p = context.dataStore.data.first()
        val id = p[K_ID] ?: return null
        return Credentials(id, p[K_TOKEN] ?: return null, p[K_ROLE] ?: return null, p[K_NAME] ?: "")
    }

    override suspend fun save(c: Credentials) {
        context.dataStore.edit {
            it[K_ID] = c.deviceId; it[K_TOKEN] = c.token; it[K_ROLE] = c.role; it[K_NAME] = c.name
        }
    }

    override suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}
```

`app/src/test/java/com/nuanban/app/data/FakeCredentialStore.kt`:
```kotlin
package com.nuanban.app.data

// 测试替身：内存实现，供本测试与 ViewModel 测试复用
class FakeCredentialStore(private var current: Credentials? = null) : CredentialStore {
    override suspend fun load(): Credentials? = current
    override suspend fun save(c: Credentials) { current = c }
    override suspend fun clear() { current = null }
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.data.FakeCredentialStoreTest"`
Expected: 3 测试全过。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/Credentials.kt app/src/main/java/com/nuanban/app/data/DataStoreCredentialStore.kt app/src/test/java/com/nuanban/app/data/FakeCredentialStore.kt app/src/test/java/com/nuanban/app/data/FakeCredentialStoreTest.kt
git commit -m "feat(app): credential store (interface + datastore + fake)"
```

---

## Task 5：信令客户端（SignalingClient.kt）

OkHttp WebSocket 封装：连接→自动 auth→把服务器消息转成 `Incoming` 经回调暴露；提供 send 方法。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/signaling/SignalingClient.kt`
- Test: `app/src/test/java/com/nuanban/app/signaling/SignalingClientTest.kt`

- [ ] **Step 1: 写失败测试（MockWebServer WebSocket）**

`app/src/test/java/com/nuanban/app/signaling/SignalingClientTest.kt`:
```kotlin
package com.nuanban.app.signaling

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class SignalingClientTest {
    private lateinit var server: MockWebServer

    @Before fun setup() { server = MockWebServer(); server.start() }
    @After fun teardown() { server.shutdown() }

    // MockWebServer 充当 WS 服务端：记录收到的文本、可推消息回客户端
    private fun enqueueWsServer(serverSocketHolder: Array<WebSocket?>, received: LinkedBlockingQueue<String>) {
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) { serverSocketHolder[0] = webSocket }
            override fun onMessage(webSocket: WebSocket, text: String) { received.add(text) }
        }))
    }

    @Test fun connects_sends_auth_and_surfaces_authok() {
        val serverWs = arrayOfNulls<WebSocket>(1)
        val serverGot = LinkedBlockingQueue<String>()
        enqueueWsServer(serverWs, serverGot)

        val incoming = LinkedBlockingQueue<Incoming>()
        val url = "ws://${server.hostName}:${server.port}/"
        val client = SignalingClient(url, OkHttpClient()) { incoming.add(it) }
        client.connect(deviceId = "d1", token = "t1")

        // 服务器应收到 auth
        val authMsg = serverGot.poll(2, TimeUnit.SECONDS)
        assertEquals("""{"type":"auth","deviceId":"d1","token":"t1"}""", authMsg)

        // 服务器推 auth-ok，客户端应转成 Incoming.AuthOk
        serverWs[0]!!.send("""{"type":"auth-ok"}""")
        assertEquals(Incoming.AuthOk, incoming.poll(2, TimeUnit.SECONDS))

        client.close()
    }

    @Test fun forwards_call_and_surfaces_incoming_messages() {
        val serverWs = arrayOfNulls<WebSocket>(1)
        val serverGot = LinkedBlockingQueue<String>()
        enqueueWsServer(serverWs, serverGot)

        val incoming = LinkedBlockingQueue<Incoming>()
        val url = "ws://${server.hostName}:${server.port}/"
        val client = SignalingClient(url, OkHttpClient()) { incoming.add(it) }
        client.connect("helper", "th")
        assertEquals("""{"type":"auth","deviceId":"helper","token":"th"}""", serverGot.poll(2, TimeUnit.SECONDS))

        client.send(Outgoing.Call("elder"))
        assertEquals("""{"type":"call","to":"elder"}""", serverGot.poll(2, TimeUnit.SECONDS))

        serverWs[0]!!.send("""{"type":"peer-offline","to":"elder"}""")
        assertEquals(Incoming.PeerOffline("elder"), incoming.poll(2, TimeUnit.SECONDS))

        client.close()
    }

    @Test fun ignores_unparseable_server_message() {
        val serverWs = arrayOfNulls<WebSocket>(1)
        val serverGot = LinkedBlockingQueue<String>()
        enqueueWsServer(serverWs, serverGot)
        val incoming = LinkedBlockingQueue<Incoming>()
        val client = SignalingClient("ws://${server.hostName}:${server.port}/", OkHttpClient()) { incoming.add(it) }
        client.connect("d1", "t1")
        serverGot.poll(2, TimeUnit.SECONDS) // auth
        serverWs[0]!!.send("garbage-not-json")
        // 不应崩溃，也不投递任何 Incoming（短等确认无投递）
        assertTrue(incoming.poll(500, TimeUnit.MILLISECONDS) == null)
        client.close()
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.signaling.SignalingClientTest"`
Expected: 编译失败（未定义 SignalingClient）。

- [ ] **Step 3: 实现**

`app/src/main/java/com/nuanban/app/signaling/SignalingClient.kt`:
```kotlin
package com.nuanban.app.signaling

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

// 连接 P1 信令 WebSocket：连上自动发 auth，把服务器消息转成 Incoming 经 onIncoming 回调暴露。
class SignalingClient(
    private val url: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val onIncoming: (Incoming) -> Unit,
) {
    private var ws: WebSocket? = null
    private var pendingAuth: Outgoing.Auth? = null

    fun connect(deviceId: String, token: String) {
        pendingAuth = Outgoing.Auth(deviceId, token)
        val req = Request.Builder().url(url).build()
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                pendingAuth?.let { webSocket.send(encodeOutgoing(it)) }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                parseIncoming(text)?.let(onIncoming)
            }
        })
    }

    fun send(msg: Outgoing) {
        ws?.send(encodeOutgoing(msg))
    }

    fun close() {
        ws?.close(1000, "bye")
        ws = null
    }
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.signaling.SignalingClientTest"`
Expected: 3 测试全过。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/signaling/SignalingClient.kt app/src/test/java/com/nuanban/app/signaling/SignalingClientTest.kt
git commit -m "feat(app): SignalingClient over OkHttp WebSocket with auth + incoming flow"
```

---

## Task 6：ViewModel 逻辑（RoleViewModel, ElderViewModel, HelperViewModel）

UI 无关的状态逻辑，用 fakes 做 JVM 单测。ViewModel 持有 ApiClient/CredentialStore，暴露 StateFlow。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/ui/elder/ElderViewModel.kt`
- Create: `app/src/main/java/com/nuanban/app/ui/helper/HelperViewModel.kt`
- Test: `app/src/test/java/com/nuanban/app/ui/elder/ElderViewModelTest.kt`
- Test: `app/src/test/java/com/nuanban/app/ui/helper/HelperViewModelTest.kt`

> ViewModel 不直接 new SignalingClient（依赖注入便于测试）；P2 的 ViewModel 测试聚焦注册/配对/列表逻辑。呼叫信令在 HelperViewModel 通过一个注入的 `signalingFactory` 占位，P3 接 WebRTC。为保持 P2 范围，呼叫只验证「调用 send(Call)」这一步用 fake signaling 验证。

- [ ] **Step 1: 写失败测试 — ElderViewModel**

`app/src/test/java/com/nuanban/app/ui/elder/ElderViewModelTest.kt`:
```kotlin
package com.nuanban.app.ui.elder

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.pairing.PairingPayload
import com.nuanban.app.ui.FakeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ElderViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun ensureRegistered_registers_when_empty_and_persists() = runTest(dispatcher) {
        val store = FakeCredentialStore()
        val api = FakeApi(registerResult = Credentials("d1", "t1", "elder", "奶奶"))
        val vm = ElderViewModel(api, store)

        vm.ensureRegistered("奶奶")
        advanceUntilIdle()

        assertEquals("d1", store.load()!!.deviceId)
        assertEquals("elder", store.load()!!.role)
    }

    @Test fun startPairing_produces_qr_payload() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-elder", "t-elder", "elder", "奶奶"))
        val api = FakeApi(pairingCode = "ABC234")
        val vm = ElderViewModel(api, store)

        vm.startPairing()
        advanceUntilIdle()

        val qr = vm.state.value.qrPayload
        assertEquals(PairingPayload.encode("d-elder", "ABC234"), qr)
    }
}
```

> 该测试需要一个 `FakeApi`（实现 ViewModel 依赖的接口）。在 Task 6 引入 `ElderApi`/`HelperApi` 接口抽象（由 ApiClient 实现），并在测试源放 `FakeApi`。见 Step 3。

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.ui.elder.ElderViewModelTest"`
Expected: 编译失败。

- [ ] **Step 3: 实现 ViewModel + API 抽象**

先给 ApiClient 抽一层接口便于注入测试。`app/src/main/java/com/nuanban/app/data/ApiPorts.kt`:
```kotlin
package com.nuanban.app.data

// ViewModel 依赖的窄接口，便于测试替身
interface ElderApi {
    suspend fun register(role: String, name: String): RegisterResponse
    suspend fun startPairing(elderToken: String): String
}
interface HelperApi {
    suspend fun register(role: String, name: String): RegisterResponse
    suspend fun createBinding(helperToken: String, code: String): String
    suspend fun listPeers(token: String): List<Peer>
}
```
让 `ApiClient` 实现这两个接口（在 `ApiClient.kt` 类声明改为 `class ApiClient(...) : ElderApi, HelperApi`，方法签名已匹配，加 `override`）。

`app/src/main/java/com/nuanban/app/ui/elder/ElderViewModel.kt`:
```kotlin
package com.nuanban.app.ui.elder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.Credentials
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.ElderApi
import com.nuanban.app.pairing.PairingPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ElderUiState(
    val deviceId: String? = null,
    val qrPayload: String? = null,
    val error: String? = null,
)

class ElderViewModel(
    private val api: ElderApi,
    private val store: CredentialStore,
) : ViewModel() {
    private val _state = MutableStateFlow(ElderUiState())
    val state: StateFlow<ElderUiState> = _state.asStateFlow()

    fun ensureRegistered(name: String) {
        viewModelScope.launch {
            val existing = store.load()
            if (existing != null && existing.role == "elder") {
                _state.value = _state.value.copy(deviceId = existing.deviceId)
                return@launch
            }
            try {
                val r = api.register("elder", name)
                store.save(Credentials(r.deviceId, r.token, "elder", name))
                _state.value = _state.value.copy(deviceId = r.deviceId)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun startPairing() {
        viewModelScope.launch {
            val c = store.load() ?: run {
                _state.value = _state.value.copy(error = "未注册"); return@launch
            }
            try {
                val code = api.startPairing(c.token)
                _state.value = _state.value.copy(qrPayload = PairingPayload.encode(c.deviceId, code))
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }
}
```

`app/src/main/java/com/nuanban/app/ui/helper/HelperViewModel.kt`:
```kotlin
package com.nuanban.app.ui.helper

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuanban.app.data.Credentials
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.HelperApi
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.PairingPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HelperUiState(
    val deviceId: String? = null,
    val peers: List<Peer> = emptyList(),
    val lastBoundElderId: String? = null,
    val error: String? = null,
)

class HelperViewModel(
    private val api: HelperApi,
    private val store: CredentialStore,
) : ViewModel() {
    private val _state = MutableStateFlow(HelperUiState())
    val state: StateFlow<HelperUiState> = _state.asStateFlow()

    fun ensureRegistered(name: String) {
        viewModelScope.launch {
            val existing = store.load()
            if (existing != null && existing.role == "helper") {
                _state.value = _state.value.copy(deviceId = existing.deviceId)
                refreshPeers(); return@launch
            }
            try {
                val r = api.register("helper", name)
                store.save(Credentials(r.deviceId, r.token, "helper", name))
                _state.value = _state.value.copy(deviceId = r.deviceId)
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    // 扫码结果 → 解析 → 绑定 → 刷新列表
    fun onScanned(raw: String) {
        val payload = PairingPayload.decode(raw) ?: run {
            _state.value = _state.value.copy(error = "二维码无效"); return
        }
        viewModelScope.launch {
            val c = store.load() ?: run { _state.value = _state.value.copy(error = "未注册"); return@launch }
            try {
                val elderId = api.createBinding(c.token, payload.code)
                _state.value = _state.value.copy(lastBoundElderId = elderId)
                refreshPeers()
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }

    fun refreshPeers() {
        viewModelScope.launch {
            val c = store.load() ?: return@launch
            try {
                _state.value = _state.value.copy(peers = api.listPeers(c.token))
            } catch (e: Exception) {
                _state.value = _state.value.copy(error = e.message)
            }
        }
    }
}
```

测试替身 `app/src/test/java/com/nuanban/app/ui/FakeApi.kt`:
```kotlin
package com.nuanban.app.ui

import com.nuanban.app.data.*

class FakeApi(
    private val registerResult: Credentials? = null,
    private val pairingCode: String = "CODE00",
    private val bindElderId: String = "elder-x",
    private val peersResult: List<Peer> = emptyList(),
) : ElderApi, HelperApi {
    var lastBindCode: String? = null
    override suspend fun register(role: String, name: String): RegisterResponse {
        val c = registerResult ?: Credentials("dev-$role", "tok-$role", role, name)
        return RegisterResponse(c.deviceId, c.token)
    }
    override suspend fun startPairing(elderToken: String): String = pairingCode
    override suspend fun createBinding(helperToken: String, code: String): String {
        lastBindCode = code; return bindElderId
    }
    override suspend fun listPeers(token: String): List<Peer> = peersResult
}
```
> `FakeApi` 放在 `com.nuanban.app.ui` 包；ElderViewModelTest 与 HelperViewModelTest 均 `import com.nuanban.app.ui.FakeApi`（已写在各自测试顶部）。

- [ ] **Step 4: 写 HelperViewModel 测试**

`app/src/test/java/com/nuanban/app/ui/helper/HelperViewModelTest.kt`:
```kotlin
package com.nuanban.app.ui.helper

import com.nuanban.app.data.Credentials
import com.nuanban.app.data.FakeCredentialStore
import com.nuanban.app.data.Peer
import com.nuanban.app.pairing.PairingPayload
import com.nuanban.app.ui.FakeApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HelperViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun onScanned_binds_and_refreshes_peers() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val api = FakeApi(bindElderId = "elder-77", peersResult = listOf(Peer("elder-77", "奶奶", "elder")))
        val vm = HelperViewModel(api, store)

        vm.onScanned(PairingPayload.encode("elder-77", "ABC234"))
        advanceUntilIdle()

        assertEquals("ABC234", api.lastBindCode)
        assertEquals("elder-77", vm.state.value.lastBoundElderId)
        assertEquals(listOf(Peer("elder-77", "奶奶", "elder")), vm.state.value.peers)
    }

    @Test fun onScanned_rejects_bad_qr() = runTest(dispatcher) {
        val store = FakeCredentialStore(Credentials("d-h", "t-h", "helper", "儿子"))
        val vm = HelperViewModel(FakeApi(), store)
        vm.onScanned("https://evil.example")
        advanceUntilIdle()
        assertEquals("二维码无效", vm.state.value.error)
    }
}
```

- [ ] **Step 5: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.ui.*"`
Expected: ElderViewModelTest 2 + HelperViewModelTest 2 全过。

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/nuanban/app/data/ApiPorts.kt app/src/main/java/com/nuanban/app/data/ApiClient.kt app/src/main/java/com/nuanban/app/ui/ app/src/test/java/com/nuanban/app/ui/
git commit -m "feat(app): role/elder/helper viewmodels with register+pairing+peers logic"
```

---

## Task 7：Compose UI + 扫码 + 装配（屏幕、AppNav、AppContainer、MainActivity）

真机/手动验证为主（编译必须过）。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/ui/role/RoleScreen.kt`
- Create: `app/src/main/java/com/nuanban/app/ui/elder/ElderHomeScreen.kt`
- Create: `app/src/main/java/com/nuanban/app/ui/helper/HelperHomeScreen.kt`
- Create: `app/src/main/java/com/nuanban/app/ui/AppNav.kt`
- Create: `app/src/main/java/com/nuanban/app/ui/QrCodec.kt`（生成二维码 Bitmap）
- Modify: `app/src/main/java/com/nuanban/app/AppContainer.kt`（装配 api/store）
- Modify: `app/src/main/java/com/nuanban/app/MainActivity.kt`（挂 AppNav）

- [ ] **Step 1: 二维码生成工具**

`app/src/main/java/com/nuanban/app/ui/QrCodec.kt`:
```kotlin
package com.nuanban.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

fun generateQrBitmap(content: String, size: Int = 720): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) {
        bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
    }
    return bmp
}
```

- [ ] **Step 2: AppContainer 装配**

替换 `AppContainer.kt`:
```kotlin
package com.nuanban.app

import android.content.Context
import com.nuanban.app.data.ApiClient
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.data.DataStoreCredentialStore

class AppContainer(appContext: Context) {
    val backendHttp: String = BuildConfig.BACKEND_HTTP
    val backendWs: String = BuildConfig.BACKEND_WS
    val api: ApiClient = ApiClient(backendHttp)
    val credentialStore: CredentialStore = DataStoreCredentialStore(appContext)
}
```

- [ ] **Step 3: RoleScreen（超大按钮）**

`app/src/main/java/com/nuanban/app/ui/role/RoleScreen.kt`:
```kotlin
package com.nuanban.app.ui.role

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RoleScreen(onChoose: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("暖伴", fontSize = 40.sp)
        Button(onClick = { onChoose("elder") }, modifier = Modifier.fillMaxWidth().height(96.dp)) {
            Text("我是老人（被帮助）", fontSize = 26.sp)
        }
        Button(onClick = { onChoose("helper") }, modifier = Modifier.fillMaxWidth().height(96.dp)) {
            Text("我帮别人", fontSize = 26.sp)
        }
    }
}
```

- [ ] **Step 4: ElderHomeScreen（显示二维码 + 大字提示）**

`app/src/main/java/com/nuanban/app/ui/elder/ElderHomeScreen.kt`:
```kotlin
package com.nuanban.app.ui.elder

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuanban.app.ui.generateQrBitmap

@Composable
fun ElderHomeScreen(vm: ElderViewModel) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.ensureRegistered("家里老人") }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("让孩子扫这个码", fontSize = 28.sp)
        val qr = state.qrPayload
        if (qr != null) {
            Image(generateQrBitmap(qr).asImageBitmap(), contentDescription = "配对二维码",
                modifier = Modifier.size(280.dp))
        } else {
            Button(onClick = { vm.startPairing() }, modifier = Modifier.height(88.dp)) {
                Text("生成配对码", fontSize = 24.sp)
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 18.sp) }
    }
}
```

- [ ] **Step 5: HelperHomeScreen（扫码 + 列表）**

扫码用 zxing-android-embedded 的 `ScanContract`。

`app/src/main/java/com/nuanban/app/ui/helper/HelperHomeScreen.kt`:
```kotlin
package com.nuanban.app.ui.helper

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun HelperHomeScreen(vm: HelperViewModel) {
    val state by vm.state.collectAsState()
    LaunchedEffect(Unit) { vm.ensureRegistered("我") }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { vm.onScanned(it) }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("我家的人", fontSize = 28.sp)
        Button(
            onClick = {
                scanLauncher.launch(ScanOptions().setOrientationLocked(false).setPrompt("对准老人手机上的码"))
            },
            modifier = Modifier.fillMaxWidth().height(80.dp)
        ) { Text("扫码绑定老人", fontSize = 22.sp) }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.peers) { p ->
                Button(onClick = { /* P3: 发起呼叫 */ }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                    Text("帮 ${p.name}", fontSize = 22.sp)
                }
            }
        }
        state.error?.let { Text("出错：$it", fontSize = 18.sp) }
    }
}
```

- [ ] **Step 6: AppNav（按角色切屏）**

`app/src/main/java/com/nuanban/app/ui/AppNav.kt`:
```kotlin
package com.nuanban.app.ui

import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import com.nuanban.app.AppContainer
import com.nuanban.app.data.ApiClient
import com.nuanban.app.data.CredentialStore
import com.nuanban.app.ui.elder.ElderHomeScreen
import com.nuanban.app.ui.elder.ElderViewModel
import com.nuanban.app.ui.helper.HelperHomeScreen
import com.nuanban.app.ui.helper.HelperViewModel
import com.nuanban.app.ui.role.RoleScreen

@Suppress("UNCHECKED_CAST")
private class VMFactory(
    private val api: ApiClient,
    private val store: CredentialStore,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ElderViewModel::class.java) -> ElderViewModel(api, store) as T
        modelClass.isAssignableFrom(HelperViewModel::class.java) -> HelperViewModel(api, store) as T
        else -> throw IllegalArgumentException("unknown vm $modelClass")
    }
}

@Composable
fun AppNav(container: AppContainer) {
    var role by remember { mutableStateOf<String?>(null) }
    val factory = remember { VMFactory(container.api, container.credentialStore) }

    when (role) {
        "elder" -> ElderHomeScreen(viewModel(factory = factory))
        "helper" -> HelperHomeScreen(viewModel(factory = factory))
        else -> RoleScreen(onChoose = { role = it })
    }
}
```

- [ ] **Step 7: MainActivity 挂 AppNav**

替换 `MainActivity.kt`:
```kotlin
package com.nuanban.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.nuanban.app.ui.AppNav

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as NuanbanApp).container
        setContent {
            MaterialTheme {
                Surface { AppNav(container) }
            }
        }
    }
}
```

- [ ] **Step 8: 编译 + 全量单测**

Run（仓库根）：
```
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```
Expected: 两者 BUILD SUCCESSFUL；单测合计 12+4+5+3+3+4=31 通过。

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/nuanban/app/ui/ app/src/main/java/com/nuanban/app/AppContainer.kt app/src/main/java/com/nuanban/app/MainActivity.kt
git commit -m "feat(app): compose UI (role/elder/helper), QR gen, scan, wiring"
```

---

## Task 8：端到端手动验证（模拟器 + P1 后端）

无新代码，验证整链路。

- [ ] **Step 1: 起 P1 后端**

Run（`server/`）：`npm run dev`（监听 :8080）。

- [ ] **Step 2: 起模拟器装 APK**

Run（仓库根）：
```
.\gradlew.bat :app:installDebug
```
（需已建一个 AVD 并启动；或 Android Studio 里 Run。模拟器访问宿主机后端走 `10.0.2.2:8080`，已配在 BuildConfig。）

- [ ] **Step 3: 走一遍流程**

- 开 app → 选「我是老人」→ 自动注册 → 点「生成配对码」→ 出二维码
- 在第二个模拟器/设备（或同一台切角色，需清数据重选）→ 选「我帮别人」→ 注册 → 扫码（模拟器扫码可用 Extended Controls 注入图片，或真机实扫）→ 绑定成功 → 列表出现「帮 家里老人」
- 后端日志可见 register / pairing / bindings 调用

Expected：儿女端列表显示已绑定老人。绑定关系在后端 SQLite 落库。
> 备注：两台模拟器互扫不便，真机双机最顺。本步骤为手动验收，非自动化。

- [ ] **Step 4: 记录结果**

把验证截图/结论记入 PR 或提交说明。无代码提交（若调了 AVD/文档可提交说明）。

---

## 完成判据（P2 Done）

- [ ] `:app:assembleDebug` 成功产出 debug APK
- [ ] `:app:testDebugUnitTest` 全绿（约 31 个 JVM 单测：signaling 消息 12 + pairing 4 + api 5 + creds 3 + signalingClient 3 + viewmodels 4）
- [ ] 选角色 → 老人注册+出二维码 → 儿女注册+扫码+绑定+列表 手动跑通（连真实 P1 后端）
- [ ] 信令客户端能连 P1、完成 auth、收发 call/incoming-call（单测覆盖；真机连通在 P3 随音视频一起验）

P2 完成后写 **P3（WebRTC 音视频 + 远程控制）**：老人端 MediaProjection 录屏 + AccessibilityService 注入、儿女端看屏+控制、双向语音，复用本 P2 的 SignalingClient 交换 SDP/ICE。
