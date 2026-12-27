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
import android.widget.LinearLayout
import android.widget.TextView
import com.google.zxing.integration.android.IntentIntegrator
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
    companion object {
        private const val SERVER_BASE = "https://kaunos-remote.onrender.com"
    }

    private val http = OkHttpClient()
    private lateinit var message: TextView
    private var pendingToken: String? = null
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
            text = "Bilgisayardaki QR kodu tara; bağlantı telefon sahibinin onayıyla başlar."
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 18)
        }
        val scan = Button(this).apply {
            text = "QR KODU TARA"
            setOnClickListener { scanQr() }
        }
        val stop = Button(this).apply {
            text = "Paylaşımı durdur"
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenShareService::class.java))
                message.text = "Ekran paylaşımı durduruldu."
            }
        }
        message = TextView(this).apply {
            text = "PC ekranındaki QR kodu tara."
            textSize = 14f
            setTextColor(Color.rgb(169, 193, 255))
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 0)
        }
        root.addView(title, match())
        root.addView(description, match())
        root.addView(scan, match())
        root.addView(stop, match())
        root.addView(message, match())
        setContentView(root)

        val previousStage = getSharedPreferences("kaunos_debug", MODE_PRIVATE)
            .getString("last_stage", null)
        if (!previousStage.isNullOrBlank()) {
            message.text = "Önceki denemenin son aşaması: $previousStage"
        }
    }

    private fun scanQr() {
        IntentIntegrator(this)
            .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
            .setPrompt("Bilgisayardaki Kaunos Remote QR kodunu tara")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
            .initiateScan()
    }

    @Deprecated("ZXing scanner result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val scan = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (scan != null) {
            val token = scan.contents?.trim()
            if (token.isNullOrBlank()) {
                message.text = "QR taraması iptal edildi."
            } else if (!token.matches(Regex("^[A-Za-z0-9_-]{40,50}$"))) {
                message.text = "Bu QR kodu geçerli bir Kaunos Remote bağlantısı değil."
            } else {
                claimAndRequestConsent(token)
            }
            return
        }

        if (requestCode != captureRequest) return
        if (resultCode != RESULT_OK || data == null) {
            message.text = "Ekran paylaşımı izni verilmedi."
            return
        }
        val token = pendingToken ?: run {
            message.text = "Eşleştirme bilgisi bulunamadı. QR kodu yeniden tara."
            return
        }
        val wsBase = SERVER_BASE.replaceFirst("https://", "wss://")
        val service = Intent(this, ScreenShareService::class.java).apply {
            putExtra(ScreenShareService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenShareService.EXTRA_PROJECTION_DATA, data)
            putExtra(ScreenShareService.EXTRA_CODE, token)
            putExtra(ScreenShareService.EXTRA_WS_URL, "$wsBase/ws/$token/android")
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

    private fun claimAndRequestConsent(token: String) {
        pendingToken = token
        getSharedPreferences("kaunos_debug", MODE_PRIVATE).edit()
            .putString("last_stage", "QR eşleştirmesi doğrulanıyor").commit()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationRequest)
            message.text = "Ekran paylaşımı bildirimi için izin vermelisin."
            return
        }

        message.text = "QR kod doğrulanıyor…"
        val body = JSONObject().put("code", token).toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$SERVER_BASE/pairings/claim").post(body).build()
        http.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread { message.text = "Sunucuya ulaşılamadı: ${e.message}" }
            }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    runOnUiThread {
                        if (!it.isSuccessful) {
                            message.text = "QR kodun süresi dolmuş veya daha önce kullanılmış. PC'den yeni QR kodu tara."
                        } else {
                            message.text = "Şimdi Android ekran paylaşımı iznini onayla."
                            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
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
                val token = pendingToken
                if (token != null) claimAndRequestConsent(token)
                else message.text = "Bildirim izni verildi. PC'deki QR kodu tara."
            } else {
                message.text = "Bildirim izni verilmedi. Ekran paylaşımı güvenli şekilde başlatılamaz."
            }
        }
    }

    private fun match() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}
