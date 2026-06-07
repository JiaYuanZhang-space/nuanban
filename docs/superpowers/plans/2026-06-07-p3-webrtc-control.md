# 暖伴 P3：WebRTC 音视频 + 远程控制 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 打通暖伴三大核心功能：儿女发起 → 老人响铃接听 → 老人录屏画面实时传给儿女（远程查看）→ 儿女在画面上点/划/输入，老人端无障碍执行（远程控制）→ 全程双向语音。复用 P2 的 `SignalingClient` 交换 SDP/ICE。

**Architecture:** WebRTC P2P。老人端（callee）接听后开 `MediaProjection` 录屏 → 作为视频轨；双方各加麦克风音频轨；老人端创建 `DataChannel("control")` 传控制命令。儿女端（caller）渲染远端视频、采集触摸→控制命令经 DataChannel 发回。所有 SDP/ICE 经 P1 信令服务器中转。老人端用前台服务（FGS type mediaProjection）承载会话；控制注入用 `AccessibilityService` 的 `dispatchGesture` / `ACTION_SET_TEXT` / 全局动作。

**Tech Stack（基于 P2 实测环境）:** Kotlin 2.2.10, Compose, AGP 9.2.1 / Gradle 9.4.1, minSdk 26 / compileSdk 36。新增 **`io.getstream:stream-webrtc-android:1.3.8`**（libwebrtc 预编译，包 `org.webrtc`）。复用 P2：`SignalingClient`、`Outgoing/Incoming`（含 Offer/Answer/Ice）、`CredentialStore`、ViewModel 模式。

**仓库 / 环境:** 根 `D:\AI-project\nuanban`（ASCII 路径，见 [[nuanban-ascii-path]] 注意事项）。gradle 命令在根跑 `.\gradlew.bat`，先内联 `$env:JAVA_HOME='D:\MySoft\Environment\jdk\JDK17'; $env:ANDROID_HOME='C:\Users\48605\AppData\Local\Android\Sdk'`。先建分支 `p3-webrtc`。

## 验证现实（重要）

P3 绝大多数是 Android 框架 / WebRTC，**无法在 JVM 单测覆盖**：
- **能 TDD（纯 Kotlin JVM 单测）：** 控制命令协议（ControlCommand encode/parse）、坐标归一化映射。→ Task 1、Task 2。
- **只能编译绿 + 真机手动验：** WebRtcSession、ScreenCapturer、CallService、ControlInjector(AccessibilityService)、响铃/接听 UI、儿女通话屏。这些任务的"验证"= `assembleDebug` 通过 + 真机走查清单。**两台真机最佳**（荣耀30 当老人端 + 任意安卓当儿女端）；模拟器测不了 MediaProjection/无障碍/真实音视频。

每个真机任务给完整代码 + 真机走查步骤，不写假单测。

---

## 文件结构

```
app/src/main/java/com/nuanban/app/
├─ rtc/
│  ├─ ControlCommand.kt          控制命令 sealed + encode/parse（纯，TDD）
│  ├─ Coordinates.kt             归一化↔像素（纯，TDD）
│  ├─ WebRtcSession.kt           PeerConnection 封装：offer/answer/ice/tracks/datachannel
│  └─ RtcFactory.kt              PeerConnectionFactory 单例 + EglBase
├─ elder/
│  ├─ CallService.kt             前台服务(FGS mediaProjection)，承载老人端会话
│  ├─ ScreenCapturer.kt          MediaProjection → VideoTrack
│  ├─ ControlInjectorService.kt  AccessibilityService，执行控制命令
│  ├─ ControlBus.kt              进程内单例，把收到的命令送给无障碍服务
│  └─ IncomingCallActivity.kt    满屏大字响铃/接听
├─ helper/
│  └─ CallActivity.kt            渲染远端视频 + 触摸采集 + 查看/控制开关 + 语音
├─ ui/helper/HelperHomeScreen.kt 改：列表项点击 → 发起呼叫
└─ data/ (P2 既有)

app/src/test/java/com/nuanban/app/rtc/
├─ ControlCommandTest.kt
└─ CoordinatesTest.kt
```

---

## 控制命令协议（贯穿，先定）

JSON（经 WebRTC DataChannel）。坐标归一化 0..1，与分辨率无关；老人端按实际屏幕尺寸还原。

```
{ "t":"tap",   "x":0.5, "y":0.3 }
{ "t":"swipe", "x1":0.5,"y1":0.8, "x2":0.5,"y2":0.2, "ms":300 }
{ "t":"text",  "v":"你好" }
{ "t":"key",   "v":"back" }     // back | home
```

---

## Task 0：WebRTC 依赖 + 权限 + Factory 冒烟

**Files:**
- Modify: `gradle/libs.versions.toml`（加 webrtc）
- Modify: `app/build.gradle.kts`（加依赖）
- Modify: `app/src/main/AndroidManifest.xml`（权限 + 服务声明）
- Create: `app/src/main/java/com/nuanban/app/rtc/RtcFactory.kt`

- [ ] **Step 1: libs.versions.toml 加 webrtc**

`[versions]` 加：`webrtc = "1.3.8"`
`[libraries]` 加：
```toml
stream-webrtc = { group = "io.getstream", name = "stream-webrtc-android", version.ref = "webrtc" }
```

- [ ] **Step 2: app/build.gradle.kts 加依赖**

`dependencies {}` 加：
```kotlin
    implementation(libs.stream.webrtc)
```

- [ ] **Step 3: AndroidManifest 加权限 + 服务**

在 `<manifest>` 顶部 uses-permission 区加：
```xml
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
```
在 `<application>` 内加（CallService、无障碍服务、两个 Activity）：
```xml
        <service
            android:name=".elder.CallService"
            android:exported="false"
            android:foregroundServiceType="mediaProjection" />

        <service
            android:name=".elder.ControlInjectorService"
            android:exported="false"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_config" />
        </service>

        <activity android:name=".elder.IncomingCallActivity"
            android:exported="false"
            android:showWhenLocked="true"
            android:turnScreenOn="true" />

        <activity android:name=".helper.CallActivity" android:exported="false" />
```
新建 `app/src/main/res/xml/accessibility_config.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeAllMask"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:canPerformGestures="true"
    android:canRetrieveWindowContent="true"
    android:description="@string/accessibility_desc"
    android:notificationTimeout="100" />
```
`res/values/strings.xml` 加：
```xml
    <string name="accessibility_desc">暖伴用于在你同意后，让家人远程帮你操作手机</string>
```

- [ ] **Step 4: RtcFactory.kt（PeerConnectionFactory 单例）**

`app/src/main/java/com/nuanban/app/rtc/RtcFactory.kt`:
```kotlin
package com.nuanban.app.rtc

import android.content.Context
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory

// 全局 WebRTC 工厂 + EglBase（视频渲染共享上下文）。
object RtcFactory {
    lateinit var eglBase: EglBase
        private set
    lateinit var factory: PeerConnectionFactory
        private set
    private var inited = false

    fun init(appContext: Context) {
        if (inited) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .createInitializationOptions()
        )
        eglBase = EglBase.create()
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
        inited = true
    }
}
```
并在 `NuanbanApp.onCreate()` 末尾加 `RtcFactory.init(this)`（修改 `NuanbanApp.kt`：在 `container = AppContainer(this)` 后加一行 `com.nuanban.app.rtc.RtcFactory.init(this)`）。

- [ ] **Step 5: 编译验证**

Run（根，内联 env）：`.\gradlew.bat :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL，APK 产出。webrtc aar 首次下载需时间。
若 `stream-webrtc-android:1.3.8` 解析失败，到 mavenCentral 查最新 1.3.x 版本号替换（库在 mavenCentral）。记录所改版本。

- [ ] **Step 6: Commit**

```bash
git add gradle/libs.versions.toml app/build.gradle.kts app/src/main/AndroidManifest.xml app/src/main/res/xml/accessibility_config.xml app/src/main/res/values/strings.xml app/src/main/java/com/nuanban/app/rtc/RtcFactory.kt app/src/main/java/com/nuanban/app/NuanbanApp.kt
git commit -m "chore(app): add webrtc dep, media/accessibility permissions, RtcFactory"
```

---

## Task 1：控制命令协议（ControlCommand.kt）

纯 Kotlin，TDD。用 org.json（测试已配 org.json + isReturnDefaultValues，见 P2 Task 1）。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/rtc/ControlCommand.kt`
- Test: `app/src/test/java/com/nuanban/app/rtc/ControlCommandTest.kt`

- [ ] **Step 1: 写失败测试**

`app/src/test/java/com/nuanban/app/rtc/ControlCommandTest.kt`:
```kotlin
package com.nuanban.app.rtc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlCommandTest {
    @Test fun tap_round_trips() {
        val c = ControlCommand.Tap(0.5, 0.3)
        assertEquals(c, parseControl(encodeControl(c)))
        assertEquals("""{"t":"tap","x":0.5,"y":0.3}""", encodeControl(c))
    }
    @Test fun swipe_round_trips() {
        val c = ControlCommand.Swipe(0.1, 0.2, 0.3, 0.4, 250)
        assertEquals(c, parseControl(encodeControl(c)))
    }
    @Test fun text_round_trips() {
        val c = ControlCommand.Text("你好")
        assertEquals(c, parseControl(encodeControl(c)))
    }
    @Test fun key_round_trips() {
        assertEquals(ControlCommand.Key("back"), parseControl(encodeControl(ControlCommand.Key("back"))))
        assertEquals(ControlCommand.Key("home"), parseControl(encodeControl(ControlCommand.Key("home"))))
    }
    @Test fun parse_rejects_garbage() {
        assertNull(parseControl("not json"))
        assertNull(parseControl("""{"t":"weird"}"""))
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.rtc.ControlCommandTest" --console=plain`
Expected: 编译失败。

- [ ] **Step 3: 实现**

`app/src/main/java/com/nuanban/app/rtc/ControlCommand.kt`:
```kotlin
package com.nuanban.app.rtc

import org.json.JSONObject

sealed interface ControlCommand {
    data class Tap(val x: Double, val y: Double) : ControlCommand
    data class Swipe(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val ms: Int) : ControlCommand
    data class Text(val v: String) : ControlCommand
    data class Key(val v: String) : ControlCommand   // "back" | "home"
}

fun encodeControl(c: ControlCommand): String = when (c) {
    is ControlCommand.Tap -> """{"t":"tap","x":${c.x},"y":${c.y}}"""
    is ControlCommand.Swipe -> """{"t":"swipe","x1":${c.x1},"y1":${c.y1},"x2":${c.x2},"y2":${c.y2},"ms":${c.ms}}"""
    is ControlCommand.Text -> JSONObject().put("t", "text").put("v", c.v).toString()
    is ControlCommand.Key -> JSONObject().put("t", "key").put("v", c.v).toString()
}

fun parseControl(raw: String): ControlCommand? {
    val o = try { JSONObject(raw) } catch (e: Exception) { return null }
    return when (o.optString("t")) {
        "tap" -> ControlCommand.Tap(o.optDouble("x"), o.optDouble("y"))
        "swipe" -> ControlCommand.Swipe(
            o.optDouble("x1"), o.optDouble("y1"), o.optDouble("x2"), o.optDouble("y2"), o.optInt("ms")
        )
        "text" -> ControlCommand.Text(o.optString("v"))
        "key" -> ControlCommand.Key(o.optString("v"))
        else -> null
    }
}
```
> `Tap` 用字符串拼装以保证 `0.5` 不被 JSONObject 渲染成 `0.5`/`0.50` 偏差，匹配测试断言。

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.rtc.ControlCommandTest" --console=plain`
Expected: 5 测试过。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/rtc/ControlCommand.kt app/src/test/java/com/nuanban/app/rtc/ControlCommandTest.kt
git commit -m "feat(rtc): control command protocol encode/parse"
```

---

## Task 2：坐标映射（Coordinates.kt）

纯 Kotlin，TDD。归一化 0..1 ↔ 实际像素。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/rtc/Coordinates.kt`
- Test: `app/src/test/java/com/nuanban/app/rtc/CoordinatesTest.kt`

- [ ] **Step 1: 写失败测试**

`app/src/test/java/com/nuanban/app/rtc/CoordinatesTest.kt`:
```kotlin
package com.nuanban.app.rtc

import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinatesTest {
    @Test fun denormalize_maps_to_pixels() {
        assertEquals(540f, denormX(0.5, 1080), 0.001f)
        assertEquals(1200f, denormY(0.5, 2400), 0.001f)
        assertEquals(0f, denormX(0.0, 1080), 0.001f)
        assertEquals(1080f, denormX(1.0, 1080), 0.001f)
    }
    @Test fun normalize_maps_to_unit() {
        assertEquals(0.5, normX(540f, 1080), 0.0001)
        assertEquals(0.25, normY(600f, 2400), 0.0001)
    }
    @Test fun clamps_out_of_range() {
        assertEquals(1080f, denormX(1.5, 1080), 0.001f)   // 超界夹到边
        assertEquals(0f, denormX(-0.2, 1080), 0.001f)
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.rtc.CoordinatesTest" --console=plain`
Expected: 编译失败。

- [ ] **Step 3: 实现**

`app/src/main/java/com/nuanban/app/rtc/Coordinates.kt`:
```kotlin
package com.nuanban.app.rtc

private fun clamp01(v: Double): Double = if (v < 0.0) 0.0 else if (v > 1.0) 1.0 else v

fun denormX(x: Double, widthPx: Int): Float = (clamp01(x) * widthPx).toFloat()
fun denormY(y: Double, heightPx: Int): Float = (clamp01(y) * heightPx).toFloat()

fun normX(px: Float, widthPx: Int): Double = if (widthPx == 0) 0.0 else (px / widthPx).toDouble()
fun normY(px: Float, heightPx: Int): Double = if (heightPx == 0) 0.0 else (px / heightPx).toDouble()
```

- [ ] **Step 4: 跑测试确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.nuanban.app.rtc.CoordinatesTest" --console=plain`
Expected: 3 测试过。然后跑全量 `.\gradlew.bat :app:testDebugUnitTest --console=plain`（应 29 + 5 + 3 = 37）。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/rtc/Coordinates.kt app/src/test/java/com/nuanban/app/rtc/CoordinatesTest.kt
git commit -m "feat(rtc): normalized<->pixel coordinate mapping"
```

---

## Task 3：WebRtcSession（PeerConnection 封装）

把 PeerConnection、轨道、DataChannel、SDP/ICE 经 `SignalingClient` 收发粘起来。device 验证为主；本任务只编译 + 接线，真机连通在 Task 6/7 验。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/rtc/WebRtcSession.kt`

- [ ] **Step 1: 实现 WebRtcSession**

`app/src/main/java/com/nuanban/app/rtc/WebRtcSession.kt`:
```kotlin
package com.nuanban.app.rtc

import com.nuanban.app.signaling.Incoming
import com.nuanban.app.signaling.Outgoing
import com.nuanban.app.signaling.SignalingClient
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnection.IceServer
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * 一次通话的 WebRTC 会话。
 * @param peerId 对端 deviceId（信令转发目标）
 * @param signaling 已 auth 的信令客户端（offer/answer/ice 经它）
 * @param iceServers STUN/TURN 列表
 * @param onRemoteVideo 收到远端视频轨（儿女端用来渲染）
 * @param onControl 收到 DataChannel 控制命令（老人端用来注入）
 */
class WebRtcSession(
    private val peerId: String,
    private val signaling: SignalingClient,
    iceServers: List<IceServer>,
    private val onRemoteVideo: (VideoTrack) -> Unit = {},
    private val onControl: (ControlCommand) -> Unit = {},
) {
    private val pc: PeerConnection
    private var controlChannel: DataChannel? = null

    init {
        val cfg = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        pc = RtcFactory.factory.createPeerConnection(cfg, object : PeerConnection.Observer {
            override fun onIceCandidate(c: IceCandidate) {
                signaling.send(Outgoing.Ice(peerId, iceToJson(c)))
            }
            override fun onTrack(transceiver: RtpTransceiver) {
                val track = transceiver.receiver.track()
                if (track is VideoTrack) onRemoteVideo(track)
            }
            override fun onDataChannel(dc: DataChannel) {
                controlChannel = dc
                dc.registerObserver(controlObserver(dc))
            }
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
            override fun onConnectionChange(s: PeerConnection.PeerConnectionState) {}
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
            override fun onAddStream(p0: org.webrtc.MediaStream?) {}
            override fun onRemoveStream(p0: org.webrtc.MediaStream?) {}
            override fun onRenegotiationNeeded() {}
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
        }) ?: error("createPeerConnection returned null")
    }

    fun addLocalAudio(track: AudioTrack) { pc.addTrack(track, listOf("nuanban")) }
    fun addLocalVideo(track: VideoTrack) { pc.addTrack(track, listOf("nuanban")) }

    // 老人端（offerer）建控制通道；儿女端经 onDataChannel 收
    fun createControlChannel() {
        val dc = pc.createDataChannel("control", DataChannel.Init())
        controlChannel = dc
        dc.registerObserver(controlObserver(dc))
    }

    fun sendControl(cmd: ControlCommand) {
        val dc = controlChannel ?: return
        val bytes = encodeControl(cmd).toByteArray(StandardCharsets.UTF_8)
        dc.send(DataChannel.Buffer(ByteBuffer.wrap(bytes), false))
    }

    // 主叫流程：创建 offer 并发出
    fun createOffer() {
        pc.createOffer(object : SimpleSdp() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(SimpleSdp(), sdp)
                signaling.send(Outgoing.Offer(peerId, sdp.description))
            }
        }, MediaConstraints())
    }

    fun onRemoteOffer(sdp: String) {
        pc.setRemoteDescription(object : SimpleSdp() {
            override fun onSetSuccess() {
                pc.createAnswer(object : SimpleSdp() {
                    override fun onCreateSuccess(answer: SessionDescription) {
                        pc.setLocalDescription(SimpleSdp(), answer)
                        signaling.send(Outgoing.Answer(peerId, answer.description))
                    }
                }, MediaConstraints())
            }
        }, SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    fun onRemoteAnswer(sdp: String) {
        pc.setRemoteDescription(SimpleSdp(), SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    fun onRemoteIce(json: String) {
        jsonToIce(json)?.let { pc.addIceCandidate(it) }
    }

    fun close() {
        controlChannel?.close()
        pc.close()
    }

    private fun controlObserver(dc: DataChannel) = object : DataChannel.Observer {
        override fun onMessage(buffer: DataChannel.Buffer) {
            val bytes = ByteArray(buffer.data.remaining())
            buffer.data.get(bytes)
            parseControl(String(bytes, StandardCharsets.UTF_8))?.let(onControl)
        }
        override fun onBufferedAmountChange(p0: Long) {}
        override fun onStateChange() {}
    }

    companion object {
        // ICE 候选 ↔ JSON（与 P1 透传的 candidate 对象一致）
        fun iceToJson(c: IceCandidate): String =
            org.json.JSONObject()
                .put("candidate", c.sdp).put("sdpMid", c.sdpMid).put("sdpMLineIndex", c.sdpMLineIndex)
                .toString()

        fun jsonToIce(json: String): IceCandidate? = try {
            val o = org.json.JSONObject(json)
            IceCandidate(o.getString("sdpMid"), o.getInt("sdpMLineIndex"), o.getString("candidate"))
        } catch (e: Exception) { null }
    }
}

// SdpObserver 空实现，便于只覆盖需要的回调
open class SimpleSdp : SdpObserver {
    override fun onCreateSuccess(p0: SessionDescription?) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(p0: String?) {}
    override fun onSetFailure(p0: String?) {}
}
```

- [ ] **Step 2: 编译验证**

Run: `.\gradlew.bat :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL。若 `org.webrtc` API 名有出入（stream-webrtc 版本差异，如 `RtpTransceiver`/`addTrack` 签名），按编译器报错最小调整，记录改动。

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/com/nuanban/app/rtc/WebRtcSession.kt
git commit -m "feat(rtc): WebRtcSession wrapping PeerConnection + datachannel + signaling glue"
```

---

## Task 4：老人端录屏 + 前台服务（ScreenCapturer.kt, CallService.kt, ControlBus.kt）

**Files:**
- Create: `app/src/main/java/com/nuanban/app/elder/ControlBus.kt`
- Create: `app/src/main/java/com/nuanban/app/elder/CallService.kt`
- Create: `app/src/main/java/com/nuanban/app/elder/ScreenCapturer.kt`

- [ ] **Step 1: ControlBus（无障碍服务 ← 会话 的进程内桥）**

`app/src/main/java/com/nuanban/app/elder/ControlBus.kt`:
```kotlin
package com.nuanban.app.elder

import com.nuanban.app.rtc.ControlCommand

// 会话收到的控制命令 → 无障碍服务。两者不同生命周期，用单例桥接。
object ControlBus {
    @Volatile var injector: ((ControlCommand) -> Unit)? = null
    fun dispatch(cmd: ControlCommand) { injector?.invoke(cmd) }
}
```

- [ ] **Step 2: ScreenCapturer（MediaProjection → VideoTrack）**

`app/src/main/java/com/nuanban/app/elder/ScreenCapturer.kt`:
```kotlin
package com.nuanban.app.elder

import android.content.Context
import android.content.Intent
import android.util.DisplayMetrics
import android.view.WindowManager
import com.nuanban.app.rtc.RtcFactory
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

// 用 MediaProjection 授权 Intent 创建录屏 VideoTrack。
class ScreenCapturer(private val context: Context) {
    private var capturer: ScreenCapturerAndroid? = null
    private var source: VideoSource? = null
    private var helper: SurfaceTextureHelper? = null

    fun start(mediaProjectionPermissionData: Intent): VideoTrack {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .defaultDisplay.getRealMetrics(metrics)

        val cap = ScreenCapturerAndroid(mediaProjectionPermissionData, object : android.media.projection.MediaProjection.Callback() {})
        val src = RtcFactory.factory.createVideoSource(true)
        val sth = SurfaceTextureHelper.create("screen-capture", RtcFactory.eglBase.eglBaseContext)
        cap.initialize(sth, context, src.capturerObserver)
        cap.startCapture(metrics.widthPixels, metrics.heightPixels, 30)

        capturer = cap; source = src; helper = sth
        return RtcFactory.factory.createVideoTrack("screen", src)
    }

    fun stop() {
        try { capturer?.stopCapture() } catch (_: Exception) {}
        capturer?.dispose(); source?.dispose(); helper?.dispose()
        capturer = null; source = null; helper = null
    }
}
```

- [ ] **Step 3: CallService（前台服务，FGS mediaProjection）**

`app/src/main/java/com/nuanban/app/elder/CallService.kt`:
```kotlin
package com.nuanban.app.elder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

// 承载老人端录屏会话的前台服务（Android 10+/14+ 要求 MediaProjection 在前台服务内）。
// 通过静态入口把 MediaProjection 授权 Intent 交给上层会话装配（在 Task 6 接 WebRtcSession）。
class CallService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTI_ID, buildNotification())
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            mgr.createNotificationChannel(
                NotificationChannel(CH_ID, "暖伴协助中", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return Notification.Builder(this, CH_ID)
            .setContentTitle("暖伴")
            .setContentText("家人正在帮你操作手机")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CH_ID = "nuanban_call"
        private const val NOTI_ID = 1001
        fun start(ctx: Context) {
            val i = Intent(ctx, CallService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, CallService::class.java)) }
    }
}
```

- [ ] **Step 4: 编译验证**

Run: `.\gradlew.bat :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL。`ScreenCapturerAndroid` 构造签名因 stream-webrtc 版本可能略异（MediaProjection.Callback 参数），按报错调整并记录。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/elder/ControlBus.kt app/src/main/java/com/nuanban/app/elder/ScreenCapturer.kt app/src/main/java/com/nuanban/app/elder/CallService.kt
git commit -m "feat(elder): screen capturer + foreground call service + control bus"
```

---

## Task 5：老人端控制注入（ControlInjectorService.kt — AccessibilityService）

**Files:**
- Create: `app/src/main/java/com/nuanban/app/elder/ControlInjectorService.kt`

- [ ] **Step 1: 实现 AccessibilityService**

`app/src/main/java/com/nuanban/app/elder/ControlInjectorService.kt`:
```kotlin
package com.nuanban.app.elder

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.nuanban.app.rtc.ControlCommand
import com.nuanban.app.rtc.denormX
import com.nuanban.app.rtc.denormY

// 收到控制命令 → 注入点击/滑动/文字/全局键。坐标按本机真实屏幕尺寸还原。
class ControlInjectorService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        ControlBus.injector = { cmd -> handle(cmd) }
    }

    override fun onDestroy() {
        if (ControlBus.injector != null) ControlBus.injector = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun screenW(): Int = resources.displayMetrics.widthPixels
    private fun screenH(): Int = resources.displayMetrics.heightPixels

    private fun handle(cmd: ControlCommand) {
        when (cmd) {
            is ControlCommand.Tap -> tap(denormX(cmd.x, screenW()), denormY(cmd.y, screenH()))
            is ControlCommand.Swipe -> swipe(
                denormX(cmd.x1, screenW()), denormY(cmd.y1, screenH()),
                denormX(cmd.x2, screenW()), denormY(cmd.y2, screenH()), cmd.ms.toLong()
            )
            is ControlCommand.Key -> when (cmd.v) {
                "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            }
            is ControlCommand.Text -> typeText(cmd.v)
        }
    }

    private fun tap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build(),
            null, null
        )
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, ms.coerceIn(50, 5000))).build(),
            null, null
        )
    }

    // 把文字写进当前聚焦的可编辑控件
    private fun typeText(text: String) {
        val root = rootInActiveWindow ?: return
        val node = findFocusedEditable(root) ?: return
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFocusedEditable(child)?.let { return it }
        }
        return null
    }
}
```
> 限制（设计文档已记）：标了 `FLAG_SECURE` 的支付/银行页录屏黑屏、无障碍也点不动；文字注入仅对当前聚焦可编辑控件有效。

- [ ] **Step 2: 编译验证**

Run: `.\gradlew.bat :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/com/nuanban/app/elder/ControlInjectorService.kt
git commit -m "feat(elder): accessibility control injector (tap/swipe/text/key)"
```

---

## Task 6：老人端响铃接听 + 会话装配（IncomingCallActivity.kt）

把信令收呼叫 → 响铃 → 接听 → 录屏授权 → 建会话 → createOffer 串起来。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/elder/IncomingCallActivity.kt`
- Modify: `app/src/main/java/com/nuanban/app/AppContainer.kt`（提供 ICE 服务器列表 + 单例 SignalingClient 工厂）

- [ ] **Step 1: AppContainer 加 ICE 配置**

在 `AppContainer` 加：
```kotlin
    // 开发期：自建 coturn 公网地址，部署后填真实值
    val iceServers: List<org.webrtc.PeerConnection.IceServer> = listOf(
        org.webrtc.PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        // 上线加： TURN: IceServer.builder("turn:<公网IP>:3478").setUsername("nuanban").setPassword("...").createIceServer()
    )
```
> 真机连通需可达的 STUN/TURN；P1 的 coturn 部署后把 TURN 填进来。

- [ ] **Step 2: IncomingCallActivity（满屏大字接听 + 会话）**

`app/src/main/java/com/nuanban/app/elder/IncomingCallActivity.kt`:
```kotlin
package com.nuanban.app.elder

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuanban.app.NuanbanApp
import com.nuanban.app.rtc.RtcFactory
import com.nuanban.app.rtc.WebRtcSession
import com.nuanban.app.signaling.Incoming
import com.nuanban.app.signaling.Outgoing
import com.nuanban.app.signaling.SignalingClient
import org.webrtc.AudioSource
import org.webrtc.MediaConstraints

// 来电界面：被 CallController 在收到 incoming-call 时拉起。
// 简化：本 Activity 自己连信令、收呼叫、接听后开录屏建会话。
// （生产应抽到长驻服务 + 推送，留 P4。）
class IncomingCallActivity : ComponentActivity() {
    private lateinit var signaling: SignalingClient
    private var session: WebRtcSession? = null
    private var callerId: String? = null
    private val screenCapturer by lazy { ScreenCapturer(this) }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startSession(result.data!!)
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        callerId = intent.getStringExtra(EXTRA_CALLER)
        val container = (application as NuanbanApp).container
        val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }

        signaling = SignalingClient(container.backendWs, onIncoming = { onSignal(it) })
        if (creds != null) signaling.connect(creds.deviceId, creds.token)

        setContent {
            var status by remember { mutableStateOf("家人想帮你，点绿色接听") }
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(status, fontSize = 30.sp)
                Button(onClick = {
                    status = "正在连接…"
                    callerId?.let { signaling.send(Outgoing.Accept(it)) }
                    requestProjection()
                }, modifier = Modifier.fillMaxWidth().height(110.dp)) {
                    Text("接听", fontSize = 34.sp)
                }
                Button(onClick = {
                    callerId?.let { signaling.send(Outgoing.Reject(it)) }; finish()
                }, modifier = Modifier.fillMaxWidth().height(90.dp)) {
                    Text("拒绝", fontSize = 26.sp)
                }
            }
        }
    }

    private fun requestProjection() {
        CallService.start(this)
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    private fun startSession(projectionData: Intent) {
        val container = (application as NuanbanApp).container
        val peer = callerId ?: return
        val s = WebRtcSession(
            peerId = peer, signaling = signaling, iceServers = container.iceServers,
            onControl = { ControlBus.dispatch(it) }
        )
        // 麦克风音频
        val audioSource: AudioSource = RtcFactory.factory.createAudioSource(MediaConstraints())
        s.addLocalAudio(RtcFactory.factory.createAudioTrack("mic", audioSource))
        // 录屏视频
        s.addLocalVideo(screenCapturer.start(projectionData))
        // 控制通道（老人端创建）
        s.createControlChannel()
        s.createOffer()
        session = s
    }

    private fun onSignal(msg: Incoming) {
        when (msg) {
            is Incoming.Answer -> session?.onRemoteAnswer(msg.sdp)
            is Incoming.Ice -> session?.onRemoteIce(msg.candidateJson)
            is Incoming.Hangup -> runOnUiThread { endCall() }
            else -> {}
        }
    }

    private fun endCall() {
        session?.close(); session = null
        screenCapturer.stop()
        CallService.stop(this)
        signaling.close()
        finish()
    }

    override fun onDestroy() { endCall(); super.onDestroy() }

    companion object {
        const val EXTRA_CALLER = "caller"
        fun start(ctx: Context, callerId: String) {
            ctx.startActivity(Intent(ctx, IncomingCallActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_CALLER, callerId))
        }
    }
}
```
> **来电触发：** P3 简化为「老人端 app 在前台时」由 `HelperHomeScreen`/`ElderHomeScreen` 持有的一个常驻 `SignalingClient` 收到 `IncomingCall` 时 `IncomingCallActivity.start(ctx, from)`。真正「app 被杀也能响」靠 P4 的前台常驻服务 + HMS 推送。本任务先在老人端主屏加一个常驻信令监听（见 Step 3）。

- [ ] **Step 3: 老人端主屏常驻监听来电**

改 `app/src/main/java/com/nuanban/app/ui/elder/ElderHomeScreen.kt`：在 `LaunchedEffect(Unit)` 里，注册完成后用一个 `SignalingClient` 连上并监听 `Incoming.IncomingCall` → 调 `IncomingCallActivity.start(context, from)`。用 `val context = LocalContext.current`，`DisposableEffect` 管理连接生命周期。具体：
```kotlin
// ElderHomeScreen 顶部加：
val context = androidx.compose.ui.platform.LocalContext.current
DisposableEffect(Unit) {
    val container = (context.applicationContext as com.nuanban.app.NuanbanApp).container
    val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
    var sc: com.nuanban.app.signaling.SignalingClient? = null
    if (creds != null) {
        sc = com.nuanban.app.signaling.SignalingClient(container.backendWs, onIncoming = { msg ->
            if (msg is com.nuanban.app.signaling.Incoming.IncomingCall) {
                com.nuanban.app.elder.IncomingCallActivity.start(context, msg.from)
            }
        })
        sc.connect(creds.deviceId, creds.token)
    }
    onDispose { sc?.close() }
}
```
> 已注册才有 creds；`ensureRegistered` 在同屏触发，首次进入可能 creds 尚未就绪——可接受（重进生效），P4 再做长驻服务统一。

- [ ] **Step 4: 编译验证**

Run: `.\gradlew.bat :app:assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/nuanban/app/elder/IncomingCallActivity.kt app/src/main/java/com/nuanban/app/AppContainer.kt app/src/main/java/com/nuanban/app/ui/elder/ElderHomeScreen.kt
git commit -m "feat(elder): incoming-call ring/accept + screen-share session offer"
```

---

## Task 7：儿女端通话屏（CallActivity.kt）+ 发起呼叫

渲染远端视频、采集触摸→控制、双向语音、查看/控制开关、从列表发起。

**Files:**
- Create: `app/src/main/java/com/nuanban/app/helper/CallActivity.kt`
- Modify: `app/src/main/java/com/nuanban/app/ui/helper/HelperHomeScreen.kt`（列表项点击→启动 CallActivity）

- [ ] **Step 1: CallActivity**

`app/src/main/java/com/nuanban/app/helper/CallActivity.kt`:
```kotlin
package com.nuanban.app.helper

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import com.nuanban.app.NuanbanApp
import com.nuanban.app.rtc.ControlCommand
import com.nuanban.app.rtc.RtcFactory
import com.nuanban.app.rtc.WebRtcSession
import com.nuanban.app.rtc.normX
import com.nuanban.app.rtc.normY
import com.nuanban.app.signaling.Incoming
import com.nuanban.app.signaling.Outgoing
import com.nuanban.app.signaling.SignalingClient
import org.webrtc.AudioSource
import org.webrtc.MediaConstraints
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

class CallActivity : ComponentActivity() {
    private lateinit var signaling: SignalingClient
    private var session: WebRtcSession? = null
    private lateinit var renderer: SurfaceViewRenderer
    private var elderId: String? = null
    private var controlEnabled = true   // 查看/控制 开关

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        elderId = intent.getStringExtra(EXTRA_ELDER)
        val container = (application as NuanbanApp).container

        renderer = SurfaceViewRenderer(this).apply {
            init(RtcFactory.eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        }
        val root = FrameLayout(this).apply { addView(renderer) }
        root.setOnTouchListener { v, e -> if (controlEnabled) onTouch(v.width, v.height, e) else false }
        setContentView(root)

        val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
        signaling = SignalingClient(container.backendWs, onIncoming = { onSignal(it) })
        if (creds != null) signaling.connect(creds.deviceId, creds.token)

        startCall(container)
    }

    private fun startCall(container: com.nuanban.app.AppContainer) {
        val peer = elderId ?: return
        val s = WebRtcSession(
            peerId = peer, signaling = signaling, iceServers = container.iceServers,
            onRemoteVideo = { track: VideoTrack -> runOnUiThread { track.addSink(renderer) } }
        )
        val audioSource: AudioSource = RtcFactory.factory.createAudioSource(MediaConstraints())
        s.addLocalAudio(RtcFactory.factory.createAudioTrack("mic", audioSource))
        session = s
        // 发起呼叫信令；老人接听后会发 Offer（老人端是 offerer）
        signaling.send(Outgoing.Call(peer))
    }

    private fun onSignal(msg: Incoming) {
        when (msg) {
            is Incoming.Offer -> session?.onRemoteOffer(msg.sdp)   // 老人 offer → 我 answer
            is Incoming.Ice -> session?.onRemoteIce(msg.candidateJson)
            is Incoming.Rejected, is Incoming.Hangup, is Incoming.PeerOffline -> runOnUiThread { endCall() }
            else -> {}
        }
    }

    private fun onTouch(w: Int, h: Int, e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            session?.sendControl(ControlCommand.Tap(normX(e.x, w), normY(e.y, h)))
        }
        return true
    }

    fun setControlEnabled(on: Boolean) { controlEnabled = on }

    private fun endCall() {
        elderId?.let { signaling.send(Outgoing.Hangup(it)) }
        session?.close(); session = null
        renderer.release()
        signaling.close()
        finish()
    }

    override fun onDestroy() { endCall(); super.onDestroy() }

    companion object {
        const val EXTRA_ELDER = "elder"
        fun start(ctx: Context, elderId: String) {
            ctx.startActivity(Intent(ctx, CallActivity::class.java).putExtra(EXTRA_ELDER, elderId))
        }
    }
}
```
> P3 触摸先支持 tap（最常用）；swipe/长按/文字键留后续迭代（协议与注入端已支持，UI 采集补全即可）。查看/控制开关 `controlEnabled` 已接好，UI 加按钮可在迭代补。

- [ ] **Step 2: HelperHomeScreen 列表项发起呼叫**

改 `HelperHomeScreen.kt` 列表项 `Button` 的 onClick：
```kotlin
// 顶部： val context = androidx.compose.ui.platform.LocalContext.current
items(state.peers) { p ->
    Button(onClick = { com.nuanban.app.helper.CallActivity.start(context, p.deviceId) },
        modifier = Modifier.fillMaxWidth().height(72.dp)) {
        Text("帮 ${p.name}", fontSize = 22.sp)
    }
}
```

- [ ] **Step 3: 编译 + 全量单测**

Run:
```
.\gradlew.bat :app:assembleDebug --console=plain
.\gradlew.bat :app:testDebugUnitTest --console=plain
```
Expected: assembleDebug 成功；单测仍 37 绿（P3 没动既有逻辑）。

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/nuanban/app/helper/CallActivity.kt app/src/main/java/com/nuanban/app/ui/helper/HelperHomeScreen.kt
git commit -m "feat(helper): call screen (remote video render + touch control + audio)"
```

---

## Task 8：双真机端到端验证（手动）

需 P1 后端可达 + STUN（同局域网 + 公网 STUN 即可初步连通；跨 NAT 要 TURN）。

- [ ] **Step 1: 后端 + 老人端无障碍预设**

- 起 P1：`cd server; npm run dev`（或部署到公网；两真机走公网时 `BACKEND_HTTP/WS` 改成公网地址重新 build）
- 老人机：装 APK → 设置→无障碍→开启「暖伴」→ 电池设为不优化 + 允许自启动
- 两机都装 debug APK

- [ ] **Step 2: 配对（若未做 P2-T8）**

老人端出二维码 → 儿女端扫码绑定（P2 流程）。

- [ ] **Step 3: 通话走查**

- 儿女端 → 列表点「帮 XX」→ CallActivity
- 老人端 → 弹「家人想帮你，点接听」→ 点接听 → 系统「允许录屏?」→ 允许
- 儿女端应看到老人屏幕实时画面（远程查看 ✅）
- 儿女端在画面上点按 → 老人屏对应位置被点击（远程控制 ✅）
- 双方能听到对方说话（语音 ✅）

- [ ] **Step 4: 记录结果 / 已知问题**

把通断、延迟、黑屏页（FLAG_SECURE）、保活表现记入提交说明。跨 NAT 不通则需部署 TURN（P1 coturn）。

---

## 完成判据（P3 Done）

- [ ] `:app:assembleDebug` 成功，APK 含 webrtc 运行库
- [ ] `:app:testDebugUnitTest` 绿（37：原 29 + ControlCommand 5 + Coordinates 3）
- [ ] 双真机：发起→响铃→接听→**看屏 + 点击控制 + 语音** 三功能跑通（同局域网最低标准；跨网需 TURN）
- [ ] 已知限制记录在案：FLAG_SECURE 黑屏、文字注入仅聚焦框、app 被杀收不到呼叫（P4 解决）

P3 完成后剩 **P4**：前台常驻服务 + 华为 HMS Push 唤醒（老人端被杀也能响铃）+ swipe/文字控制 UI 补全 + 打磨。
