package com.example.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider

class MainActivity : AppCompatActivity() {

    companion object {
        var instance: MainActivity? = null
    }

    private lateinit var tvStatusBadge: TextView
    private lateinit var tvLastGesture: TextView
    private lateinit var btnCamera: MaterialButton
    private lateinit var btnOverlay: MaterialButton
    private lateinit var btnToggleControl: MaterialButton
    private lateinit var btnLaunchWithBubble: MaterialButton
    private lateinit var btnSelectApp: MaterialButton
    private lateinit var tvLiveAudit: TextView
    private val auditHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val auditTicker = object : Runnable {
        override fun run() {
            updateLiveAuditBox()
            auditHandler.postDelayed(this, 500L)
        }
    }

    private val requestCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        setContentView(R.layout.activity_main)

        tvStatusBadge = findViewById(R.id.tvStatusBadge)
        tvLastGesture = findViewById(R.id.tvLastGesture)
        btnCamera = findViewById(R.id.btnCameraPermission)
        btnSelectApp = findViewById(R.id.btnSelectTargetApp)

        btnCamera.setOnClickListener {
            requestCamera.launch(Manifest.permission.CAMERA)
        }

        val btnAcc = findViewById<MaterialButton>(R.id.btnAccessibilitySettings)
        btnAcc.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val btnAppInfo = MaterialButton(this).apply {
            text = "Desbloquear Ajustes Restringidos (Info App)"
            textSize = 13f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#263348"))
            setTextColor(Color.parseColor("#F59E0B"))
            setOnClickListener {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                startActivity(intent)
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnAppInfo)

        btnOverlay = MaterialButton(this).apply {
            textSize = 13f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#263348"))
            setTextColor(Color.parseColor("#00E5FF"))
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    startActivity(intent)
                }
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnOverlay)

        btnToggleControl = MaterialButton(this).apply {
            textSize = 14f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setOnClickListener {
                val nextState = !GesturePrefs.isControlEnabled(this@MainActivity)
                GesturePrefs.setControlEnabled(this@MainActivity, nextState)
                FaceControlService.instance?.applyEnabledState(nextState)
                refreshStatus()
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnToggleControl)

        btnLaunchWithBubble = MaterialButton(this).apply {
            textSize = 14f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#00E5FF"))
            setTextColor(Color.parseColor("#0F172A"))
            setOnClickListener {
                launchTargetAppWithBubble()
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnLaunchWithBubble)

        tvLiveAudit = TextView(this).apply {
            textSize = 11.5f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E2E8F0"))
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding(24, 20, 24, 20)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (12 * resources.displayMetrics.density).toInt()
                bottomMargin = (8 * resources.displayMetrics.density).toInt()
            }
            layoutParams = lp
        }
        (btnAcc.parent as? LinearLayout)?.addView(tvLiveAudit)

        val btnCopyAudit = MaterialButton(this).apply {
            text = "COPIAR REPORTE COMPLETO DE AUDITORIA"
            textSize = 13f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#263348"))
            setTextColor(Color.parseColor("#F8FAFC"))
            setOnClickListener {
                val report = buildFallbackOrServiceAudit()
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("FacePilot Audit", report))
                Toast.makeText(this@MainActivity, "Reporte completo copiado al portapapeles", Toast.LENGTH_SHORT).show()
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnCopyAudit)

        val btnTestSwipe = MaterialButton(this).apply {
            text = "PROBAR DESLIZAMIENTO EN PANTALLA AHORA"
            textSize = 13f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#263348"))
            setTextColor(Color.parseColor("#10B981"))
            setOnClickListener {
                val svc = FaceControlService.instance
                if (svc == null) {
                    Toast.makeText(this@MainActivity, "Activa primero el Servicio de Accesibilidad", Toast.LENGTH_SHORT).show()
                } else {
                    val okGestures = svc.hasRealGestureCapability()
                    FaceActionExecutor.execute(svc, GesturePrefs.FaceAction.THREE_QUARTER_UP)
                    Toast.makeText(
                        this@MainActivity,
                        "Prueba ejecutada (canPerformGestures=$okGestures)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnTestSwipe)

        val btnCursorMode = MaterialButton(this).apply {
            text = if (GesturePrefs.isCursorMode(this@MainActivity)) "CURSOR MÓVIL CON CABEZA: ACTIVADO" else "CURSOR MÓVIL CON CABEZA: DESACTIVADO"
            textSize = 13f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#263348"))
            setTextColor(Color.parseColor("#00E5FF"))
            setOnClickListener {
                val next = !GesturePrefs.isCursorMode(this@MainActivity)
                GesturePrefs.setCursorMode(this@MainActivity, next)
                text = if (next) "CURSOR MÓVIL CON CABEZA: ACTIVADO" else "CURSOR MÓVIL CON CABEZA: DESACTIVADO"
                FaceControlService.instance?.refreshCursorVisibility()
            }
        }
        (btnAcc.parent as? LinearLayout)?.addView(btnCursorMode)

        setupSliders()
        setupAppSelector()
        buildGestureRows()
    }

    private fun buildFallbackOrServiceAudit(): String {
        val svc = FaceControlService.instance
        if (svc != null) return svc.buildAuditReport()
        val camOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val ovOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        return buildString {
            appendLine("=== AUDITOR EN VIVO FACEPILOT ===")
            appendLine("Servicio Accesibilidad: DESCONECTADO (Activalo en Ajustes)")
            appendLine("Permiso Camara: $camOk | Permiso Overlay: $ovOk")
            appendLine("Control ON: ${GesturePrefs.isControlEnabled(this@MainActivity)} | ModoCursor: ${GesturePrefs.isCursorMode(this@MainActivity)}")
            appendLine("AppObjetivo: ${GesturePrefs.getTargetAppName(this@MainActivity)} (${GesturePrefs.getTargetPackage(this@MainActivity)})")
            appendLine("--- HISTORIAL EVENTOS ---")
            appendLine(FaceControlService.getAuditHistory())
        }
    }

    private fun updateLiveAuditBox() {
        if (::tvLiveAudit.isInitialized) {
            tvLiveAudit.text = buildFallbackOrServiceAudit()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        updateLiveAuditBox()
        auditHandler.removeCallbacks(auditTicker)
        auditHandler.post(auditTicker)
        FaceControlService.onGestureListener = { label ->
            runOnUiThread {
                tvLastGesture.text = "Último gesto: $label"
                updateLiveAuditBox()
            }
        }
    }

    override fun onPause() {
        auditHandler.removeCallbacks(auditTicker)
        FaceControlService.onGestureListener = null
        super.onPause()
    }

    override fun onDestroy() {
        if (instance == this) instance = null
        super.onDestroy()
    }

    private fun refreshStatus() {
        val camOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val ovOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        val enabled = GesturePrefs.isControlEnabled(this)
        btnCamera.text = if (camOk) "Permiso de Cámara Concedido ✓" else "Conceder Permiso de Cámara"
        btnOverlay.text = if (ovOk) "Ventana Flotante Concedida ✓" else "Permitir Ventana Flotante"
        tvLastGesture.text = "Último gesto: ${FaceControlService.lastDetectedLabel}"

        if (enabled) {
            btnToggleControl.text = "APAGAR CONTROL FACIAL (ENCENDIDO)"
            btnToggleControl.setBackgroundColor(Color.parseColor("#10B981"))
            btnToggleControl.setTextColor(Color.parseColor("#0F172A"))
        } else {
            btnToggleControl.text = "ENCENDER CONTROL FACIAL (APAGADO)"
            btnToggleControl.setBackgroundColor(Color.parseColor("#EF4444"))
            btnToggleControl.setTextColor(Color.parseColor("#F8FAFC"))
        }

        btnLaunchWithBubble.text = "ABRIR ${GesturePrefs.getTargetAppName(this).uppercase()} + BURBUJA"

        val gesturesOk = FaceControlService.instance?.hasRealGestureCapability() == true
        if (FaceControlService.isRunning && camOk && enabled && gesturesOk) {
            tvStatusBadge.text = "ACTIVO"
            tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_active))
        } else if (FaceControlService.isRunning && !gesturesOk) {
            tvStatusBadge.text = "SIN GESTOS"
            tvStatusBadge.setTextColor(Color.parseColor("#F59E0B"))
        } else {
            tvStatusBadge.text = if (!enabled) "APAGADO" else "INACTIVO"
            tvStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.status_inactive))
        }
    }

    private fun launchTargetAppWithBubble() {
        val camOk = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val ovOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        if (!camOk) {
            requestCamera.launch(Manifest.permission.CAMERA)
            return
        }
        if (!ovOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (!FaceControlService.isRunning) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        GesturePrefs.setControlEnabled(this, true)
        FaceControlService.instance?.activateForTargetApp()
        val pkg = GesturePrefs.getTargetPackage(this)
        val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            ?: packageManager.getLaunchIntentForPackage("com.zhiliaoapp.musically.go")
            ?: packageManager.getLaunchIntentForPackage("com.zhiliaoapp.musically")
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
        }
    }

    private fun setupSliders() {
        val tvAngle = findViewById<TextView>(R.id.tvAngleLabel)
        val sliderAngle = findViewById<Slider>(R.id.sliderAngle)
        val savedAngle = GesturePrefs.getAngleThreshold(this).toInt().coerceIn(8, 30).toFloat()
        sliderAngle.value = savedAngle
        tvAngle.text = "Ángulo de activación: ${savedAngle.toInt()}°"
        sliderAngle.addOnChangeListener { _, value, _ ->
            tvAngle.text = "Ángulo de activación: ${value.toInt()}°"
            GesturePrefs.setAngleThreshold(this, value)
        }

        val tvCooldown = findViewById<TextView>(R.id.tvCooldownLabel)
        val sliderCooldown = findViewById<Slider>(R.id.sliderCooldown)
        val rawCd = GesturePrefs.getCooldownMs(this).coerceIn(500L, 3000L)
        val savedCd = ((rawCd / 100L) * 100L).toFloat()
        sliderCooldown.value = savedCd
        tvCooldown.text = "Pausa entre gestos: ${String.format("%.1f", savedCd / 1000f)} s"
        sliderCooldown.addOnChangeListener { _, value, _ ->
            tvCooldown.text = "Pausa entre gestos: ${String.format("%.1f", value / 1000f)} s"
            GesturePrefs.setCooldownMs(this, value.toLong())
        }
    }

    private fun setupAppSelector() {
        btnSelectApp.text = "App rápida: ${GesturePrefs.getTargetAppName(this)} (Cambiar)"
        btnSelectApp.setOnClickListener {
            val pm = packageManager
            val apps = pm.getInstalledApplications(0)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }

            val names = apps.map { pm.getApplicationLabel(it).toString() }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Selecciona la App Rápida")
                .setItems(names) { _, which ->
                    val chosen = apps[which]
                    val label = names[which]
                    GesturePrefs.setTargetApp(this, chosen.packageName, label)
                    btnLaunchWithBubble.text = "ABRIR ${label.uppercase()} + BURBUJA"
                    btnSelectApp.text = "App rápida: $label (Cambiar)"
                }
                .show()
        }
    }

    private fun buildGestureRows() {
        val container = findViewById<LinearLayout>(R.id.containerGestures)
        val actions = GesturePrefs.FaceAction.values()
        val actionLabels = actions.map { it.label }
        val gestureSpinners = mutableListOf<Pair<GesturePrefs.FaceGesture, Spinner>>()

        GesturePrefs.FaceGesture.values().forEach { gesture ->
            val title = TextView(this).apply {
                text = gesture.label
                setTextColor(Color.parseColor("#F8FAFC"))
                textSize = 14f
                setPadding(0, 14, 0, 4)
            }

            val spinner = Spinner(this).apply {
                setBackgroundColor(Color.parseColor("#263348"))
                setPadding(12, 12, 12, 12)
            }

            val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, actionLabels)
            spinner.adapter = adapter
            val currentAction = GesturePrefs.getAction(this, gesture)
            spinner.setSelection(actions.indexOf(currentAction))

            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    (view as? TextView)?.setTextColor(Color.parseColor("#00E5FF"))
                    GesturePrefs.setAction(this@MainActivity, gesture, actions[pos])
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }

            gestureSpinners.add(gesture to spinner)
            container.addView(title)
            container.addView(spinner)
        }

        val btnSaveAll = MaterialButton(this).apply {
            text = "GUARDAR TODOS LOS CAMBIOS ✓"
            textSize = 15f
            cornerRadius = (12 * resources.displayMetrics.density).toInt()
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#0F172A"))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (52 * resources.displayMetrics.density).toInt()
            ).apply {
                topMargin = (20 * resources.displayMetrics.density).toInt()
            }
            layoutParams = lp
            setOnClickListener {
                gestureSpinners.forEach { (gesture, sp) ->
                    val pos = sp.selectedItemPosition
                    if (pos in actions.indices) {
                        GesturePrefs.setAction(this@MainActivity, gesture, actions[pos])
                    }
                }
                findViewById<Slider?>(R.id.sliderAngle)?.let {
                    GesturePrefs.setAngleThreshold(this@MainActivity, it.value)
                }
                findViewById<Slider?>(R.id.sliderCooldown)?.let {
                    GesturePrefs.setCooldownMs(this@MainActivity, it.value.toLong())
                }
                refreshStatus()
                Toast.makeText(
                    this@MainActivity,
                    "Configuración guardada: ${gestureSpinners.size} gestos, sensibilidad y app (${GesturePrefs.getTargetAppName(this@MainActivity)})",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        container.addView(btnSaveAll)
    }
}
