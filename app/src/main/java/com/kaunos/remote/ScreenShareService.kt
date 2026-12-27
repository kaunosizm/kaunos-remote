package com.kaunos.remote

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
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
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack

class ScreenShareService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        const val EXTRA_CODE = "pairing_code"
        const val EXTRA_WS_URL = "websocket_url"
        private const val TAG = "KaunosRemote"
        private const val CHANNEL_ID = "kaunos_screen_share"
        private const val NOTIFICATION_ID = 7341
        private const val ACTION_STOP = "com.kaunos.remote.STOP_SCREEN_SHARE"
    }

    private val http = OkHttpClient()
    private val signalLock = Any()
    private val pendingSignals = mutableListOf<String>()
    @Volatile private var socketReady = false
    private var socket: WebSocket? = null
    private var factory: PeerConnectionFactory? = null
    private var peer: PeerConnection? = null
    private var capturer: ScreenCapturerAndroid? = null
    private var videoSource: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var textureHelper: SurfaceTextureHelper? = null
    private var egl: EglBase? = null

    private fun markStage(stage: String) {
        getSharedPreferences("kaunos_debug", MODE_PRIVATE).edit()
            .putString("last_stage", stage).commit()
        Log.i(TAG, "STAGE: $stage")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        markStage("Servis onStartCommand içine girdi")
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
            Log.e(TAG, "Service start rejected: missing projection permission data or WebSocket URL")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        markStage("Servis izin verilerini aldı; bildirim kanalı hazırlanıyor")
        createNotificationChannel()
        val notification = buildNotification("Ekran aktarımı başlatılıyor…")
        if (Build.VERSION.SDK_INT >= 29) {
            markStage("startForeground çağrısından hemen önce")
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            markStage("startForeground çağrısından hemen önce")
            startForeground(NOTIFICATION_ID, notification)
        }

        markStage("Ön plan hizmeti başladı")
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

    private fun buildNotification(message: String): Notification {
        val stopIntent = Intent(this, ScreenShareService::class.java).setAction(ACTION_STOP)
        val pending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Kaunos Remote")
            .setContentText(message)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Durdur", pending)
            .build()
    }

    private fun updateStatus(message: String) {
        Log.i(TAG, message)
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun reportError(where: String, error: Throwable) {
        Log.e(TAG, "$where: ${error.message}", error)
        updateStatus("Hata: $where. Ayrıntı için Android hata kaydı.")
    }

    private fun startWebRtc(data: Intent, resultCode: Int, wsUrl: String) {
        try {
            updateStatus("Ekran yakalama hazırlanıyor…")
            markStage("WebRTC başlatılıyor")
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions()
            )
            markStage("WebRTC fabrikası hazırlanıyor")
            egl = EglBase.create()
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl!!.eglBaseContext, true, true))
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl!!.eglBaseContext))
                .createPeerConnectionFactory()

            val source = factory!!.createVideoSource(true)
            videoSource = source
            textureHelper = SurfaceTextureHelper.create("KaunosScreenCapture", egl!!.eglBaseContext)
                ?: throw IllegalStateException("SurfaceTextureHelper oluşturulamadı")

            capturer = ScreenCapturerAndroid(data, object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.i(TAG, "Android MediaProjection stopped")
                    stopSelf()
                }
            })
            capturer!!.initialize(textureHelper, this, source.capturerObserver)
            markStage("Ekran yakalama başlatılıyor")
            capturer!!.startCapture(1280, 720, 15)
            markStage("Ekran yakalama başladı; WebRTC bağlantısı hazırlanıyor")
            videoTrack = factory!!.createVideoTrack("kaunos-screen", source)

            val iceServers = listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
            )
            val config = PeerConnection.RTCConfiguration(iceServers)
            markStage("PeerConnection oluşturuluyor")
            peer = factory!!.createPeerConnection(config, observer())
                ?: throw IllegalStateException("WebRTC PeerConnection oluşturulamadı")
            peer!!.addTrack(videoTrack, listOf("kaunos-screen-stream"))

            markStage("Telefon WebSocket bağlantısı açılıyor")
            socket = http.newWebSocket(Request.Builder().url(wsUrl).build(), signalingListener())
            updateStatus("Ekran yakalama açık; bilgisayara bağlanılıyor…")
        } catch (e: Exception) {
            reportError("Ekran paylaşımı başlatılamadı", e)
        }
    }

    private fun observer() = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState) {
            Log.d(TAG, "WebRTC signaling state: $state")
        }
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            Log.i(TAG, "WebRTC ICE state: $state")
            if (state == PeerConnection.IceConnectionState.FAILED ||
                state == PeerConnection.IceConnectionState.DISCONNECTED) {
                updateStatus("Bilgisayar bağlantısı kesildi: $state")
            } else if (state == PeerConnection.IceConnectionState.CONNECTED ||
                state == PeerConnection.IceConnectionState.COMPLETED) {
                updateStatus("Bilgisayara bağlandı; ekran aktarılıyor.")
            }
        }
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            Log.d(TAG, "ICE gathering state: $state")
        }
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
        override fun onOpen(webSocket: WebSocket, response: Response) {
            val queued: List<String>
            synchronized(signalLock) {
                socketReady = true
                queued = pendingSignals.toList()
                pendingSignals.clear()
            }
            updateStatus("Sunucuya bağlandı; WebRTC görüşmesi kuruluyor…")
            queued.forEach { message ->
                if (!webSocket.send(message)) {
                    synchronized(signalLock) { pendingSignals.add(message) }
                    Log.w(TAG, "Queued signaling message could not be sent")
                }
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            try {
                val msg = JSONObject(text)
                when (msg.optString("type")) {
                    "offer" -> {
                        markStage("PC bağlantı teklifi telefona ulaştı")
                        val sdp = SessionDescription(SessionDescription.Type.OFFER, msg.getString("sdp"))
                        val connection = peer ?: throw IllegalStateException("WebRTC bağlantısı hazır değil")
                        markStage("WebRTC setRemoteDescription başlıyor")
                        connection.setRemoteDescription(sdpObserver { success ->
                            markStage("WebRTC uzak açıklama sonucu: $success")
                            if (success) {
                                markStage("WebRTC createAnswer başlıyor")
                                connection.createAnswer(object : SdpObserver {
                                    override fun onCreateSuccess(answer: SessionDescription) {
                                        markStage("WebRTC yanıtı oluşturuldu; yerel açıklama ayarlanıyor")
                                        connection.setLocalDescription(sdpObserver { localOk ->
                                            markStage("WebRTC yerel açıklama sonucu: $localOk")
                                            if (localOk) {
                                                sendSignal(JSONObject().put("type", "answer").put("sdp", answer.description))
                                            } else {
                                                updateStatus("WebRTC yerel açıklaması ayarlanamadı.")
                                            }
                                        }, answer)
                                    }
                                    override fun onSetSuccess() {}
                                    override fun onCreateFailure(error: String) {
                                        updateStatus("WebRTC yanıtı oluşturulamadı: $error")
                                    }
                                    override fun onSetFailure(error: String) {
                                        updateStatus("WebRTC yanıtı ayarlanamadı: $error")
                                    }
                                }, MediaConstraints())
                            } else {
                                updateStatus("Bilgisayarın bağlantı teklifi kabul edilemedi.")
                            }
                        }, sdp)
                    }
                    "ice" -> {
                        val item = msg.getJSONObject("candidate")
                        val candidate = IceCandidate(
                            item.optString("sdpMid"),
                            item.optInt("sdpMLineIndex"),
                            item.getString("candidate")
                        )
                        if (peer?.addIceCandidate(candidate) != true) {
                            Log.w(TAG, "Remote ICE candidate was not accepted")
                        }
                    }
                    else -> Log.w(TAG, "Unknown signaling message: ${msg.optString("type")}")
                }
            } catch (e: Exception) {
                reportError("Sinyal mesajı işlenemedi", e)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            synchronized(signalLock) { socketReady = false }
            reportError("Sunucu WebSocket bağlantısı başarısız", t)
            Log.e(TAG, "WebSocket HTTP response: ${response?.code}")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            synchronized(signalLock) { socketReady = false }
            updateStatus("Sunucu bağlantısı kapandı ($code). Paylaşımı durdurabilirsin.")
        }
    }

    private fun sdpObserver(onSet: (Boolean) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) {}
        override fun onSetSuccess() { onSet(true) }
        override fun onCreateFailure(error: String) {
            Log.e(TAG, "SDP create failed: $error")
            onSet(false)
        }
        override fun onSetFailure(error: String) {
            Log.e(TAG, "SDP set failed: $error")
            onSet(false)
        }
    }

    private fun sendSignal(message: JSONObject) {
        val payload = message.toString()
        synchronized(signalLock) {
            val current = socket
            if (!socketReady || current == null || !current.send(payload)) {
                pendingSignals.add(payload)
                Log.d(TAG, "Signaling message queued until WebSocket is ready")
            }
        }
    }

    override fun onDestroy() {
        synchronized(signalLock) { socketReady = false; pendingSignals.clear() }
        try { socket?.close(1000, "User stopped sharing") } catch (_: Exception) {}
        try { capturer?.stopCapture() } catch (e: Exception) { Log.w(TAG, "stopCapture failed", e) }
        try { capturer?.dispose() } catch (e: Exception) { Log.w(TAG, "capturer dispose failed", e) }
        try { videoTrack?.dispose() } catch (_: Exception) {}
        try { videoSource?.dispose() } catch (_: Exception) {}
        try { peer?.close(); peer?.dispose() } catch (_: Exception) {}
        try { factory?.dispose() } catch (_: Exception) {}
        try { textureHelper?.dispose() } catch (_: Exception) {}
        try { egl?.release() } catch (_: Exception) {}
        http.dispatcher.executorService.shutdown()
        super.onDestroy()
    }
}
