package com.nuanban.app.rtc

import com.nuanban.app.signaling.Outgoing
import com.nuanban.app.signaling.SignalingClient
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnection.IceServer
import org.webrtc.RtpReceiver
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

    // 远端 SDP 设好前到达的 ICE 候选先缓存，设好后补上（防止过早 addIceCandidate 被丢）
    private val iceLock = Any()
    private var remoteSet = false
    private val pendingIce = mutableListOf<IceCandidate>()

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
            // API deviation: onAddStream/onRemoveStream take non-nullable MediaStream (not MediaStream?)
            override fun onAddStream(p0: MediaStream) {}
            override fun onRemoveStream(p0: MediaStream) {}
            override fun onRenegotiationNeeded() {}
            // API deviation: onIceCandidatesRemoved takes IceCandidate[] (not Array<out IceCandidate>?)
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>) {}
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
                flushIce()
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
        pc.setRemoteDescription(object : SimpleSdp() {
            override fun onSetSuccess() { flushIce() }
        }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    fun onRemoteIce(json: String) {
        val c = jsonToIce(json) ?: return
        synchronized(iceLock) {
            if (remoteSet) pc.addIceCandidate(c) else pendingIce.add(c)
        }
    }

    // remote SDP 设好后补发缓存的 ICE
    private fun flushIce() {
        synchronized(iceLock) {
            remoteSet = true
            pendingIce.forEach { pc.addIceCandidate(it) }
            pendingIce.clear()
        }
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
// API deviation: onCreateSuccess/onCreateFailure/onSetFailure take non-nullable types
// (Java platform types map to non-nullable in Kotlin overrides)
open class SimpleSdp : SdpObserver {
    override fun onCreateSuccess(p0: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(p0: String) {}
    override fun onSetFailure(p0: String) {}
}
