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
import com.nuanban.app.AppContainer
import com.nuanban.app.NuanbanApp
import com.nuanban.app.rtc.RtcFactory
import com.nuanban.app.rtc.WebRtcSession
import com.nuanban.app.signaling.Incoming
import com.nuanban.app.signaling.Outgoing
import org.webrtc.AudioSource
import org.webrtc.MediaConstraints

// 来电界面：主屏监听收到 incoming-call 时拉起。
// 复用 AppContainer 的共享信令连接（不自建、不关闭），避免与主屏监听争抢同一 deviceId 的 presence。
class IncomingCallActivity : ComponentActivity() {
    private lateinit var container: AppContainer
    private var session: WebRtcSession? = null
    private var callerId: String? = null
    private var removeListener: (() -> Unit)? = null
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
        container = (application as NuanbanApp).container
        // 挂到共享连接，接收本次通话的 answer/ice/hangup
        removeListener = container.signalingHub.add { onSignal(it) }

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
                    callerId?.let { container.signaling.send(Outgoing.Accept(it)) }
                    requestProjection()
                }, modifier = Modifier.fillMaxWidth().height(110.dp)) {
                    Text("接听", fontSize = 34.sp)
                }
                Button(onClick = {
                    callerId?.let { container.signaling.send(Outgoing.Reject(it)) }; finish()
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
        val peer = callerId ?: return
        val s = WebRtcSession(
            peerId = peer, signaling = container.signaling, iceServers = container.iceServers,
            onControl = { ControlBus.dispatch(it) }
        )
        val audioSource: AudioSource = RtcFactory.factory.createAudioSource(MediaConstraints())
        s.addLocalAudio(RtcFactory.factory.createAudioTrack("mic", audioSource))
        s.addLocalVideo(screenCapturer.start(projectionData))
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
        removeListener?.invoke(); removeListener = null
        session?.close(); session = null
        screenCapturer.stop()
        CallService.stop(this)
        // 注意：不关闭 container.signaling（共享连接，主屏还要继续监听来电）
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
