package com.example.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class CrashActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val log = intent.getStringExtra("ERROR_LOG") ?: "Sin detalles de error"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(36, 48, 36, 36)
        }

        val title = TextView(this).apply {
            text = "Auditor de Errores - FacePilot"
            setTextColor(Color.parseColor("#EF4444"))
            textSize = 20f
            setPadding(0, 0, 0, 20)
        }

        val btnCopy = Button(this).apply {
            text = "Copiar reporte de error"
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("CrashLog", log))
                Toast.makeText(this@CrashActivity, "Error copiado al portapapeles", Toast.LENGTH_SHORT).show()
            }
        }

        val scroll = ScrollView(this).apply { setPadding(0, 24, 0, 0) }
        val tvLog = TextView(this).apply {
            text = log
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 12f
            setTextIsSelectable(true)
        }
        scroll.addView(tvLog)

        root.addView(title)
        root.addView(btnCopy)
        root.addView(scroll)
        setContentView(root)
    }
}
