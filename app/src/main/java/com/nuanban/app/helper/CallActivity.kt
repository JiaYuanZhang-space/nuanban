package com.nuanban.app.helper

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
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
import kotlin.math.hypot

class CallActivity : ComponentActivity() {
    private lateinit var signaling: SignalingClient
    private var session: WebRtcSession? = null
    private lateinit var renderer: SurfaceViewRenderer
    private lateinit var modeButton: Button
    private var elderId: String? = null
    private var controlEnabled = true   // 查看 / 控制 开关

    // 手势识别：按下记录起点，抬起判断是点按还是滑动
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        elderId = intent.getStringExtra(EXTRA_ELDER)
        val container = (application as NuanbanApp).container

        renderer = SurfaceViewRenderer(this).apply {
            init(RtcFactory.eglBase.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        }
        val root = FrameLayout(this)
        root.addView(
            renderer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(buildButtonBar())
        root.setOnTouchListener { v, e -> onTouch(v.width, v.height, e) }
        setContentView(root)

        val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
        signaling = SignalingClient(container.backendWs, onIncoming = { onSignal(it) })
        if (creds != null) signaling.connect(creds.deviceId, creds.token)

        startCall(container)
    }

    private fun buildButtonBar(): LinearLayout {
        modeButton = Button(this).apply {
            text = "控制中"
            textSize = 16f
            setOnClickListener {
                controlEnabled = !controlEnabled
                text = if (controlEnabled) "控制中" else "仅查看"
            }
        }
        val hangup = Button(this).apply {
            text = "挂断"
            textSize = 16f
            setOnClickListener { endCall() }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // 放顶部：底部是老人导航栏(返回/主页)，最常用，不能挡
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.TOP }
            layoutParams = lp
            val each = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(modeButton, each)
            addView(hangup, each)
        }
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
        signaling.send(Outgoing.Call(peer))   // 老人接听后会发 Offer（老人=offerer）
    }

    private fun onSignal(msg: Incoming) {
        when (msg) {
            is Incoming.Offer -> session?.onRemoteOffer(msg.sdp)
            is Incoming.Ice -> session?.onRemoteIce(msg.candidateJson)
            is Incoming.Rejected, is Incoming.Hangup, is Incoming.PeerOffline ->
                runOnUiThread { endCall() }
            else -> {}
        }
    }

    // 区分点按与滑动：位移小=Tap，位移大=Swipe
    private fun onTouch(w: Int, h: Int, e: MotionEvent): Boolean {
        if (!controlEnabled || w == 0 || h == 0) return false
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; downT = System.currentTimeMillis()
            }
            MotionEvent.ACTION_UP -> {
                val dist = hypot((e.x - downX).toDouble(), (e.y - downY).toDouble())
                val dt = (System.currentTimeMillis() - downT).toInt()
                if (dist < TAP_SLOP_PX) {
                    session?.sendControl(ControlCommand.Tap(normX(e.x, w), normY(e.y, h)))
                } else {
                    session?.sendControl(
                        ControlCommand.Swipe(
                            normX(downX, w), normY(downY, h),
                            normX(e.x, w), normY(e.y, h),
                            dt.coerceIn(50, 2000)
                        )
                    )
                }
            }
        }
        return true
    }

    private fun endCall() {
        elderId?.let { signaling.send(Outgoing.Hangup(it)) }
        session?.close(); session = null
        renderer.release()
        signaling.close()
        finish()
    }

    override fun onDestroy() { endCall(); super.onDestroy() }

    companion object {
        private const val TAP_SLOP_PX = 24.0
        const val EXTRA_ELDER = "elder"
        fun start(ctx: Context, elderId: String) {
            ctx.startActivity(Intent(ctx, CallActivity::class.java).putExtra(EXTRA_ELDER, elderId))
        }
    }
}
