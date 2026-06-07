package com.nuanban.app.helper

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.nuanban.app.NuanbanApp
import com.nuanban.app.rtc.ControlCommand
import com.nuanban.app.rtc.RtcFactory
import com.nuanban.app.rtc.WebRtcSession
import org.webrtc.AudioSource
import org.webrtc.MediaConstraints
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import kotlin.math.hypot

class CallActivity : ComponentActivity() {
    private lateinit var signaling: com.nuanban.app.signaling.SignalingClient
    private var session: WebRtcSession? = null
    private lateinit var renderer: SurfaceViewRenderer
    private lateinit var root: FrameLayout
    private lateinit var modeButton: TextView
    private var elderId: String? = null
    private var controlEnabled = true

    // 远端视频实际分辨率（用于去黑边映射坐标）
    @Volatile private var videoW = 0
    @Volatile private var videoH = 0

    private var downX = 0f
    private var downY = 0f
    private var downT = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        elderId = intent.getStringExtra(EXTRA_ELDER)
        val container = (application as NuanbanApp).container

        renderer = SurfaceViewRenderer(this).apply {
            init(RtcFactory.eglBase.eglBaseContext, object : RendererCommon.RendererEvents {
                override fun onFirstFrameRendered() {}
                override fun onFrameResolutionChanged(w: Int, h: Int, rotation: Int) {
                    if (rotation % 180 == 0) { videoW = w; videoH = h } else { videoW = h; videoH = w }
                }
            })
            setEnableHardwareScaler(true)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        }
        root = FrameLayout(this)
        root.addView(renderer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.setOnTouchListener { v, e -> onScreenTouch(v.width, v.height, e) }
        setContentView(root)
        enableImmersive()
        addFloatingControls()

        val creds = kotlinx.coroutines.runBlocking { container.credentialStore.load() }
        signaling = com.nuanban.app.signaling.SignalingClient(container.backendWs, onIncoming = { onSignal(it) })
        if (creds != null) signaling.connect(creds.deviceId, creds.token)
        startCall(container)
    }

    // ---- 悬浮控制：小球(收起) <-> 面板(展开)，均可拖动，松手吸边 ----
    private lateinit var ball: TextView
    private lateinit var panel: LinearLayout

    private fun addFloatingControls() {
        val s = dp(60f).toInt()
        ball = TextView(this).apply {
            text = "暖"
            setTextColor(Color.WHITE); textSize = 22f
            gravity = Gravity.CENTER
            elevation = dp(8f)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF3370FF.toInt()) }
            layoutParams = FrameLayout.LayoutParams(s, s)   // 左上(0,0)，用 translation 定位
            translationX = dp(12f); translationY = dp(80f)
        }
        attachDragTap(ball, onTap = { expand() })
        root.addView(ball)

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = android.view.View.GONE
            elevation = dp(8f)
            background = GradientDrawable().apply { cornerRadius = dp(24f); setColor(0xE61F2329.toInt()) }
            setPadding(dp(4f).toInt(), dp(2f).toInt(), dp(8f).toInt(), dp(2f).toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            translationX = dp(12f); translationY = dp(80f)
        }
        val handle = navText("⋮⋮")
        attachDragTap(handle, onTap = { collapse() })   // 点手柄=收起；拖手柄=移动
        panel.addView(handle)
        panel.addView(navButton("返回") { session?.sendControl(ControlCommand.Key("back")) })
        panel.addView(navButton("主页") { session?.sendControl(ControlCommand.Key("home")) })
        modeButton = navButton("控制中") {
            controlEnabled = !controlEnabled
            modeButton.text = if (controlEnabled) "控制中" else "仅查看"
        }
        panel.addView(modeButton)
        panel.addView(navButton("挂断", danger = true) { endCall() })
        root.addView(panel)
        ball.bringToFront(); panel.bringToFront()
    }

    // 全屏沉浸：隐藏系统状态栏/导航栏，画面与悬浮球占满整屏
    private fun enableImmersive() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = androidx.core.view.WindowInsetsControllerCompat(window, root)
        c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior =
            androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun expand() {
        panel.translationX = ball.translationX; panel.translationY = ball.translationY
        ball.visibility = android.view.View.GONE
        panel.visibility = android.view.View.VISIBLE
        panel.post { clampToBounds(panel) }
    }
    private fun collapse() {
        ball.translationX = panel.translationX; ball.translationY = panel.translationY
        panel.visibility = android.view.View.GONE
        ball.visibility = android.view.View.VISIBLE
    }

    // 全屏自由拖动 + 区分点按；拖动时实时夹在屏幕内（不会拖丢）
    private fun attachDragTap(v: android.view.View, onTap: () -> Unit) {
        var sx = 0f; var sy = 0f; var rx = 0f; var ry = 0f; var moved = false
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = view.translationX; sy = view.translationY; rx = e.rawX; ry = e.rawY; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (hypot((e.rawX - rx).toDouble(), (e.rawY - ry).toDouble()) > dp(8f)) moved = true
                    val maxX = (root.width - view.width).toFloat().coerceAtLeast(0f)
                    val maxY = (root.height - view.height).toFloat().coerceAtLeast(0f)
                    view.translationX = (sx + (e.rawX - rx)).coerceIn(0f, maxX)
                    view.translationY = (sy + (e.rawY - ry)).coerceIn(0f, maxY)
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap()
                else -> {}
            }
            true
        }
    }

    private fun clampToBounds(v: android.view.View) {
        val maxX = (root.width - v.width).toFloat().coerceAtLeast(0f)
        val maxY = (root.height - v.height).toFloat().coerceAtLeast(0f)
        v.translationX = v.translationX.coerceIn(0f, maxX)
        v.translationY = v.translationY.coerceIn(0f, maxY)
    }

    private fun navButton(label: String, danger: Boolean = false, onClick: () -> Unit): TextView =
        navText(label).apply {
            if (danger) setTextColor(0xFFFF6B66.toInt())
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun navText(label: String): TextView = TextView(this).apply {
        text = label; setTextColor(Color.WHITE); textSize = 15f
        setPadding(dp(12f).toInt(), dp(12f).toInt(), dp(12f).toInt(), dp(12f).toInt())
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
        signaling.send(com.nuanban.app.signaling.Outgoing.Call(peer))
    }

    private fun onSignal(msg: com.nuanban.app.signaling.Incoming) {
        when (msg) {
            is com.nuanban.app.signaling.Incoming.Offer -> session?.onRemoteOffer(msg.sdp)
            is com.nuanban.app.signaling.Incoming.Ice -> session?.onRemoteIce(msg.candidateJson)
            is com.nuanban.app.signaling.Incoming.PeerOffline ->
                runOnUiThread { toast("老人手机不在线，请确认对方已打开暖伴"); endCall() }
            is com.nuanban.app.signaling.Incoming.Rejected ->
                runOnUiThread { toast("对方拒绝了"); endCall() }
            is com.nuanban.app.signaling.Incoming.Hangup -> runOnUiThread { endCall() }
            else -> {}
        }
    }

    private fun toast(s: String) =
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()

    // 去黑边映射：把视图触摸点换算成画面内的归一化坐标
    private fun onScreenTouch(viewW: Int, viewH: Int, e: MotionEvent): Boolean {
        if (!controlEnabled || viewW == 0 || viewH == 0) return false
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downT = System.currentTimeMillis() }
            MotionEvent.ACTION_UP -> {
                val dist = hypot((e.x - downX).toDouble(), (e.y - downY).toDouble())
                val dt = (System.currentTimeMillis() - downT).toInt()
                val p1 = mapToVideo(downX, downY, viewW, viewH) ?: return true
                if (dist < TAP_SLOP_PX) {
                    session?.sendControl(ControlCommand.Tap(p1.first, p1.second))
                } else {
                    val p2 = mapToVideo(e.x, e.y, viewW, viewH) ?: return true
                    session?.sendControl(ControlCommand.Swipe(p1.first, p1.second, p2.first, p2.second, dt.coerceIn(50, 2000)))
                }
            }
        }
        return true
    }

    // 返回画面内归一化坐标(0..1)；点在黑边外返回 null
    private fun mapToVideo(x: Float, y: Float, viewW: Int, viewH: Int): Pair<Double, Double>? {
        val vw = videoW; val vh = videoH
        if (vw == 0 || vh == 0) return Pair((x / viewW).toDouble(), (y / viewH).toDouble())
        val videoAspect = vw.toFloat() / vh
        val viewAspect = viewW.toFloat() / viewH
        var contentW = viewW.toFloat(); var contentH = viewH.toFloat(); var offX = 0f; var offY = 0f
        if (viewAspect > videoAspect) {   // 左右黑边
            contentW = viewH * videoAspect; offX = (viewW - contentW) / 2f
        } else {                          // 上下黑边
            contentH = viewW / videoAspect; offY = (viewH - contentH) / 2f
        }
        val nx = (x - offX) / contentW
        val ny = (y - offY) / contentH
        if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return null   // 点在黑边外，忽略
        return Pair(nx.toDouble(), ny.toDouble())
    }

    private fun endCall() {
        elderId?.let { signaling.send(com.nuanban.app.signaling.Outgoing.Hangup(it)) }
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
