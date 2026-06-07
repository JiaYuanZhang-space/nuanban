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
