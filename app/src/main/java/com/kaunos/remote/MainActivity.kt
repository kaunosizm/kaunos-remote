package com.kaunos.remote

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            setBackgroundColor(Color.rgb(16, 19, 27))
        }

        val title = TextView(this).apply {
            text = "Kaunos Remote"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val description = TextView(this).apply {
            text = "Güvenli cihaz eşleştirme"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 24)
        }

        val codeInput = EditText(this).apply {
            hint = "Bilgisayardaki 6 haneli kod"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }

        val action = Button(this).apply {
            text = "Kodu doğrula"
            setOnClickListener {
                val code = codeInput.text.toString().trim()
                message.text = if (PairingCode.isValid(code)) {
                    "Kod biçimi doğru. Sunucu bağlantısı ve cihaz sahibi onayı sonraki sürümde eklenecek."
                } else {
                    "Lütfen 6 haneli kod gir."
                }
            }
        }

        val message = TextView(this).apply {
            text = "Bu başlangıç sürümü henüz ekran paylaşmaz veya telefonu kontrol etmez."
            textSize = 14f
            setTextColor(Color.rgb(169, 193, 255))
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 0)
        }

        root.addView(title, match())
        root.addView(description, match())
        root.addView(codeInput, match())
        root.addView(action, match())
        root.addView(message, match())

        setContentView(root)
    }

    private fun match() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}
