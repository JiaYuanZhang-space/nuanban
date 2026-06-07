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
