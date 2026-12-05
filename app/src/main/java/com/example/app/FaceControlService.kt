package com.example.app

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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

class FaceControlService : AccessibilityService(), LifecycleOwner, SensorEventListener {

    private lateinit var lifecycleRegistry: LifecycleRegistry
    private var sensorManager: SensorManager? = null
    private var accelRegistered = false
    private var gyroRegistered = false
    private var accelBasePitch = 0f
    private var accelBaseRoll = 0f
    private var accelCalibrated = false
    private var accelArmed = true
    private var accelNeutralSinceMs = 0L
    private var gyroBasePitch = 0f
    private var gyroBaseRoll = 0f
    private var gyroBaseYaw = 0f
    private var gyroCalibrated = false
    private var gyroArmed = true
    private var gyroNeutralSinceMs = 0L
    private var lastMotionStatus = "Sensores inactivos"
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
    private var prevPitch = 0f
    private var prevPitchTimeMs = 0L
    private var blinkStartMs = 0L
    private var lastEyeClosedSeenMs = 0L
    private var eyesClosedState = false
    private var blinkFiredInCurrentClose = false
    private var eyesLookUpStartMs = 0L
    private var eyesLookUpFired = false
    private var stablePoseStartMs = 0L
    private var isFaceFocused = false
    private var tongueWasActive = false
    private var lastTongueEndMs = 0L
    private var pendingSingleTongueRunnable: Runnable? = null
    private var mouthOpenStartMs = 0L
    private var headGestureArmed = true
    private var pendingHeadGesture: GesturePrefs.FaceGesture? = null
    private var pendingHeadStartMs = 0L

    companion object {
        var instance: FaceControlService? = null
        var isRunning = false
        var lastDetectedLabel = "Ninguno"
        var lastCameraStatus = "Camara no iniciada"
        var lastFaceAngles = "Sin rostro detectado"
        var lastFaceMetrics = "Ojos=- | Boca=- | Sonrisa=-"
        var lastActivePkg = "Ninguno"
        var analysisFps = 0
        var pilotTestActive = false
        var liveMouthOpen = false
        var livePitchDeg = 0f
        var livePitchSpeed = 0f
        var pitchBaseline = 0f
        var yawBaseline = 0f
        var baselineCalibrated = false

        fun calibrateNeutralPose() {
            baselineCalibrated = false
        }
        var liveReactionMs = 0L
        var onLiveTelemetryListener: ((Boolean, Float, Float, Long, String) -> Unit)? = null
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
                    stopMotionSensors()
                    lastCameraStatus = "Camara apagada (pantalla bloqueada)"
                }
            }
        }
        screenOffReceiver = rx
        registerReceiver(rx, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF))
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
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

    fun refreshActiveModules() {
        val globalOn = GesturePrefs.isControlEnabled(this) && !overlayManager.isPausedByUser
        if (!globalOn || (!isInTargetApp && !pilotTestActive)) {
            stopCameraAnalysis()
            stopMotionSensors()
            return
        }
        val faceOn = pilotTestActive || GesturePrefs.isModuleEnabled(this, "face")
        if (faceOn) startFrontCameraAnalysis() else stopCameraAnalysis()
        if (isInTargetApp) syncMotionSensors() else stopMotionSensors()
    }

    fun activateForTargetApp() {
        isInTargetApp = true
        wasInTargetApp = true
        GesturePrefs.setControlEnabled(this, true)
        overlayManager.isPausedByUser = false
        overlayManager.show()
        if (GesturePrefs.isCursorMode(this)) overlayManager.showCursor()
        overlayManager.updateDirection("●", false)
        refreshActiveModules()
    }

    fun applyEnabledState(enabled: Boolean) {
        if (enabled && isInTargetApp) {
            overlayManager.isPausedByUser = false
            overlayManager.show()
            if (GesturePrefs.isCursorMode(this)) overlayManager.showCursor()
            overlayManager.updateDirection("●", false)
            refreshActiveModules()
        } else {
            overlayManager.hide()
            stopCameraAnalysis()
            stopMotionSensors()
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
            refreshActiveModules()
        } else {
            overlayManager.isPausedByUser = true
            overlayManager.updateDirection("II", false)
            stopCameraAnalysis()
            stopMotionSensors()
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
                    refreshActiveModules()
                } else {
                    overlayManager.hideCursor()
                    overlayManager.updateDirection("II", false)
                    stopCameraAnalysis()
                    stopMotionSensors()
                }
            } else {
                lastPromptedPkg = ""
                overlayManager.hide()
                stopCameraAnalysis()
                stopMotionSensors()
                if (wasInTargetApp) {
                    wasInTargetApp = false
                    MainActivity.instance?.finishAndRemoveTask()
                }
            }
        }
    }

    fun setPilotTestMode(active: Boolean) {
        pilotTestActive = active
        if (active) {
            stopCameraAnalysis()
            startFrontCameraAnalysis()
        } else {
            stopCameraAnalysis()
            if (isInTargetApp && GesturePrefs.isControlEnabled(this)) {
                startFrontCameraAnalysis()
            }
        }
    }

    private fun startFrontCameraAnalysis() {
        if (isCameraRunning || (!isInTargetApp && !pilotTestActive)) return
        if (!pilotTestActive && (!GesturePrefs.isControlEnabled(this) || !GesturePrefs.isModuleEnabled(this, "face"))) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        isCameraRunning = true
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (!isCameraRunning || (!isInTargetApp && !pilotTestActive) || (!pilotTestActive && !GesturePrefs.isControlEnabled(this))) {
                isCameraRunning = false
                return@addListener
            }
            val provider = providerFuture.get()
            cameraProvider = provider
            val needsLipContours = pilotTestActive || listOf(
                GesturePrefs.FaceGesture.MOUTH_OPEN,
                GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN,
                GesturePrefs.FaceGesture.LIPS_PRESSED,
                GesturePrefs.FaceGesture.TONGUE_OUT,
                GesturePrefs.FaceGesture.TONGUE_DOUBLE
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
        if (!pilotTestActive && (!GesturePrefs.isControlEnabled(this) || overlayManager.isPausedByUser)) return

        val now = System.currentTimeMillis()
        val threshold = GesturePrefs.getAngleThreshold(this)
        val fastSpeedThresh = GesturePrefs.getFastSpeedThreshold(this)
        val mouthThresh = GesturePrefs.getMouthSensitivity(this)
        val blinkHoldRequired = GesturePrefs.getBlinkHoldMs(this)
        val doubleWindowMs = GesturePrefs.getDoubleGestureWindowMs(this)

        val rawPitch = face.headEulerAngleX
        val rawYaw = face.headEulerAngleY
        if (!baselineCalibrated) {
            pitchBaseline = rawPitch
            yawBaseline = rawYaw
            baselineCalibrated = true
        }
        var pitch = rawPitch - pitchBaseline
        var yaw = rawYaw - yawBaseline
        val roll = face.headEulerAngleZ

        if (kotlin.math.abs(pitch) < 5f && kotlin.math.abs(yaw) < 5f) {
            pitchBaseline = pitchBaseline * 0.98f + rawPitch * 0.02f
            yawBaseline = yawBaseline * 0.98f + rawYaw * 0.02f
            pitch = rawPitch - pitchBaseline
            yaw = rawYaw - yawBaseline
        }
        if (kotlin.math.abs(pitch) > 10f || kotlin.math.abs(yaw) > 10f) {
            lastActivityMs = now
        }
        if (kotlin.math.abs(pitch) < 8f && kotlin.math.abs(yaw) < 8f) {
            headGestureArmed = true
            pendingHeadGesture = null
            pendingHeadStartMs = 0L
        }

        val dtSec = if (prevPitchTimeMs > 0L) ((now - prevPitchTimeMs).coerceAtLeast(15L) / 1000f) else 0.1f
        val pitchSpeed = kotlin.math.abs(pitch - prevPitch) / dtSec
        prevPitch = pitch
        prevPitchTimeMs = now
        livePitchDeg = pitch
        livePitchSpeed = pitchSpeed

        if (!pilotTestActive && GesturePrefs.isCursorMode(this)) {
            overlayManager.showCursor()
            overlayManager.updateCursorFromHead(yaw, pitch)
        } else {
            overlayManager.hideCursor()
        }
        lastFaceAngles = "Pitch=${pitch.toInt()}° (${pitchSpeed.toInt()}°/s) Yaw=${yaw.toInt()}° Roll=${roll.toInt()}°"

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

        val mouthIsOpenNow = mouthGapRatio > mouthThresh
        if (mouthIsOpenNow && !liveMouthOpen) {
            mouthOpenStartMs = now
        } else if (mouthIsOpenNow && mouthOpenStartMs > 0L) {
            liveReactionMs = (now - mouthOpenStartMs).coerceAtLeast(18L)
        }
        liveMouthOpen = mouthIsOpenNow

        val poseQuiet = kotlin.math.abs(pitch) < 11f && kotlin.math.abs(yaw) < 13f && kotlin.math.abs(roll) < 12f && pitchSpeed < 22f
        if (poseQuiet) {
            if (stablePoseStartMs == 0L) stablePoseStartMs = now
            isFaceFocused = (now - stablePoseStartMs) >= 350L
        } else {
            stablePoseStartMs = 0L
            isFaceFocused = false
        }
        val focusBadge = if (isFaceFocused && blinkStartMs > 0L && (now - blinkStartMs) >= 400L) {
            "${((now - blinkStartMs) / 1000L).toInt() + 1}"
        } else if (isFaceFocused && eyesLookUpStartMs > 0L && (now - eyesLookUpStartMs) >= 400L) {
            "${((now - eyesLookUpStartMs) / 1000L).toInt() + 1}"
        } else "●"
        overlayManager.updateDirection(focusBadge, isFaceFocused)
        val eyeThresh = GesturePrefs.getEyeCloseThreshold(this)
        val avgEyeOpen = (leftOpen + rightOpen) * 0.5f
        val rawEyesClosed = if (eyesClosedState) (avgEyeOpen < 0.52f) else (avgEyeOpen < 0.40f)
        if (rawEyesClosed) { lastEyeClosedSeenMs = now; eyesClosedState = true }
        else if (eyesClosedState && (now - lastEyeClosedSeenMs) > 160L) { eyesClosedState = false }
        val bothClosedNow = eyesClosedState
        if (bothClosedNow) { if (blinkStartMs == 0L) { blinkStartMs = now; blinkFiredInCurrentClose = false } }
        else { blinkStartMs = 0L; blinkFiredInCurrentClose = false }
        val blinkReqMs = GesturePrefs.getBlinkBothSec(this) * 1000L
        val sustainedBlink = isFaceFocused && bothClosedNow && !blinkFiredInCurrentClose && blinkStartMs > 0L && (now - blinkStartMs) >= blinkReqMs
        if (sustainedBlink) blinkFiredInCurrentClose = true
        val lookUpReqMs = GesturePrefs.getEyesLookUpSec(this) * 1000L
        val lookUpOn = pilotTestActive || (GesturePrefs.isCategoryEnabled(this, "eyes") && GesturePrefs.getAction(this, GesturePrefs.FaceGesture.EYES_LOOK_UP) != GesturePrefs.FaceAction.NONE)
        val headSteady = kotlin.math.abs(pitch) < 8.5f && kotlin.math.abs(yaw) < 10.5f && kotlin.math.abs(roll) < 10.5f
        val eyesLookingUpNow = !bothClosedNow && headSteady && leftOpen > 0.90f && rightOpen > 0.90f
        if (lookUpOn && eyesLookingUpNow) { if (eyesLookUpStartMs == 0L) { eyesLookUpStartMs = now; eyesLookUpFired = false } } else { eyesLookUpStartMs = 0L; eyesLookUpFired = false }
        val sustainedEyesLookUp = isFaceFocused && lookUpOn && eyesLookingUpNow && !eyesLookUpFired && eyesLookUpStartMs > 0L && (now - eyesLookUpStartMs) >= lookUpReqMs
        if (sustainedEyesLookUp) eyesLookUpFired = true
        val tongueCatOn = pilotTestActive || GesturePrefs.isCategoryEnabled(this, "tongue")
        val tongueRawNow = tongueCatOn && mouthGapRatio in (mouthThresh * 0.65f)..(mouthThresh * 1.45f) &&
            lipThicknessRatio > 0.115f && smileProb < 0.45f
        val diagThresh = GesturePrefs.getAngleThreshold(this) * 0.78f
        val hasUpFast = GesturePrefs.getAction(this, GesturePrefs.FaceGesture.HEAD_UP_FAST) != GesturePrefs.FaceAction.NONE
        val hasUpSlow = GesturePrefs.getAction(this, GesturePrefs.FaceGesture.HEAD_UP_SLOW) != GesturePrefs.FaceAction.NONE
        val hasDownFast = GesturePrefs.getAction(this, GesturePrefs.FaceGesture.HEAD_DOWN_FAST) != GesturePrefs.FaceAction.NONE
        val hasDownSlow = GesturePrefs.getAction(this, GesturePrefs.FaceGesture.HEAD_DOWN_SLOW) != GesturePrefs.FaceAction.NONE
        val cursorActive = GesturePrefs.isCursorMode(this)
        val blockHead = cursorActive || mouthIsOpenNow || bothClosedNow

        val detected: GesturePrefs.FaceGesture? = when {
            sustainedBlink -> GesturePrefs.FaceGesture.BLINK_BOTH
            sustainedEyesLookUp -> GesturePrefs.FaceGesture.EYES_LOOK_UP
            !bothClosedNow && leftOpen < 0.25f && rightOpen > 0.68f -> GesturePrefs.FaceGesture.WINK_LEFT
            !bothClosedNow && rightOpen < 0.25f && leftOpen > 0.68f -> GesturePrefs.FaceGesture.WINK_RIGHT
            mouthGapRatio > (mouthThresh * 1.85f) -> GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN
            mouthGapRatio > mouthThresh -> GesturePrefs.FaceGesture.MOUTH_OPEN
            mouthGapRatio < 0.010f && lipThicknessRatio < 0.040f -> GesturePrefs.FaceGesture.LIPS_PRESSED
            smileProb > 0.90f -> GesturePrefs.FaceGesture.BIG_SMILE
            smileProb > 0.68f -> GesturePrefs.FaceGesture.SMILE
            leftOpen > 0.97f && rightOpen > 0.97f -> GesturePrefs.FaceGesture.EYES_WIDE
            !blockHead && pitch > diagThresh && yaw > diagThresh -> GesturePrefs.FaceGesture.HEAD_UP_LEFT
            !blockHead && pitch > diagThresh && yaw < -diagThresh -> GesturePrefs.FaceGesture.HEAD_UP_RIGHT
            !blockHead && pitch < -diagThresh && yaw > diagThresh -> GesturePrefs.FaceGesture.HEAD_DOWN_LEFT
            !blockHead && pitch < -diagThresh && yaw < -diagThresh -> GesturePrefs.FaceGesture.HEAD_DOWN_RIGHT
            !blockHead && pitch > threshold && hasUpFast && pitchSpeed >= fastSpeedThresh -> GesturePrefs.FaceGesture.HEAD_UP_FAST
            !blockHead && pitch > threshold && hasUpSlow && pitchSpeed < fastSpeedThresh -> GesturePrefs.FaceGesture.HEAD_UP_SLOW
            !blockHead && pitch > threshold -> GesturePrefs.FaceGesture.HEAD_UP
            !blockHead && pitch < -threshold && hasDownFast && pitchSpeed >= fastSpeedThresh -> GesturePrefs.FaceGesture.HEAD_DOWN_FAST
            !blockHead && pitch < -threshold && hasDownSlow && pitchSpeed < fastSpeedThresh -> GesturePrefs.FaceGesture.HEAD_DOWN_SLOW
            !blockHead && pitch < -threshold -> GesturePrefs.FaceGesture.HEAD_DOWN
            !cursorActive && yaw > threshold + 4f -> GesturePrefs.FaceGesture.HEAD_LEFT
            !cursorActive && yaw < -(threshold + 4f) -> GesturePrefs.FaceGesture.HEAD_RIGHT
            roll > threshold + 3f -> GesturePrefs.FaceGesture.TILT_LEFT
            roll < -(threshold + 3f) -> GesturePrefs.FaceGesture.TILT_RIGHT
            else -> null
        }

        val avatarPose = when {
            tongueRawNow -> "TONGUE"
            mouthIsOpenNow -> "MOUTH"
            bothClosedNow -> "BLINK"
            smileProb > 0.68f -> "SMILE"
            pitch > threshold -> "UP"
            pitch < -threshold -> "DOWN"
            yaw > threshold + 4f -> "LEFT"
            yaw < -(threshold + 4f) -> "RIGHT"
            roll > threshold + 3f -> "TILT_L"
            roll < -(threshold + 3f) -> "TILT_R"
            else -> "NEUTRAL"
        }
        val isHeadMove = detected != null && (detected.name.startsWith("HEAD_") || detected.name.startsWith("TILT_"))
        var confirmedGesture: GesturePrefs.FaceGesture? = detected
        if (isHeadMove && detected != null) {
            if (!headGestureArmed) {
                confirmedGesture = null
            } else {
                val sameDir = pendingHeadGesture != null &&
                    pendingHeadGesture!!.name.take(8) == detected.name.take(8)
                if (!sameDir) {
                    pendingHeadGesture = detected
                    pendingHeadStartMs = now
                    confirmedGesture = null
                } else if ((now - pendingHeadStartMs) < 160L) {
                    confirmedGesture = null
                } else {
                    headGestureArmed = false
                    pendingHeadGesture = null
                    pendingHeadStartMs = 0L
                    confirmedGesture = detected
                }
            }
        } else {
            pendingHeadGesture = null
            pendingHeadStartMs = 0L
        }

        val closedSecTxt = if (bothClosedNow && blinkStartMs > 0L) {
            String.format("Ojos cerrados: %.1fs", (now - blinkStartMs) / 1000f)
        } else null
        val liveLabel = confirmedGesture?.label
            ?: closedSecTxt
            ?: if (isHeadMove && !headGestureArmed) "Regresa cabeza al centro (0°)"
            else if (isHeadMove) "Confirmando gesto..."
            else if (mouthIsOpenNow) "Boca Abierta"
            else "Neutro"
        onLiveTelemetryListener?.invoke(mouthIsOpenNow, pitch, pitchSpeed, liveReactionMs, "$avatarPose|$liveLabel")

        if (confirmedGesture != null && (isFaceFocused || pilotTestActive)) triggerDetectedGesture(confirmedGesture, now)
    }

    private fun playEyeTickFeedback(halfStep: Int) {
        try {
            val isHalf = (halfStep % 2 != 0)
            val tone = if (isHalf) {
                android.media.ToneGenerator.TONE_PROP_NACK
            } else {
                when (halfStep / 2) {
                    1 -> android.media.ToneGenerator.TONE_PROP_BEEP
                    2 -> android.media.ToneGenerator.TONE_PROP_BEEP2
                    3 -> android.media.ToneGenerator.TONE_PROP_ACK
                    else -> android.media.ToneGenerator.TONE_PROP_PROMPT
                }
            }
            val durationMs = if (isHalf) 55 else 115
            val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 75)
            tg.startTone(tone, durationMs)
            uiHandler.postDelayed({ try { tg.release() } catch (_: Exception) {} }, 180L)
        } catch (_: Exception) {}
    }

    private fun triggerDetectedGesture(detected: GesturePrefs.FaceGesture, now: Long) {
        val cat = GesturePrefs.getCategoryForGesture(detected)
        val mod = when (cat) {
            "accel" -> "accel"
            "gyro" -> "gyro"
            else -> "face"
        }
        if (!pilotTestActive && !GesturePrefs.isModuleEnabled(this, mod)) return
        if (!pilotTestActive && mod == "face" && !GesturePrefs.isCategoryEnabled(this, cat)) return
        if (now - lastTriggerTime < GesturePrefs.getCooldownMs(this)) return
        val action = GesturePrefs.getAction(this, detected)
        if (!pilotTestActive && action == GesturePrefs.FaceAction.NONE) return
        lastTriggerTime = now
        lastActivityMs = now
        lastDetectedLabel = "${detected.label} -> ${action.label}"
        onGestureListener?.invoke(lastDetectedLabel)
        onLiveTelemetryListener?.invoke(liveMouthOpen, livePitchDeg, livePitchSpeed, liveReactionMs, detected.label)
        val arrow = when (detected) {
            GesturePrefs.FaceGesture.HEAD_UP, GesturePrefs.FaceGesture.HEAD_UP_SLOW, GesturePrefs.FaceGesture.HEAD_UP_FAST -> "▲"
            GesturePrefs.FaceGesture.HEAD_DOWN, GesturePrefs.FaceGesture.HEAD_DOWN_SLOW, GesturePrefs.FaceGesture.HEAD_DOWN_FAST -> "▼"
            GesturePrefs.FaceGesture.HEAD_LEFT -> "◀"
            GesturePrefs.FaceGesture.HEAD_RIGHT -> "▶"
            GesturePrefs.FaceGesture.HEAD_UP_LEFT -> "↖"
            GesturePrefs.FaceGesture.HEAD_UP_RIGHT -> "↗"
            GesturePrefs.FaceGesture.HEAD_DOWN_LEFT -> "↙"
            GesturePrefs.FaceGesture.HEAD_DOWN_RIGHT -> "↘"
            GesturePrefs.FaceGesture.TILT_LEFT -> "↶"
            GesturePrefs.FaceGesture.TILT_RIGHT -> "↷"
            GesturePrefs.FaceGesture.BLINK_BOTH,
            GesturePrefs.FaceGesture.BLINK_BOTH -> "◉"
            GesturePrefs.FaceGesture.EYES_LOOK_UP -> "▲"
            GesturePrefs.FaceGesture.WINK_LEFT -> "◐"
            GesturePrefs.FaceGesture.WINK_RIGHT -> "◑"
            GesturePrefs.FaceGesture.EYES_WIDE -> "◎"
            GesturePrefs.FaceGesture.SMILE -> "☺"
            GesturePrefs.FaceGesture.BIG_SMILE -> "★"
            GesturePrefs.FaceGesture.MOUTH_OPEN -> "○"
            GesturePrefs.FaceGesture.MOUTH_WIDE_OPEN -> "◯"
            GesturePrefs.FaceGesture.LIPS_PRESSED -> "―"
            GesturePrefs.FaceGesture.TONGUE_OUT, GesturePrefs.FaceGesture.TONGUE_DOUBLE -> "👅"
            GesturePrefs.FaceGesture.ACCEL_TILT_FORWARD, GesturePrefs.FaceGesture.GYRO_PITCH_UP -> "▲"
            GesturePrefs.FaceGesture.ACCEL_TILT_BACKWARD, GesturePrefs.FaceGesture.GYRO_PITCH_DOWN -> "▼"
            GesturePrefs.FaceGesture.ACCEL_TILT_LEFT, GesturePrefs.FaceGesture.GYRO_ROLL_LEFT, GesturePrefs.FaceGesture.GYRO_TWIST_LEFT -> "◀"
            GesturePrefs.FaceGesture.ACCEL_TILT_RIGHT, GesturePrefs.FaceGesture.GYRO_ROLL_RIGHT, GesturePrefs.FaceGesture.GYRO_TWIST_RIGHT -> "▶"
            GesturePrefs.FaceGesture.ACCEL_SHAKE -> "⚡"
        }
        overlayManager.updateDirection(arrow, true)
        uiHandler.postDelayed({ overlayManager.updateDirection("●", false) }, 650L)
        if (!pilotTestActive && action != GesturePrefs.FaceAction.NONE) FaceActionExecutor.execute(this, action)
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

    fun recalibrateMotionSensors() {
        accelCalibrated = false
        gyroCalibrated = false
        accelArmed = true
        gyroArmed = true
    }

    private fun syncMotionSensors() {
        val sm = sensorManager ?: return
        val wantAccel = GesturePrefs.isModuleEnabled(this, "accel")
        val wantGyro = GesturePrefs.isModuleEnabled(this, "gyro")

        if (wantAccel && !accelRegistered) {
            val s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (s != null) {
                accelCalibrated = false
                accelArmed = true
                accelRegistered = sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
            }
        } else if (!wantAccel && accelRegistered) {
            sm.unregisterListener(this, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER))
            accelRegistered = false
        }

        if (wantGyro && !gyroRegistered) {
            val s = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            if (s != null) {
                gyroCalibrated = false
                gyroArmed = true
                gyroRegistered = sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
            }
        } else if (!wantGyro && gyroRegistered) {
            sm.unregisterListener(this, sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR))
            gyroRegistered = false
        }
        lastMotionStatus = "Accel=$accelRegistered | Gyro=$gyroRegistered"
    }

    private fun stopMotionSensors() {
        if (accelRegistered || gyroRegistered) {
            try { sensorManager?.unregisterListener(this) } catch (_: Exception) {}
        }
        accelRegistered = false
        gyroRegistered = false
        lastMotionStatus = "Sensores apagados"
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        if (!isInTargetApp || !GesturePrefs.isControlEnabled(this) || overlayManager.isPausedByUser) return
        val now = System.currentTimeMillis()

        val manualHold = GesturePrefs.isNeutralManualMode(this)
        val reqNeutralMs = if (manualHold) GesturePrefs.getMotionNeutralHoldMs(this) else 0L

        if (ev.sensor.type == Sensor.TYPE_ACCELEROMETER && GesturePrefs.isModuleEnabled(this, "accel")) {
            val ax = ev.values[0]
            val ay = ev.values[1]
            val az = ev.values[2]
            val mag = kotlin.math.sqrt((ax * ax + ay * ay + az * az).toDouble()).toFloat().coerceAtLeast(0.1f)
            val pitchDeg = Math.toDegrees(kotlin.math.atan2(az.toDouble(), ay.toDouble())).toFloat()
            val yz = kotlin.math.sqrt((ay * ay + az * az).toDouble()).toFloat().coerceAtLeast(0.1f)
            val rollDeg = Math.toDegrees(kotlin.math.atan2(ax.toDouble(), yz.toDouble())).toFloat()

            if (!accelCalibrated) {
                accelBasePitch = pitchDeg
                accelBaseRoll = rollDeg
                accelCalibrated = true
                return
            }
            var dPitch = pitchDeg - accelBasePitch
            if (dPitch > 180f) dPitch -= 360f
            if (dPitch < -180f) dPitch += 360f
            val dRoll = rollDeg - accelBaseRoll
            val tFwd = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.ACCEL_TILT_FORWARD)
            val tBack = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.ACCEL_TILT_BACKWARD)
            val tLeft = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.ACCEL_TILT_LEFT)
            val tRight = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.ACCEL_TILT_RIGHT)
            val minPitchReset = minOf(tFwd, tBack) * 0.55f
            val minRollReset = minOf(tLeft, tRight) * 0.55f
            val linearShake = kotlin.math.abs(mag - SensorManager.GRAVITY_EARTH)

            val inAccelNeutral = kotlin.math.abs(dPitch) < minPitchReset && kotlin.math.abs(dRoll) < minRollReset
            if (inAccelNeutral) {
                if (accelNeutralSinceMs == 0L) accelNeutralSinceMs = now
                if (!accelArmed && (now - accelNeutralSinceMs) >= reqNeutralMs) {
                    accelArmed = true
                }
            } else {
                accelNeutralSinceMs = 0L
            }
            if (!accelArmed) return

            val g: GesturePrefs.FaceGesture? = when {
                linearShake > 6.8f && GesturePrefs.getAction(this, GesturePrefs.FaceGesture.ACCEL_SHAKE) != GesturePrefs.FaceAction.NONE -> GesturePrefs.FaceGesture.ACCEL_SHAKE
                dPitch < -tFwd -> GesturePrefs.FaceGesture.ACCEL_TILT_FORWARD
                dPitch > tBack -> GesturePrefs.FaceGesture.ACCEL_TILT_BACKWARD
                dRoll > tLeft -> GesturePrefs.FaceGesture.ACCEL_TILT_LEFT
                dRoll < -tRight -> GesturePrefs.FaceGesture.ACCEL_TILT_RIGHT
                else -> null
            }
            if (g != null && GesturePrefs.getAction(this, g) != GesturePrefs.FaceAction.NONE) {
                accelArmed = false
                accelNeutralSinceMs = 0L
                triggerDetectedGesture(g, now)
            }
        } else if (ev.sensor.type == Sensor.TYPE_ROTATION_VECTOR && GesturePrefs.isModuleEnabled(this, "gyro")) {
            val rotMat = FloatArray(9)
            val orient = FloatArray(3)
            SensorManager.getRotationMatrixFromVector(rotMat, ev.values)
            SensorManager.getOrientation(rotMat, orient)
            val yawDeg = Math.toDegrees(orient[0].toDouble()).toFloat()
            val pitchDeg = Math.toDegrees(orient[1].toDouble()).toFloat()
            val rollDeg = Math.toDegrees(orient[2].toDouble()).toFloat()

            if (!gyroCalibrated) {
                gyroBaseYaw = yawDeg
                gyroBasePitch = pitchDeg
                gyroBaseRoll = rollDeg
                gyroCalibrated = true
                return
            }
            var dYaw = yawDeg - gyroBaseYaw
            if (dYaw > 180f) dYaw -= 360f
            if (dYaw < -180f) dYaw += 360f
            val dPitch = pitchDeg - gyroBasePitch
            val dRoll = rollDeg - gyroBaseRoll
            val tUp = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.GYRO_PITCH_UP)
            val tDown = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.GYRO_PITCH_DOWN)
            val tRollL = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.GYRO_ROLL_LEFT)
            val tRollR = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.GYRO_ROLL_RIGHT)
            val tTwistL = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.GYRO_TWIST_LEFT)
            val tTwistR = GesturePrefs.getGestureAngle(this, GesturePrefs.FaceGesture.GYRO_TWIST_RIGHT)

            val inGyroNeutral = kotlin.math.abs(dPitch) < minOf(tUp, tDown) * 0.55f &&
                kotlin.math.abs(dRoll) < minOf(tRollL, tRollR) * 0.55f &&
                kotlin.math.abs(dYaw) < minOf(tTwistL, tTwistR) * 0.55f
            if (inGyroNeutral) {
                if (gyroNeutralSinceMs == 0L) gyroNeutralSinceMs = now
                if (!gyroArmed && (now - gyroNeutralSinceMs) >= reqNeutralMs) {
                    gyroArmed = true
                }
            } else {
                gyroNeutralSinceMs = 0L
            }
            if (!gyroArmed) return

            val g: GesturePrefs.FaceGesture? = when {
                dPitch < -tUp -> GesturePrefs.FaceGesture.GYRO_PITCH_UP
                dPitch > tDown -> GesturePrefs.FaceGesture.GYRO_PITCH_DOWN
                dRoll < -tRollL -> GesturePrefs.FaceGesture.GYRO_ROLL_LEFT
                dRoll > tRollR -> GesturePrefs.FaceGesture.GYRO_ROLL_RIGHT
                dYaw < -tTwistL -> GesturePrefs.FaceGesture.GYRO_TWIST_LEFT
                dYaw > tTwistR -> GesturePrefs.FaceGesture.GYRO_TWIST_RIGHT
                else -> null
            }
            if (g != null && GesturePrefs.getAction(this, g) != GesturePrefs.FaceAction.NONE) {
                gyroArmed = false
                triggerDetectedGesture(g, now)
            }
        }
    }

    override fun onDestroy() {
        instance = null
        isRunning = false
        screenOffReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        screenOffReceiver = null
        stopCameraAnalysis()
        stopMotionSensors()
        overlayManager.hide()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
