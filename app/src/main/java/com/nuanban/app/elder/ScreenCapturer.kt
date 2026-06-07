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
