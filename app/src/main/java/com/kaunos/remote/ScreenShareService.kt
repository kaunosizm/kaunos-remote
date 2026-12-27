package com.kaunos.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.ScreenCapturerAndroid

class ScreenShareService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        const val EXTRA_CODE = "pairing_code"
        const val EXTRA_WS_URL = "websocket_url"
        private const val CHANNEL_ID = "kaunos_screen_share"
        private const val NOTIFICATION_ID = 7341
        private const val ACTION_STOP = "com.kaunos.remote.STOP_SCREEN_SHARE"
    }

    private val http = OkHttpClient()
    private var socket: WebSocket? = null
    private var factory: PeerConnectionFactory? = null
    private var peer: PeerConnection? = null
    private var capturer: ScreenCapturerAndroid? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var egl: EglBase? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val projectionData = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_PROJECTION_DATA)
        }
        val wsUrl = intent?.getStringExtra(EXTRA_WS_URL)
        if (resultCode == 0 || projectionData == null || wsUrl.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startWebRtc(projectionData, resultCode, wsUrl)
        return START_NOT_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Ekran paylaşımı", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Kaunos Remote ekran paylaşımı açıkken görünür." }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, ScreenShareService::class.java).setAction(ACTION_STOP)
        val pending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Kaunos Remote ekran paylaşıyor")
            .setContentText("Ekran aktarımını durdurmak için dokun.")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Durdur", pending)
            .build()
    }

    private fun startWebRtc(data: Intent, resultCode: Int, wsUrl: String) {
        try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions()
            )
            egl = EglBase.create()
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl!!.eglBaseContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl!!.eglBaseContext))
                .createPeerConnectionFactory()

            val source = factory!!.createVideoSource(true)
            videoSource = source
            textureHelper = SurfaceTextureHelper.create("KaunosScreenCapture", egl!!.eglBaseContext)
            capturer = ScreenCapturerAndroid(data, object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            })
            capturer!!.initialize(textureHelper, this, source.capturerObserver)
            capturer!!.startCapture(1280, 720, 15)
            videoTrack = factory!!.createVideoTrack("kaunos-screen", source)

            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
            )
            val config = PeerConnection.RTCConfiguration(iceServers)
            peer = factory!!.createPeerConnection(config, observer())
            peer?.addTrack(videoTrack, listOf("kaunos-screen-stream"))
            socket = http.newWebSocket(Request.Builder().url(wsUrl).build(), signalingListener())
        } catch (e: Exception) {
            stopSelf()
        }
    }

    private fun observer() = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
        override fun onIceCandidate(candidate: IceCandidate) {
            val item = JSONObject()
                .put("candidate", candidate.sdp)
                .put("sdpMid", candidate.sdpMid)
                .put("sdpMLineIndex", candidate.sdpMLineIndex)
            sendSignal(JSONObject().put("type", "ice").put("candidate", item))
        }
        override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) {}
        override fun onAddStream(stream: org.webrtc.MediaStream) {}
        override fun onRemoveStream(stream: org.webrtc.MediaStream) {}
        override fun onDataChannel(channel: DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out org.webrtc.MediaStream>) {}
        override fun onTrack(transceiver: RtpTransceiver) {}
    }

    private fun signalingListener() = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {}
        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val msg = JSONObject(text)
                when (msg.optString("type")) {
                    "offer" -> {
                        val sdp = SessionDescription(SessionDescription.Type.OFFER, msg.getString("sdp"))
                        peer?.setRemoteDescription(sdpObserver { success ->
                            if (success) peer?.createAnswer(object : SdpObserver {
                                override fun onCreateSuccess(answer: SessionDescription) {
                                    peer?.setLocalDescription(sdpObserver { localOk ->
                                        if (localOk) sendSignal(JSONObject().put("type", "answer").put("sdp", answer.description))
                                    }, answer)
                                }
                                override fun onSetSuccess() {}
                                override fun onCreateFailure(error: String) { stopSelf() }
                                override fun onSetFailure(error: String) { stopSelf() }
                            }, MediaConstraints())
                        }, sdp)
                    }
                    "ice" -> {
                        val item = msg.getJSONObject("candidate")
                        peer?.addIceCandidate(
                            IceCandidate(item.optString("sdpMid"), item.optInt("sdpMLineIndex"), item.getString("candidate"))
                        )
                    }
                }
            } catch (_: Exception) {
                stopSelf()
            }
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            stopSelf()
        }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            stopSelf()
        }
    }

    private fun sdpObserver(onSet: (Boolean) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) {}
        override fun onSetSuccess() { onSet(true) }
        override fun onCreateFailure(error: String) { onSet(false) }
        override fun onSetFailure(error: String) { onSet(false) }
    }

    private fun sendSignal(message: JSONObject) {
        socket?.send(message.toString())
    }

    override fun onDestroy() {
        try { socket?.close(1000, "User stopped sharing") } catch (_: Exception) {}
        try { capturer?.stopCapture() } catch (_: Exception) {}
        capturer?.dispose()
        videoTrack?.dispose()
        videoSource?.dispose()
        peer?.close()
        peer?.dispose()
        factory?.dispose()
        textureHelper?.dispose()
        egl?.release()
        http.dispatcher.executorService.shutdown()
        super.onDestroy()
    }
}
