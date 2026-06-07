package com.nuanban.app.helper

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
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
    private lateinit var modeButton: TextView
    private var elderId: String? = null
    private var controlEnabled = true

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
        root.addView(buildFloatingPanel())
        root.setOnTouchListener { v, e -> onScreenTouch(v.width, v.height, e) }
        setContentView(root)

        val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
        signaling = SignalingClient(container.backendWs, onIncoming = { onSignal(it) })
        if (creds != null) signaling.connect(creds.deviceId, creds.token)

        startCall(container)
    }

    // 可拖动的悬浮控制面板：返回 / 主页 / 控制·查看 / 挂断
    private fun buildFloatingPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24f)
                setColor(0xCC1F2329.toInt())   // 半透明深色
            }
            setPadding(dp(6f).toInt(), dp(4f).toInt(), dp(10f).toInt(), dp(4f).toInt())
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(40f).toInt(); leftMargin = dp(12f).toInt() }
            layoutParams = lp
        }

        // 拖动手柄
        val handle = TextView(this).apply {
            text = "⋮⋮"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(dp(10f).toInt(), dp(10f).toInt(), dp(10f).toInt(), dp(10f).toInt())
        }
        var startPx = 0f; var startPy = 0f; var startRx = 0f; var startRy = 0f
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startPx = panel.x; startPy = panel.y; startRx = e.rawX; startRy = e.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    panel.x = startPx + (e.rawX - startRx)
                    panel.y = startPy + (e.rawY - startRy)
                }
            }
            true
        }
        panel.addView(handle)

        panel.addView(navButton("返回") { session?.sendControl(ControlCommand.Key("back")) })
        panel.addView(navButton("主页") { session?.sendControl(ControlCommand.Key("home")) })
        modeButton = navButton("控制中") {
            controlEnabled = !controlEnabled
            modeButton.text = if (controlEnabled) "控制中" else "仅查看"
        }
        panel.addView(modeButton)
        panel.addView(navButton("挂断", danger = true) { endCall() })
        return panel
    }

    private fun navButton(label: String, danger: Boolean = false, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(if (danger) 0xFFFF6B66.toInt() else Color.WHITE)
            textSize = 15f
            setPadding(dp(12f).toInt(), dp(10f).toInt(), dp(12f).toInt(), dp(10f).toInt())
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun startCall(container: com.nuanban.app.AppContainer) {
        val peer = elderId ?: return
        val s = WebRtcSession(
            peerId = peer, signaling = signaling, iceServers = container.iceServers,
            onRemoteVideo = { track: VideoTrack -> runOnUiThread { track.addSink(renderer) } }
        )
        val audioSource: AudioSource = RtcFactory.factory.createAudioSource(MediaConstraints())
        s.addLocalAudio(RtcFactory.factory.createAudioTrack("mic", audioSource))
        session = s
        signaling.send(Outgoing.Call(peer))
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

    private fun onScreenTouch(w: Int, h: Int, e: MotionEvent): Boolean {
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
