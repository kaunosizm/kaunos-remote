package com.kaunos.remote

import android.app.Activity
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException

class MainActivity : Activity() {
    private val http = OkHttpClient()
    private lateinit var serverInput: EditText
    private lateinit var codeInput: EditText
    private lateinit var message: TextView
    private val captureRequest = 4102
    private val notificationRequest = 4103

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 30, 28, 30)
            setBackgroundColor(Color.rgb(16, 19, 27))
        }
        val title = TextView(this).apply {
            text = "Kaunos Remote"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val description = TextView(this).apply {
            text = "Telefon ekranını bilgisayara güvenli şekilde paylaş"
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 18)
        }
        serverInput = EditText(this).apply {
            hint = "Sunucu: https://adresin veya http://LAN-IP:8000"
            setSingleLine(true)
            setText("https://kaunos-remote.onrender.com")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        codeInput = EditText(this).apply {
            hint = "Bilgisayardaki 6 haneli kod"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        val action = Button(this).apply {
            text = "Ekranımı paylaş"
            setOnClickListener { claimAndRequestConsent() }
        }
        val stop = Button(this).apply {
            text = "Paylaşımı durdur"
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenShareService::class.java))
                message.text = "Ekran paylaşımı durduruldu."
            }
        }
        message = TextView(this).apply {
            text = "Paylaşım yalnızca Android'in sistem izin penceresinde onay verdikten sonra başlar."
            textSize = 14f
            setTextColor(Color.rgb(169, 193, 255))
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 0)
        }
        root.addView(title, match())
        root.addView(description, match())
        root.addView(serverInput, match())
        root.addView(codeInput, match())
        root.addView(action, match())
        root.addView(stop, match())
        root.addView(message, match())
        setContentView(root)
        val previousStage = getSharedPreferences("kaunos_debug", MODE_PRIVATE)
            .getString("last_stage", null)
        if (!previousStage.isNullOrBlank()) {
            message.text = "Önceki denemenin son aşaması: $previousStage"
        }
    }

    private fun claimAndRequestConsent() {
        getSharedPreferences("kaunos_debug", MODE_PRIVATE).edit()
            .putString("last_stage", "Kod doğrulaması başlatıldı").commit()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationRequest)
            message.text = "Ekran paylaşımı bildirimi için izin vermelisin."
            return
        }
        val base = serverInput.text.toString().trim().trimEnd('/')
        val code = codeInput.text.toString().trim()
        if (!base.startsWith("http://") && !base.startsWith("https://")) {
            message.text = "Sunucu adresi http:// veya https:// ile başlamalı."
            return
        }
        if (!PairingCode.isValid(code)) {
            message.text = "Bilgisayardaki 6 haneli kodu gir."
            return
        }

        message.text = "Kod doğrulanıyor…"
        val body = JSONObject().put("code", code).toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$base/pairings/claim").post(body).build()
        http.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread { message.text = "Sunucuya ulaşılamadı: ${e.message}" }
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    runOnUiThread {
                        if (!it.isSuccessful) {
                            message.text = "Kod geçersiz, süresi dolmuş veya daha önce kullanılmış."
                        } else {
                            message.text = "Şimdi Android ekran paylaşımı iznini onayla."
                            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                            @Suppress("DEPRECATION")
                            getSharedPreferences("kaunos_debug", MODE_PRIVATE).edit()
                                .putString("last_stage", "Android ekran paylaşımı izni açıldı").commit()
                            startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
                        }
                    }
                }
            }
        })
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == notificationRequest) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                message.text = "Bildirim izni verildi. Tekrar Ekranımı paylaş düğmesine bas."
            } else {
                message.text = "Bildirim izni verilmedi. Ekran paylaşımı güvenli şekilde başlatılamaz."
            }
        }
    }

    @Deprecated("Required for MediaProjection consent result on supported Android versions")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != captureRequest) return
        if (resultCode != RESULT_OK || data == null) {
            message.text = "Ekran paylaşımı izni verilmedi."
            return
        }
        val code = codeInput.text.toString().trim()
        val base = serverInput.text.toString().trim().trimEnd('/')
        val wsBase = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        val service = Intent(this, ScreenShareService::class.java).apply {
            putExtra(ScreenShareService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenShareService.EXTRA_PROJECTION_DATA, data)
            putExtra(ScreenShareService.EXTRA_CODE, code)
            putExtra(ScreenShareService.EXTRA_WS_URL, "$wsBase/ws/$code/android")
        }
        try {
            getSharedPreferences("kaunos_debug", MODE_PRIVATE).edit()
                .putString("last_stage", "Ekran paylaşımı servisi başlatılıyor").commit()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service)
            else startService(service)
            getSharedPreferences("kaunos_debug", MODE_PRIVATE).edit()
                .putString("last_stage", "Servis başlatma isteği gönderildi").commit()
            message.text = "Ekran paylaşımı başlatılıyor. Bildirimden veya uygulamadan durdurabilirsin."
        } catch (e: Exception) {
            message.text = "Android hizmeti başlatamadı: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun match() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}
