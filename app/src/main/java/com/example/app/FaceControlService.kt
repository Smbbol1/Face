package com.example.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class FaceControlService : AccessibilityService(), LifecycleOwner {

    private lateinit var lifecycleRegistry: LifecycleRegistry
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var overlayManager: FloatingOverlayManager
    private var cameraProvider: ProcessCameraProvider? = null
    private var activeDetector: FaceDetector? = null
    private var isCameraRunning = false
    private var preferredRotationOverride: Int? = null
    private var isInTargetApp = false
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastTriggerTime = 0L
    private var wasInTargetApp = false
    private var lastPromptedPkg = ""
    private var lastProcessedFrameMs = 0L
    private var lastActivityMs = 0L
    private var screenOffReceiver: android.content.BroadcastReceiver? = null

    companion object {
        var instance: FaceControlService? = null
        var isRunning = false
        var lastDetectedLabel = "Ninguno"
        var lastCameraStatus = "Camara no iniciada"
        var lastFaceAngles = "Sin rostro detectado"
        var lastFaceMetrics = "Ojos=- | Boca=- | Sonrisa=-"
        var lastActivePkg = "Ninguno"
        var analysisFps = 0
        private var frameCounter = 0
        private var lastFpsTimestamp = 0L
        private val auditLog = ArrayDeque<String>()
        var onGestureListener: ((String) -> Unit)? = null

        fun addGlobalAudit(msg: String) {
            val now = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.getDefault()).format(java.util.Date())
            synchronized(auditLog) {
                if (auditLog.size >= 25) auditLog.removeFirst()
                auditLog.addLast("[$now] $msg")
            }
        }

        fun getAuditHistory(): String = synchronized(auditLog) {
            if (auditLog.isEmpty()) "Sin eventos registrados aun." else auditLog.joinToString(separator = "\n")
        }
    }

    fun logAudit(msg: String) = addGlobalAudit(msg)

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry = LifecycleRegistry(this)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        cameraExecutor = Executors.newSingleThreadExecutor()
        overlayManager = FloatingOverlayManager(this)
        val rx = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {
                if (intent?.action == android.content.Intent.ACTION_SCREEN_OFF) {
                    stopCameraAnalysis()
                    lastCameraStatus = "Camara apagada (pantalla bloqueada)"
                }
            }
        }
        screenOffReceiver = rx
        registerReceiver(rx, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF))
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isRunning = true
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        // Mantener serviceInfo intacto desde XML para preservar CAPABILITY_CAN_PERFORM_GESTURES
        val capsVal = serviceInfo?.capabilities ?: -1
        logAudit("onServiceConnected -> caps=$capsVal | canGestures=${hasRealGestureCapability()}")
        val currentPkg = rootInActiveWindow?.packageName?.toString()
        if (currentPkg != null && isTargetOrTikTok(currentPkg)) {
            activateForTargetApp()
        }
    }

    fun showGestureTrail(x1: Float, y1: Float, x2: Float, y2: Float) {
        overlayManager.showGestureTrail(x1, y1, x2, y2)
    }

    fun getCursorX(): Float = overlayManager.cursorX
    fun getCursorY(): Float = overlayManager.cursorY

    fun refreshCursorVisibility() {
        if (isInTargetApp && GesturePrefs.isControlEnabled(this) && !overlayManager.isPausedByUser && GesturePrefs.isCursorMode(this)) {
            overlayManager.showCursor()
        } else {
            overlayManager.hideCursor()
        }
    }

    fun activateForTargetApp() {
        isInTargetApp = true
        wasInTargetApp = true
        GesturePrefs.setControlEnabled(this, true)
        overlayManager.isPausedByUser = false
        overlayManager.show()
        if (GesturePrefs.isCursorMode(this)) overlayManager.showCursor()
        overlayManager.updateDirection("●", false)
        startFrontCameraAnalysis()
    }

    fun applyEnabledState(enabled: Boolean) {
        if (enabled && isInTargetApp) {
            overlayManager.isPausedByUser = false
            overlayManager.show()
            if (GesturePrefs.isCursorMode(this)) overlayManager.showCursor()
            overlayManager.updateDirection("●", false)
            startFrontCameraAnalysis()
        } else {
            overlayManager.hide()
            stopCameraAnalysis()
        }
    }

    private fun isTargetOrTikTok(pkg: String): Boolean {
        val targetPkg = GesturePrefs.getTargetPackage(this)
        if (pkg == targetPkg) return true
        val isTikTokPkg = pkg.startsWith("com.zhiliaoapp.musically") || pkg.startsWith("com.ss.android.ugc.trill")
        val targetIsTikTok = targetPkg.startsWith("com.zhiliaoapp.musically") || targetPkg.startsWith("com.ss.android.ugc.trill")
        return targetIsTikTok && isTikTokPkg
    }

    fun toggleQuickPauseFromBubble() {
        val currentlyPaused = !GesturePrefs.isControlEnabled(this) || overlayManager.isPausedByUser
        if (currentlyPaused) {
            GesturePrefs.setControlEnabled(this, true)
            overlayManager.isPausedByUser = false
            overlayManager.show()
            overlayManager.updateDirection("●", false)
            startFrontCameraAnalysis()
        } else {
            overlayManager.isPausedByUser = true
            overlayManager.updateDirection("II", false)
            stopCameraAnalysis()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            val pkg = (event.packageName ?: rootInActiveWindow?.packageName)?.toString() ?: return
            if (pkg == packageName || pkg == "com.android.systemui") return
            if (pkg.contains("inputmethod") || pkg.contains("keyboard")) return

            lastActivePkg = pkg
            val inTarget = isTargetOrTikTok(pkg)
            if (inTarget == isInTargetApp && overlayManager.isShowing()) return
            isInTargetApp = inTarget
            val enabled = GesturePrefs.isControlEnabled(this)

            if (inTarget) {
                wasInTargetApp = true
                overlayManager.isPausedByUser = !enabled
                overlayManager.show()
                if (enabled) {
                    if (GesturePrefs.isCursorMode(this)) overlayManager.showCursor()
                    overlayManager.updateDirection("●", false)
                    startFrontCameraAnalysis()
                } else {
                    overlayManager.hideCursor()
                    overlayManager.updateDirection("II", false)
                    stopCameraAnalysis()
                }
            } else {
                lastPromptedPkg = ""
                overlayManager.hide()
                stopCameraAnalysis()
                if (wasInTargetApp) {
                    wasInTargetApp = false
                    MainActivity.instance?.finishAndRemoveTask()
                }
            }
        }
    }

    private fun startFrontCameraAnalysis() {
        if (isCameraRunning || !isInTargetApp || !GesturePrefs.isControlEnabled(this)) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        isCameraRunning = true
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (!isCameraRunning || !isInTargetApp || !GesturePrefs.isControlEnabled(this)) {
                isCameraRunning = false
                return@addListener
            }
            val provider = providerFuture.get()
            cameraProvider = provider
            val needsLipContours = listOf(
                GesturePrefs.FaceGesture.MOUTH_OPEN,
                GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN,
                GesturePrefs.FaceGesture.LIPS_PRESSED,
                GesturePrefs.FaceGesture.TONGUE_OUT
            ).any { GesturePrefs.getAction(this, it) != GesturePrefs.FaceAction.NONE }
            val contourMode = if (needsLipContours) FaceDetectorOptions.CONTOUR_MODE_ALL else FaceDetectorOptions.CONTOUR_MODE_NONE
            val options = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setContourMode(contourMode)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.14f)
                .build()
            val detector = FaceDetection.getClient(options)
            activeDetector = detector
            @Suppress("DEPRECATION")
            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(android.util.Size(480, 360))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor) { proxy -> processFrame(proxy, detector) }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
                lastCameraStatus = "Camara frontal ACTIVA"
            } catch (e: Exception) {
                isCameraRunning = false
                lastCameraStatus = "Error camara: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCameraAnalysis() {
        isCameraRunning = false
        lastCameraStatus = "Camara apagada (ahorro bateria)"
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        try {
            activeDetector?.close()
        } catch (_: Exception) {
        }
        activeDetector = null
    }

    private fun processFrame(proxy: ImageProxy, detector: FaceDetector) {
        val nowMs = System.currentTimeMillis()
        val isIdle = (nowMs - lastActivityMs) > 8000L
        val minIntervalMs = if (isIdle) 320L else 85L
        if (nowMs - lastProcessedFrameMs < minIntervalMs) {
            proxy.close()
            return
        }
        lastProcessedFrameMs = nowMs
        frameCounter++
        if (nowMs - lastFpsTimestamp >= 1000L) {
            analysisFps = frameCounter
            frameCounter = 0
            lastFpsTimestamp = nowMs
        }
        val mediaImage = proxy.image
        if (mediaImage == null) {
            proxy.close()
            return
        }
        val baseRot = proxy.imageInfo.rotationDegrees
        val rotToUse = preferredRotationOverride ?: baseRot
        val image = InputImage.fromMediaImage(mediaImage, rotToUse)
        detector.process(image)
            .addOnSuccessListener { faces ->
                val f = faces.firstOrNull()
                if (f == null) {
                    val candidates = listOf(0, 90, 180, 270)
                    val nextIdx = (candidates.indexOf(rotToUse) + 1) % candidates.size
                    preferredRotationOverride = candidates[nextIdx]
                    lastFaceAngles = "SIN ROSTRO YUV (${proxy.width}x${proxy.height} rot=${rotToUse}°)"
                } else {
                    evaluateFace(f)
                }
            }
            .addOnFailureListener { e ->
                lastCameraStatus = "Error MLKit: ${e.message}"
                logAudit("MLKit error: ${e.message}")
            }
            .addOnCompleteListener { proxy.close() }
    }

    private fun evaluateFace(face: Face) {
        if (!GesturePrefs.isControlEnabled(this) || overlayManager.isPausedByUser) return

        val threshold = GesturePrefs.getAngleThreshold(this)
        val pitch = face.headEulerAngleX
        val yaw = face.headEulerAngleY
        val roll = face.headEulerAngleZ
        if (GesturePrefs.isCursorMode(this)) {
            overlayManager.showCursor()
            overlayManager.updateCursorFromHead(yaw, pitch)
        } else {
            overlayManager.hideCursor()
        }
        lastFaceAngles = "Pitch=${pitch.toInt()}° Yaw=${yaw.toInt()}° Roll=${roll.toInt()}° (Umbral=${threshold.toInt()}°)"

        val now = System.currentTimeMillis()
        if (now - lastTriggerTime < GesturePrefs.getCooldownMs(this)) return
        val leftOpen = face.leftEyeOpenProbability ?: 0.5f
        val rightOpen = face.rightEyeOpenProbability ?: 0.5f
        val smileProb = face.smilingProbability ?: 0f
        val faceH = face.boundingBox.height().coerceAtLeast(1).toFloat()

        val upperLipBottom = face.getContour(FaceContour.UPPER_LIP_BOTTOM)?.points
        val lowerLipTop = face.getContour(FaceContour.LOWER_LIP_TOP)?.points
        val upperLipTop = face.getContour(FaceContour.UPPER_LIP_TOP)?.points
        val lowerLipBottom = face.getContour(FaceContour.LOWER_LIP_BOTTOM)?.points

        val mouthGapRatio = if (!upperLipBottom.isNullOrEmpty() && !lowerLipTop.isNullOrEmpty()) {
            val topY = upperLipBottom.map { it.y }.average().toFloat()
            val botY = lowerLipTop.map { it.y }.average().toFloat()
            ((botY - topY) / faceH).coerceAtLeast(0f)
        } else 0f

        val lipThicknessRatio = if (!upperLipTop.isNullOrEmpty() && !lowerLipBottom.isNullOrEmpty()) {
            val topOuterY = upperLipTop.map { it.y }.average().toFloat()
            val botOuterY = lowerLipBottom.map { it.y }.average().toFloat()
            ((botOuterY - topOuterY) / faceH).coerceAtLeast(0f)
        } else 0.08f

        val cursorActive = GesturePrefs.isCursorMode(this)
        lastFaceMetrics = "OjoI=${String.format("%.2f", leftOpen)} OjoD=${String.format("%.2f", rightOpen)} | Boca=${String.format("%.3f", mouthGapRatio)} | Sonrisa=${String.format("%.2f", smileProb)}"
        val diagThresh = threshold * 0.82f
        val detected: GesturePrefs.FaceGesture? = when {
            !cursorActive && pitch > diagThresh && yaw > diagThresh -> GesturePrefs.FaceGesture.HEAD_UP_LEFT
            !cursorActive && pitch > diagThresh && yaw < -diagThresh -> GesturePrefs.FaceGesture.HEAD_UP_RIGHT
            !cursorActive && pitch < -diagThresh && yaw > diagThresh -> GesturePrefs.FaceGesture.HEAD_DOWN_LEFT
            !cursorActive && pitch < -diagThresh && yaw < -diagThresh -> GesturePrefs.FaceGesture.HEAD_DOWN_RIGHT
            !cursorActive && pitch > threshold -> GesturePrefs.FaceGesture.HEAD_UP
            !cursorActive && pitch < -threshold -> GesturePrefs.FaceGesture.HEAD_DOWN
            !cursorActive && yaw > threshold + 4f -> GesturePrefs.FaceGesture.HEAD_LEFT
            !cursorActive && yaw < -(threshold + 4f) -> GesturePrefs.FaceGesture.HEAD_RIGHT
            roll > threshold + 2f -> GesturePrefs.FaceGesture.TILT_LEFT
            roll < -(threshold + 2f) -> GesturePrefs.FaceGesture.TILT_RIGHT
            leftOpen < 0.22f && rightOpen < 0.22f -> GesturePrefs.FaceGesture.BLINK_BOTH
            leftOpen < 0.22f && rightOpen > 0.65f -> GesturePrefs.FaceGesture.WINK_LEFT
            rightOpen < 0.22f && leftOpen > 0.65f -> GesturePrefs.FaceGesture.WINK_RIGHT
            leftOpen > 0.96f && rightOpen > 0.96f -> GesturePrefs.FaceGesture.EYES_WIDE
            mouthGapRatio > 0.13f -> GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN
            mouthGapRatio > 0.07f -> GesturePrefs.FaceGesture.MOUTH_OPEN
            mouthGapRatio < 0.012f && lipThicknessRatio < 0.042f -> GesturePrefs.FaceGesture.LIPS_PRESSED
            mouthGapRatio in 0.045f..0.07f && lipThicknessRatio > 0.11f -> GesturePrefs.FaceGesture.TONGUE_OUT
            smileProb > 0.88f -> GesturePrefs.FaceGesture.BIG_SMILE
            smileProb > 0.62f -> GesturePrefs.FaceGesture.SMILE
            else -> null
        }

        if (detected != null) {
            lastActivityMs = now
            val action = GesturePrefs.getAction(this, detected)
            if (action != GesturePrefs.FaceAction.NONE) {
                lastTriggerTime = now
                lastDetectedLabel = "${detected.label} -> ${action.label}"
                onGestureListener?.invoke(lastDetectedLabel)
                val arrow = when (detected) {
                    GesturePrefs.FaceGesture.HEAD_UP -> "▲"
                    GesturePrefs.FaceGesture.HEAD_DOWN -> "▼"
                    GesturePrefs.FaceGesture.HEAD_LEFT -> "◀"
                    GesturePrefs.FaceGesture.HEAD_RIGHT -> "▶"
                    GesturePrefs.FaceGesture.HEAD_UP_LEFT -> "↖"
                    GesturePrefs.FaceGesture.HEAD_UP_RIGHT -> "↗"
                    GesturePrefs.FaceGesture.HEAD_DOWN_LEFT -> "↙"
                    GesturePrefs.FaceGesture.HEAD_DOWN_RIGHT -> "↘"
                    GesturePrefs.FaceGesture.TILT_LEFT -> "↶"
                    GesturePrefs.FaceGesture.TILT_RIGHT -> "↷"
                    GesturePrefs.FaceGesture.BLINK_BOTH -> "◉"
                    GesturePrefs.FaceGesture.WINK_LEFT -> "◐"
                    GesturePrefs.FaceGesture.WINK_RIGHT -> "◑"
                    GesturePrefs.FaceGesture.EYES_WIDE -> "◎"
                    GesturePrefs.FaceGesture.SMILE -> "☺"
                    GesturePrefs.FaceGesture.BIG_SMILE -> "★"
                    GesturePrefs.FaceGesture.MOUTH_OPEN -> "○"
                    GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN -> "◯"
                    GesturePrefs.FaceGesture.LIPS_PRESSED -> "―"
                    GesturePrefs.FaceGesture.TONGUE_OUT -> "👅"
                }
                overlayManager.updateDirection(arrow, true)
                uiHandler.postDelayed({ overlayManager.updateDirection("●", false) }, 650L)
                FaceActionExecutor.execute(this, action)
            }
        }
    }

    fun hasRealGestureCapability(): Boolean {
        val flag = android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES
        val selfCaps = serviceInfo?.capabilities ?: 0
        if ((selfCaps and flag) != 0) return true
        val am = getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
        val list = am?.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK) ?: emptyList()
        val mine = list.firstOrNull { it.resolveInfo?.serviceInfo?.packageName == packageName }
        val caps = mine?.capabilities ?: 0
        return (caps and flag) != 0
    }

    fun buildAuditReport(): String {
        val canGestures = hasRealGestureCapability()
        val camPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val ovPerm = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M || android.provider.Settings.canDrawOverlays(this)
        val dm = resources.displayMetrics
        return buildString {
            appendLine("=== AUDITOR EN VIVO FACEPILOT ===")
            appendLine("Servicio: $isRunning | Gestos OS: $canGestures | CamaraPerm: $camPerm | OverlayPerm: $ovPerm")
            if (isRunning && !canGestures) {
                appendLine("ALERTA OS: Android bloqueo gestos táctiles (Ajustes Restringidos). Abre Info App -> menú (⋮) -> Permitir ajustes restringidos -> apaga y enciende Accesibilidad.")
            }
            appendLine("Control ON: ${GesturePrefs.isControlEnabled(this@FaceControlService)} | ModoCursor: ${GesturePrefs.isCursorMode(this@FaceControlService)} | Pausado: ${overlayManager.isPausedByUser}")
            appendLine("EnAppObjetivo: $isInTargetApp | BurbujaVisible: ${overlayManager.isShowing()} | FPS Camara: $analysisFps")
            appendLine("AppObjetivo: ${GesturePrefs.getTargetAppName(this@FaceControlService)} (${GesturePrefs.getTargetPackage(this@FaceControlService)})")
            appendLine("VentanaActiva: $lastActivePkg | Pantalla: ${dm.widthPixels}x${dm.heightPixels}")
            appendLine("CursorPos: (${overlayManager.cursorX.toInt()}, ${overlayManager.cursorY.toInt()})")
            appendLine("Camara: $lastCameraStatus")
            appendLine("Angulos: $lastFaceAngles")
            appendLine("Metricas: $lastFaceMetrics")
            appendLine("UltimoGesto: $lastDetectedLabel")
            appendLine("Tactil: ${FaceActionExecutor.lastDispatchResult}")
            appendLine("--- HISTORIAL EVENTOS (ULTIMOS 25) ---")
            appendLine(getAuditHistory())
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        isRunning = false
        screenOffReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        screenOffReceiver = null
        stopCameraAnalysis()
        overlayManager.hide()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
