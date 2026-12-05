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
    private var tvPilotFaceIcon: TextView? = null
    private var tvPilotMetrics: TextView? = null
    private var tvPilotStepTitle: TextView? = null
    private var btnPilotOkNext: MaterialButton? = null
    private var isPilotRunning = false
    private var pilotStepIndex = 0
    private var pilotStepDetected = false
    private val pilotSteps = listOf(
        Pair("MOUTH", "Paso 1/12: Abre la boca"),
        Pair("HEAD_UP_SLOW", "Paso 2/12: Sube la cabeza LENTO"),
        Pair("HEAD_UP_FAST", "Paso 3/12: Sube la cabeza RÁPIDO"),
        Pair("HEAD_DOWN_SLOW", "Paso 4/12: Baja la cabeza LENTO"),
        Pair("HEAD_DOWN_FAST", "Paso 5/12: Baja la cabeza RÁPIDO"),
        Pair("HEAD_LEFT", "Paso 6/12: Gira cabeza a la IZQUIERDA"),
        Pair("HEAD_RIGHT", "Paso 7/12: Gira cabeza a la DERECHA"),
        Pair("BLINK_1S", "Paso 8/15: Cierra ojos 1 SEGUNDO (1 beep)"),
        Pair("BLINK_2S", "Paso 9/15: Cierra ojos 2 SEGUNDOS (2 beeps)"),
        Pair("BLINK_3S", "Paso 10/15: Cierra ojos 3 SEGUNDOS (3 beeps)"),
        Pair("BLINK_4S", "Paso 11/15: Cierra ojos 4 SEGUNDOS (4 beeps)"),
        Pair("TILT", "Paso 12/15: Inclina la cabeza a un lado"),
        Pair("SMILE", "Paso 13/15: Haz una SONRISA"),
        Pair("TONGUE_ONCE", "Paso 14/15: Saca la lengua 1 VEZ"),
        Pair("TONGUE_DOUBLE", "Paso 15/15: Saca la lengua 2 VECES seguidas")
    )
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
        FaceControlService.onLiveTelemetryListener = { mouthOpen, pitchDeg, speedDegSec, reactionMs, rawPayload ->
            runOnUiThread {
                val parts = rawPayload.split("|", limit = 2)
                val pose = parts.getOrElse(0) { "NEUTRAL" }
                val label = parts.getOrElse(1) { rawPayload }
                animatePilotAvatar(pose, mouthOpen)
                checkPilotStepMatch(pose, label, speedDegSec)
                val statusTag = if (pilotStepDetected) "✅ DETECTADO — Pulsa OK" else "⏳ Esperando gesto..."
                tvPilotMetrics?.text = "$statusTag\nDetectado: $label\nReacción: ${reactionMs} ms | Ángulo: ${pitchDeg.toInt()}° | Vel: ${speedDegSec.toInt()}°/s"
            }
        }
    }

    override fun onPause() {
        auditHandler.removeCallbacks(auditTicker)
        FaceControlService.onGestureListener = null
        FaceControlService.onLiveTelemetryListener = null
        if (isPilotRunning) {
            isPilotRunning = false
            FaceControlService.instance?.setPilotTestMode(false)
        }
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
        buildAdvancedCalibrationAndPilot(sliderCooldown.parent as? LinearLayout)
    }

    private fun buildAdvancedCalibrationAndPilot(parent: LinearLayout?) {
        parent ?: return
        val dp = resources.displayMetrics.density

        val pilotHeader = TextView(this).apply {
            text = "Prueba Piloto en Tiempo Real (Sin clics)"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 15f
            setPadding(0, (18 * dp).toInt(), 0, (8 * dp).toInt())
        }
        parent.addView(pilotHeader)

        val pilotRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B1120"))
            setPadding((14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
        }

        val iconView = TextView(this).apply {
            text = "😐"
            textSize = 36f
            gravity = android.view.Gravity.CENTER
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding((14 * dp).toInt(), (8 * dp).toInt(), (14 * dp).toInt(), (8 * dp).toInt())
        }
        tvPilotFaceIcon = iconView

        val metricsView = TextView(this).apply {
            text = "Estado: En espera\nAbre la boca para medir reacción en ms"
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 12.5f
            setPadding((14 * dp).toInt(), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        tvPilotMetrics = metricsView

        pilotRow.addView(iconView)
        pilotRow.addView(metricsView)
        parent.addView(pilotRow)

        val stepTitleView = TextView(this).apply {
            text = pilotSteps[0].second
            setTextColor(Color.parseColor("#FACC15"))
            textSize = 14f
            setPadding((6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt(), (4 * dp).toInt())
        }
        tvPilotStepTitle = stepTitleView
        parent.addView(stepTitleView)

        val okBtn = MaterialButton(this).apply {
            text = "OK — SIGUIENTE PASO (1/15)"
            textSize = 13f
            cornerRadius = (12 * dp).toInt()
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.WHITE)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (4 * dp).toInt() }
            layoutParams = lp
            setOnClickListener {
                pilotStepIndex = (pilotStepIndex + 1) % pilotSteps.size
                pilotStepDetected = false
                tvPilotStepTitle?.text = pilotSteps[pilotStepIndex].second
                text = "OK — SIGUIENTE PASO (${pilotStepIndex + 1}/${pilotSteps.size})"
                setBackgroundColor(Color.parseColor("#334155"))
                setTextColor(Color.WHITE)
            }
        }
        btnPilotOkNext = okBtn
        parent.addView(okBtn)

        val btnPilot = MaterialButton(this).apply {
            text = "INICIAR PRUEBA PILOTO EN VIVO"
            textSize = 13f
            cornerRadius = (12 * dp).toInt()
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#0F172A"))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * dp).toInt() }
            layoutParams = lp
            setOnClickListener {
                val svc = FaceControlService.instance
                if (svc == null) {
                    Toast.makeText(this@MainActivity, "Activa primero Accesibilidad", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                isPilotRunning = !isPilotRunning
                if (isPilotRunning) FaceControlService.calibrateNeutralPose()
                svc.setPilotTestMode(isPilotRunning)
                text = if (isPilotRunning) "DETENER PRUEBA PILOTO EN VIVO" else "INICIAR PRUEBA PILOTO EN VIVO"
                setBackgroundColor(if (isPilotRunning) Color.parseColor("#EF4444") else Color.parseColor("#10B981"))
                setTextColor(if (isPilotRunning) Color.WHITE else Color.parseColor("#0F172A"))
            }
        }
        parent.addView(btnPilot)

        val btnCalibrateZero = MaterialButton(this).apply {
            text = "CALIBRAR POSTURA NEUTRA (0°)"
            textSize = 12.5f
            cornerRadius = (12 * dp).toInt()
            setBackgroundColor(Color.parseColor("#0284C7"))
            setTextColor(Color.WHITE)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * dp).toInt() }
            layoutParams = lp
            setOnClickListener {
                FaceControlService.calibrateNeutralPose()
                Toast.makeText(this@MainActivity, "Postura actual fijada como 0° neutro", Toast.LENGTH_SHORT).show()
            }
        }
        parent.addView(btnCalibrateZero)

        val rawFast = GesturePrefs.getFastSpeedThreshold(this).coerceIn(25f, 110f)
        val curFast = (25 + (((rawFast - 25f) / 5f).toInt() * 5)).toFloat().coerceIn(25f, 110f)
        val tvFast = TextView(this).apply {
            text = "Umbral movimiento rápido: ${curFast.toInt()} °/s"
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(0, (14 * dp).toInt(), 0, 0)
        }
        val slFast = Slider(this).apply {
            valueFrom = 25f; valueTo = 110f; stepSize = 5f; value = curFast
            addOnChangeListener { _, v, _ ->
                tvFast.text = "Umbral movimiento rápido: ${v.toInt()} °/s"
                GesturePrefs.setFastSpeedThreshold(this@MainActivity, v)
            }
        }
        parent.addView(tvFast); parent.addView(slFast)

        val rawMouthInt = (GesturePrefs.getMouthSensitivity(this) * 1000f).toInt().coerceIn(30, 140)
        val curMouthInt = 30 + (((rawMouthInt - 30) / 5) * 5)
        val tvMouth = TextView(this).apply {
            text = "Sensibilidad apertura boca: ${String.format("%.3f", curMouthInt / 1000f)}"
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(0, (8 * dp).toInt(), 0, 0)
        }
        val slMouth = Slider(this).apply {
            valueFrom = 30f; valueTo = 140f; stepSize = 5f; value = curMouthInt.toFloat()
            addOnChangeListener { _, v, _ ->
                val ratio = v / 1000f
                tvMouth.text = "Sensibilidad apertura boca: ${String.format("%.3f", ratio)}"
                GesturePrefs.setMouthSensitivity(this@MainActivity, ratio)
            }
        }
        parent.addView(tvMouth); parent.addView(slMouth)

        val rawEyePct = (GesturePrefs.getEyeCloseThreshold(this) * 100f).toInt().coerceIn(25, 60)
        val curEyePct = 25 + (((rawEyePct - 25) / 5) * 5)
        val tvEyeClose = TextView(this).apply {
            text = "Sensibilidad cierre de ojos: $curEyePct% (mayor = más fácil)"
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, (10 * dp).toInt(), 0, 0)
        }
        val slEyeClose = Slider(this).apply {
            valueFrom = 25f; valueTo = 60f; stepSize = 5f; value = curEyePct.toFloat()
            addOnChangeListener { _, v, _ ->
                tvEyeClose.text = "Sensibilidad cierre de ojos: ${v.toInt()}% (mayor = más fácil)"
                GesturePrefs.setEyeCloseThreshold(this@MainActivity, v / 100f)
            }
        }
        parent.addView(tvEyeClose); parent.addView(slEyeClose)

        val rawBlink = GesturePrefs.getBlinkHoldMs(this).toInt().coerceIn(120, 700)
        val curBlink = 120 + (((rawBlink - 120) / 20) * 20)
        val tvBlink = TextView(this).apply {
            text = "Tiempo parpadeo sostenido: $curBlink ms"
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(0, (8 * dp).toInt(), 0, 0)
        }
        val slBlink = Slider(this).apply {
            valueFrom = 120f; valueTo = 700f; stepSize = 20f; value = curBlink.toFloat()
            addOnChangeListener { _, v, _ ->
                tvBlink.text = "Tiempo parpadeo sostenido: ${v.toInt()} ms"
                GesturePrefs.setBlinkHoldMs(this@MainActivity, v.toLong())
            }
        }
        parent.addView(tvBlink); parent.addView(slBlink)

        val rawDouble = GesturePrefs.getDoubleGestureWindowMs(this).toInt().coerceIn(500, 1600)
        val curDouble = 500 + (((rawDouble - 500) / 50) * 50)
        val tvDouble = TextView(this).apply {
            text = "Ventana doble gesto lengua (2x): $curDouble ms"
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(0, (8 * dp).toInt(), 0, 0)
        }
        val slDouble = Slider(this).apply {
            valueFrom = 500f; valueTo = 1600f; stepSize = 50f; value = curDouble.toFloat()
            addOnChangeListener { _, v, _ ->
                tvDouble.text = "Ventana doble gesto lengua (2x): ${v.toInt()} ms"
                GesturePrefs.setDoubleGestureWindowMs(this@MainActivity, v.toLong())
            }
        }
        parent.addView(tvDouble); parent.addView(slDouble)
    }

    private fun animatePilotAvatar(pose: String, mouthOpen: Boolean) {
        val icon = tvPilotFaceIcon ?: return
        var tx = 0f
        var ty = 0f
        var rot = 0f
        var emoji = if (mouthOpen) "😮" else "😐"
        when (pose) {
            "MOUTH" -> emoji = "😮"
            "TONGUE" -> emoji = "😛"
            "BLINK" -> emoji = "😑"
            "SMILE" -> emoji = "😄"
            "UP" -> { emoji = "🙄"; ty = -18f }
            "DOWN" -> { emoji = "😔"; ty = 18f }
            "LEFT" -> { emoji = "👈"; tx = -22f }
            "RIGHT" -> { emoji = "👉"; tx = 22f }
            "TILT_L" -> { emoji = "🙃"; rot = -22f }
            "TILT_R" -> { emoji = "🙃"; rot = 22f }
        }
        icon.text = emoji
        icon.translationX = tx
        icon.translationY = ty
        icon.rotation = rot
        icon.setBackgroundColor(
            if (pose != "NEUTRAL" || mouthOpen) Color.parseColor("#10B981") else Color.parseColor("#1E293B")
        )
    }

    private fun checkPilotStepMatch(pose: String, label: String, speedDegSec: Float) {
        if (!isPilotRunning || pilotStepDetected) return
        val fastThresh = GesturePrefs.getFastSpeedThreshold(this)
        val expected = pilotSteps[pilotStepIndex].first
        val matched = when (expected) {
            "MOUTH" -> pose == "MOUTH" || label.contains("Boca", ignoreCase = true)
            "HEAD_UP_SLOW" -> pose == "UP" && speedDegSec < fastThresh
            "HEAD_UP_FAST" -> pose == "UP" && speedDegSec >= fastThresh
            "HEAD_DOWN_SLOW" -> pose == "DOWN" && speedDegSec < fastThresh
            "HEAD_DOWN_FAST" -> pose == "DOWN" && speedDegSec >= fastThresh
            "HEAD_LEFT" -> pose == "LEFT"
            "HEAD_RIGHT" -> pose == "RIGHT"
            "BLINK_1S" -> label.contains("1 Seg", ignoreCase = true)
            "BLINK_2S" -> label.contains("2 Seg", ignoreCase = true)
            "BLINK_3S" -> label.contains("3 Seg", ignoreCase = true)
            "BLINK_4S" -> label.contains("4 Seg", ignoreCase = true)
            "TILT" -> pose == "TILT_L" || pose == "TILT_R"
            "BLINK" -> pose == "BLINK"
            "SMILE" -> pose == "SMILE"
            "TONGUE_ONCE" -> pose == "TONGUE" || label.contains("Lengua", ignoreCase = true)
            "TONGUE_DOUBLE" -> label.contains("2 Veces", ignoreCase = true) || pose == "TONGUE"
            else -> false
        }
        if (matched) {
            pilotStepDetected = true
            btnPilotOkNext?.setBackgroundColor(Color.parseColor("#22C55E"))
            btnPilotOkNext?.setTextColor(Color.parseColor("#0F172A"))
            btnPilotOkNext?.text = "✅ ¡DETECTADO! PULSA OK (${pilotStepIndex + 1}/${pilotSteps.size})"
        }
    }

    private fun setupAppSelector() {
        btnSelectApp.text = "App rápida: ${GesturePrefs.getTargetAppName(this)} (Cambiar)"
        btnSelectApp.setOnClickListener {
            val pm = packageManager
            val apps = pm.getInstalledApplications(0)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }

            val names = apps.map { pm.getApplicationLabel(it).toString() }
            val dp = resources.displayMetrics.density
            val iconSize = (36 * dp).toInt()
            val pad = (12 * dp).toInt()

            val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names) {
                override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                    val tv = super.getView(position, convertView, parent) as TextView
                    val appInfo = apps[position]
                    val icon = pm.getApplicationIcon(appInfo)
                    icon.setBounds(0, 0, iconSize, iconSize)
                    tv.setCompoundDrawables(icon, null, null, null)
                    tv.compoundDrawablePadding = pad
                    tv.text = names[position]
                    tv.textSize = 15f
                    tv.setPadding(pad, pad, pad, pad)
                    return tv
                }
            }

            AlertDialog.Builder(this)
                .setTitle("Selecciona la App Rápida")
                .setAdapter(adapter) { _, which ->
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
        val dp = resources.displayMetrics.density
        val actions = GesturePrefs.FaceAction.values()
        val actionLabels = actions.map { it.label }
        val gestureSpinners = mutableMapOf<GesturePrefs.FaceGesture, Spinner>()
        val gestureTitles = mutableMapOf<GesturePrefs.FaceGesture, TextView>()
        var isSyncingSpinners = false

        val tvActiveSummary = TextView(this).apply {
            setTextColor(Color.parseColor("#A7F3D0"))
            setBackgroundColor(Color.parseColor("#064E3B"))
            textSize = 12.5f
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
            layoutParams = lp
        }
        container.addView(tvActiveSummary)

        fun styleMasterPill(btn: androidx.appcompat.widget.SwitchCompat, on: Boolean) {
            btn.text = if (on) "ON" else "OFF"
            btn.setTextColor(if (on) Color.parseColor("#062E22") else Color.parseColor("#CBD5E1"))
            btn.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(if (on) Color.parseColor("#10B981") else Color.parseColor("#1E293B"))
                setStroke((1.5f * dp).toInt(), if (on) Color.parseColor("#34D399") else Color.parseColor("#475569"))
            }
        }

        fun refreshRowHighlights() {
            val activeList = mutableListOf<String>()
            GesturePrefs.FaceGesture.values().forEach { g ->
                val cat = GesturePrefs.getCategoryForGesture(g)
                val mod = when (cat) {
                    "accel" -> "accel"
                    "gyro" -> "gyro"
                    else -> "face"
                }
                val modOn = GesturePrefs.isModuleEnabled(this@MainActivity, mod)
                val catOn = modOn && (mod != "face" || GesturePrefs.isCategoryEnabled(this@MainActivity, cat))
                val act = GesturePrefs.getAction(this@MainActivity, g)
                val isOn = act != GesturePrefs.FaceAction.NONE
                gestureTitles[g]?.apply {
                    text = if (isOn && catOn) "🟢 ${g.label}" else if (isOn) "⏸️ ${g.label} (OFF)" else "⚪ ${g.label}"
                    setTextColor(if (isOn && catOn) Color.parseColor("#34D399") else Color.parseColor("#94A3B8"))
                    alpha = if (catOn) 1.0f else 0.55f
                }
                gestureSpinners[g]?.apply {
                    setBackgroundColor(if (isOn && catOn) Color.parseColor("#1E3A5F") else Color.parseColor("#1E293B"))
                    alpha = if (catOn) 1.0f else 0.55f
                }
                if (isOn && catOn) activeList.add("${g.label} → ${act.label}")
            }
            tvActiveSummary.text = if (activeList.isEmpty()) "Gestos activos (0)" else "Gestos activos (${activeList.size}):\n" + activeList.joinToString("\n")
        }
        fun addGestureRowTo(target: LinearLayout, gesture: GesturePrefs.FaceGesture) {
            val title = TextView(this).apply {
                text = "⚪ ${gesture.label}"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 13.5f
                setPadding((4 * dp).toInt(), (10 * dp).toInt(), 0, (4 * dp).toInt())
            }
            val spinner = Spinner(this).apply {
                setBackgroundColor(Color.parseColor("#1E293B"))
                setPadding(12, 12, 12, 12)
            }
            spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, actionLabels)
            spinner.setSelection(actions.indexOf(GesturePrefs.getAction(this, gesture)))
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    val chosenAction = actions[pos]
                    (view as? TextView)?.setTextColor(
                        if (chosenAction == GesturePrefs.FaceAction.NONE) Color.parseColor("#94A3B8")
                        else Color.parseColor("#00E5FF")
                    )
                    if (isSyncingSpinners) return
                    GesturePrefs.setAction(this@MainActivity, gesture, chosenAction)
                    refreshRowHighlights()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
            gestureTitles[gesture] = title
            gestureSpinners[gesture] = spinner
            target.addView(title)
            if (gesture == GesturePrefs.FaceGesture.BLINK_BOTH || gesture == GesturePrefs.FaceGesture.EYES_LOOK_UP) {
                val isB = gesture == GesturePrefs.FaceGesture.BLINK_BOTH
                val ini = if (isB) GesturePrefs.getBlinkBothSec(this@MainActivity) else GesturePrefs.getEyesLookUpSec(this@MainActivity)
                val pre = if (isB) "⏱️ Tiempo ojos cerrados:" else "⏱️ Tiempo mirando arriba:"
                val tv = TextView(this@MainActivity).apply {
                    text = "$pre ${ini}s (1s - 5s)"
                    setTextColor(Color.parseColor("#38BDF8"))
                    textSize = 12f
                    setPadding((12 * dp).toInt(), (2 * dp).toInt(), 0, 0)
                }
                val sl = Slider(this@MainActivity).apply {
                    valueFrom = 1f; valueTo = 5f; stepSize = 1f; value = ini.toFloat()
                    addOnChangeListener { _, v, _ ->
                        val sec = v.toInt()
                        tv.text = "$pre ${sec}s (1s - 5s)"
                        if (isB) GesturePrefs.setBlinkBothSec(this@MainActivity, sec) else GesturePrefs.setEyesLookUpSec(this@MainActivity, sec)
                    }
                }
                target.addView(tv); target.addView(sl)
            }
            target.addView(spinner)
            val isTiltOrGyro = (gesture.name.startsWith("ACCEL_TILT_") || gesture.name.startsWith("GYRO_"))
            if (isTiltOrGyro) {
                val initDeg = GesturePrefs.getGestureAngle(this@MainActivity, gesture).toInt().coerceIn(8, 45).toFloat()
                val tvDeg = TextView(this).apply {
                    text = "📐 Ángulo de inclinación: ${initDeg.toInt()}°"
                    setTextColor(Color.parseColor("#38BDF8"))
                    textSize = 12f
                    setPadding((10 * dp).toInt(), (4 * dp).toInt(), 0, 0)
                }
                val slDeg = Slider(this).apply {
                    valueFrom = 8f; valueTo = 45f; stepSize = 1f; value = initDeg
                    addOnChangeListener { _, v, _ ->
                        tvDeg.text = "📐 Ángulo de inclinación: ${v.toInt()}°"
                        GesturePrefs.setGestureAngle(this@MainActivity, gesture, v)
                    }
                }
                target.addView(tvDeg)
                target.addView(slDeg)
            }
        }

        fun buildMasterModuleCard(modKey: String, modTitle: String, modSub: String, accentHex: String): LinearLayout {
            val outer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#0B1120"))
                setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (12 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (14 * dp).toInt() }
            }
            val topBar = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val bodyBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.VISIBLE
                setPadding(0, (8 * dp).toInt(), 0, 0)
            }
            val titleCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    bodyBox.visibility = if (bodyBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
            }
            titleCol.addView(TextView(this).apply {
                text = modTitle
                setTextColor(Color.parseColor(accentHex))
                textSize = 14.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            titleCol.addView(TextView(this).apply {
                text = modSub
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 11.5f
            })
            val masterSwitch = androidx.appcompat.widget.SwitchCompat(this).apply {
                val initOn = GesturePrefs.isModuleEnabled(this@MainActivity, modKey)
                isChecked = initOn
                textSize = 12f
                setPadding((14 * dp).toInt(), (5 * dp).toInt(), (12 * dp).toInt(), (5 * dp).toInt())
                styleMasterPill(this, initOn)
                setOnCheckedChangeListener { _, checked ->
                    GesturePrefs.setModuleEnabled(this@MainActivity, modKey, checked)
                    styleMasterPill(this, checked)
                    FaceControlService.instance?.refreshActiveModules()
                    refreshRowHighlights()
                }
            }
            topBar.addView(titleCol); topBar.addView(masterSwitch)
            outer.addView(topBar); outer.addView(bodyBox)
            container.addView(outer)
            return bodyBox
        }
        val faceMasterBody = buildMasterModuleCard("face", "📷 1. MOVIMIENTO FACIAL (7 Grupos) ▾", "Cabeza, ojos, sonrisa, boca y lengua • Toca para plegar", "#00E5FF")
        val categories = listOf(
            Triple("head_basic", "🧭 1. CABEZA: DIRECCIÓN BÁSICA", listOf(GesturePrefs.FaceGesture.HEAD_UP, GesturePrefs.FaceGesture.HEAD_DOWN, GesturePrefs.FaceGesture.HEAD_LEFT, GesturePrefs.FaceGesture.HEAD_RIGHT)),
            Triple("head_speed", "⚡ 2. CABEZA: VELOCIDAD (LENTO / RÁPIDO)", listOf(GesturePrefs.FaceGesture.HEAD_UP_SLOW, GesturePrefs.FaceGesture.HEAD_UP_FAST, GesturePrefs.FaceGesture.HEAD_DOWN_SLOW, GesturePrefs.FaceGesture.HEAD_DOWN_FAST)),
            Triple("head_diag_tilt", "📐 3. CABEZA: DIAGONALES E INCLINACIÓN", listOf(GesturePrefs.FaceGesture.TILT_LEFT, GesturePrefs.FaceGesture.TILT_RIGHT, GesturePrefs.FaceGesture.HEAD_UP_LEFT, GesturePrefs.FaceGesture.HEAD_UP_RIGHT, GesturePrefs.FaceGesture.HEAD_DOWN_LEFT, GesturePrefs.FaceGesture.HEAD_DOWN_RIGHT)),
            Triple("eyes", "👁️ 4. OJOS", listOf(GesturePrefs.FaceGesture.BLINK_BOTH, GesturePrefs.FaceGesture.EYES_LOOK_UP, GesturePrefs.FaceGesture.WINK_LEFT, GesturePrefs.FaceGesture.WINK_RIGHT, GesturePrefs.FaceGesture.EYES_WIDE)),
            Triple("smile", "😊 5. SONRISA", listOf(GesturePrefs.FaceGesture.SMILE, GesturePrefs.FaceGesture.BIG_SMILE)),
            Triple("mouth", "👄 6. BOCA", listOf(GesturePrefs.FaceGesture.MOUTH_OPEN, GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN, GesturePrefs.FaceGesture.LIPS_PRESSED)),
            Triple("tongue", "👅 7. LENGUA", listOf(GesturePrefs.FaceGesture.TONGUE_OUT, GesturePrefs.FaceGesture.TONGUE_DOUBLE))
        )
        categories.forEach { (catKey, catTitle, gesturesInCat) ->
            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.parseColor("#0F172A"))
                setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * dp).toInt() }
            }
            val catHeader = TextView(this).apply {
                text = catTitle
                setTextColor(Color.parseColor("#38BDF8"))
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val catToggle = androidx.appcompat.widget.SwitchCompat(this).apply {
                val initOn = GesturePrefs.isCategoryEnabled(this@MainActivity, catKey)
                isChecked = initOn
                textSize = 11.5f
                setPadding((12 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
                styleMasterPill(this, initOn)
                setOnCheckedChangeListener { _, isChecked ->
                    GesturePrefs.setCategoryEnabled(this@MainActivity, catKey, isChecked)
                    styleMasterPill(this, isChecked)
                    refreshRowHighlights()
                }
            }
            headerRow.addView(catHeader); headerRow.addView(catToggle)
            faceMasterBody.addView(headerRow)
            gesturesInCat.forEach { g -> addGestureRowTo(faceMasterBody, g) }
        }
        val accelMasterBody = buildMasterModuleCard("accel", "📱 2. ACELERÓMETRO (Bajo Consumo) ▾", "Inclinación física individual por dirección", "#10B981")
        val savedHoldMs = GesturePrefs.getMotionNeutralHoldMs(this).coerceIn(50L, 15000L)
        val isManualMode = GesturePrefs.isNeutralManualMode(this)
        val tvNeutralHold = TextView(this).apply {
            text = "⏱️ Tiempo en punto neutral antes de repetir:"
            setTextColor(Color.parseColor("#A7F3D0"))
            textSize = 12.5f
        }
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, (4 * dp).toInt(), 0, (4 * dp).toInt())
        }
        val manualRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            visibility = if (isManualMode) View.VISIBLE else View.GONE
            setPadding(0, (4 * dp).toInt(), 0, (6 * dp).toInt())
        }
        val btnModeDefault = MaterialButton(this).apply {
            text = "POR DEFECTO (AUTO)"
            textSize = 11.5f
            cornerRadius = (10 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = (6 * dp).toInt() }
        }
        val btnModeCustom = MaterialButton(this).apply {
            text = "PERSONALIZADO"
            textSize = 11.5f
            cornerRadius = (10 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        fun refreshModeButtons(manual: Boolean) {
            btnModeDefault.setBackgroundColor(if (!manual) Color.parseColor("#10B981") else Color.parseColor("#1E293B"))
            btnModeDefault.setTextColor(if (!manual) Color.parseColor("#0F172A") else Color.parseColor("#94A3B8"))
            btnModeCustom.setBackgroundColor(if (manual) Color.parseColor("#00E5FF") else Color.parseColor("#1E293B"))
            btnModeCustom.setTextColor(if (manual) Color.parseColor("#0F172A") else Color.parseColor("#94A3B8"))
            manualRow.visibility = if (manual) View.VISIBLE else View.GONE
        }
        refreshModeButtons(isManualMode)
        btnModeDefault.setOnClickListener {
            GesturePrefs.setNeutralManualMode(this@MainActivity, false)
            refreshModeButtons(false)
            FaceControlService.instance?.recalibrateMotionSensors()
            Toast.makeText(this@MainActivity, "Modo Por Defecto activo (rearme automático)", Toast.LENGTH_SHORT).show()
        }
        btnModeCustom.setOnClickListener {
            GesturePrefs.setNeutralManualMode(this@MainActivity, true)
            refreshModeButtons(true)
            Toast.makeText(this@MainActivity, "Modo Personalizado activo: fija los segundos", Toast.LENGTH_SHORT).show()
        }
        modeRow.addView(btnModeDefault)
        modeRow.addView(btnModeCustom)
        accelMasterBody.addView(tvNeutralHold)
        accelMasterBody.addView(modeRow)
        val etHoldSec = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(String.format(java.util.Locale.US, "%.2f", savedHoldMs / 1000f))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            hint = "Ej. 0.60"
            setBackgroundColor(Color.parseColor("#1E293B"))
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnApplyHold = MaterialButton(this).apply {
            text = "FIJAR SEGUNDOS"
            textSize = 12f
            cornerRadius = (10 * dp).toInt()
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = (8 * dp).toInt()
            }
            setOnClickListener {
                val raw = etHoldSec.text.toString().trim().replace(",", ".")
                val sec = raw.toFloatOrNull()
                if (sec == null || sec < 0.05f || sec > 15f) {
                    Toast.makeText(this@MainActivity, "Ingresa un valor válido entre 0.05 y 15.0 segundos", Toast.LENGTH_SHORT).show()
                } else {
                    val ms = (sec * 1000f).toLong()
                    GesturePrefs.setMotionNeutralHoldMs(this@MainActivity, ms)
                    etHoldSec.setText(String.format(java.util.Locale.US, "%.2f", ms / 1000f))
                    Toast.makeText(this@MainActivity, "Intervalo neutral fijado en ${String.format(java.util.Locale.US, "%.2f", ms / 1000f)} s", Toast.LENGTH_SHORT).show()
                }
            }
        }
        manualRow.addView(etHoldSec)
        manualRow.addView(btnApplyHold)
        accelMasterBody.addView(manualRow)
        listOf(GesturePrefs.FaceGesture.ACCEL_TILT_FORWARD, GesturePrefs.FaceGesture.ACCEL_TILT_BACKWARD, GesturePrefs.FaceGesture.ACCEL_TILT_LEFT, GesturePrefs.FaceGesture.ACCEL_TILT_RIGHT, GesturePrefs.FaceGesture.ACCEL_SHAKE).forEach { g -> addGestureRowTo(accelMasterBody, g) }

        val gyroMasterBody = buildMasterModuleCard("gyro", "🧭 3. GIROSCOPIO / ROTACIÓN (Alta Precisión) ▾", "Filtra vibraciones • Grados individuales por dirección", "#F59E0B")
        listOf(GesturePrefs.FaceGesture.GYRO_PITCH_UP, GesturePrefs.FaceGesture.GYRO_PITCH_DOWN, GesturePrefs.FaceGesture.GYRO_ROLL_LEFT, GesturePrefs.FaceGesture.GYRO_ROLL_RIGHT, GesturePrefs.FaceGesture.GYRO_TWIST_LEFT, GesturePrefs.FaceGesture.GYRO_TWIST_RIGHT).forEach { g -> addGestureRowTo(gyroMasterBody, g) }

        refreshRowHighlights()

        val btnClearAll = MaterialButton(this).apply {
            text = "LIMPIAR TODOS LOS GESTOS (DESACTIVAR TODO)"
            textSize = 12.5f
            cornerRadius = (12 * dp).toInt()
            setBackgroundColor(Color.parseColor("#334155"))
            setTextColor(Color.parseColor("#FCA5A5"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = (18 * dp).toInt() }
            setOnClickListener {
                isSyncingSpinners = true
                GesturePrefs.FaceGesture.values().forEach { g ->
                    GesturePrefs.setAction(this@MainActivity, g, GesturePrefs.FaceAction.NONE)
                    gestureSpinners[g]?.setSelection(0)
                }
                isSyncingSpinners = false
                refreshRowHighlights()
                Toast.makeText(this@MainActivity, "Todos los gestos desactivados", Toast.LENGTH_SHORT).show()
            }
        }
        container.addView(btnClearAll)

        val btnSaveAll = MaterialButton(this).apply {
            text = "GUARDAR TODOS LOS CAMBIOS ✓"
            textSize = 15f
            cornerRadius = (12 * dp).toInt()
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (52 * dp).toInt()).apply { topMargin = (10 * dp).toInt() }
            setOnClickListener {
                gestureSpinners.forEach { (gesture, sp) ->
                    val pos = sp.selectedItemPosition
                    if (pos in actions.indices) GesturePrefs.setAction(this@MainActivity, gesture, actions[pos])
                }
                findViewById<Slider?>(R.id.sliderAngle)?.let { GesturePrefs.setAngleThreshold(this@MainActivity, it.value) }
                findViewById<Slider?>(R.id.sliderCooldown)?.let { GesturePrefs.setCooldownMs(this@MainActivity, it.value.toLong()) }
                refreshRowHighlights()
                refreshStatus()
                Toast.makeText(this@MainActivity, "Configuración guardada (${GesturePrefs.getTargetAppName(this@MainActivity)})", Toast.LENGTH_LONG).show()
            }
        }
        container.addView(btnSaveAll)
    }
}
