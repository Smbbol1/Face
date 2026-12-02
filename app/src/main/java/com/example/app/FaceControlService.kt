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
    private var isInTargetApp = false
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastTriggerTime = 0L
    private var wasInTargetApp = false
    private var lastPromptedPkg = ""

    companion object {
        var instance: FaceControlService? = null
        var isRunning = false
        var lastDetectedLabel = "Ninguno"
        var onGestureListener: ((String) -> Unit)? = null
    }

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry = LifecycleRegistry(this)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        cameraExecutor = Executors.newSingleThreadExecutor()
        overlayManager = FloatingOverlayManager(this)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isRunning = true
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100L
        }
        val currentPkg = rootInActiveWindow?.packageName?.toString()
        if (currentPkg != null && isTargetOrTikTok(currentPkg)) {
            activateForTargetApp()
        }
    }

    fun activateForTargetApp() {
        isInTargetApp = true
        wasInTargetApp = true
        GesturePrefs.setControlEnabled(this, true)
        overlayManager.isPausedByUser = false
        overlayManager.show()
        overlayManager.updateDirection("●", false)
        startFrontCameraAnalysis()
    }

    fun applyEnabledState(enabled: Boolean) {
        if (enabled && isInTargetApp) {
            overlayManager.isPausedByUser = false
            overlayManager.show()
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

            val inTarget = isTargetOrTikTok(pkg)
            if (inTarget == isInTargetApp && overlayManager.isShowing()) return
            isInTargetApp = inTarget
            val enabled = GesturePrefs.isControlEnabled(this)

            if (inTarget) {
                wasInTargetApp = true
                overlayManager.isPausedByUser = !enabled
                overlayManager.show()
                if (enabled) {
                    overlayManager.updateDirection("●", false)
                    startFrontCameraAnalysis()
                } else {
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
            val options = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
            val detector = FaceDetection.getClient(options)
            activeDetector = detector
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor) { proxy -> processFrame(proxy, detector) }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (_: Exception) {
                isCameraRunning = false
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopCameraAnalysis() {
        isCameraRunning = false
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

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun processFrame(proxy: ImageProxy, detector: FaceDetector) {
        val mediaImage = proxy.image
        if (mediaImage == null) {
            proxy.close()
            return
        }
        val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
        detector.process(image)
            .addOnSuccessListener { faces -> faces.firstOrNull()?.let { evaluateFace(it) } }
            .addOnCompleteListener { proxy.close() }
    }

    private fun evaluateFace(face: Face) {
        if (!GesturePrefs.isControlEnabled(this) || overlayManager.isPausedByUser) return
        val now = System.currentTimeMillis()
        if (now - lastTriggerTime < GesturePrefs.getCooldownMs(this)) return

        val threshold = GesturePrefs.getAngleThreshold(this)
        val pitch = face.headEulerAngleX
        val yaw = face.headEulerAngleY
        val roll = face.headEulerAngleZ
        val leftOpen = face.leftEyeOpenProbability ?: 1f
        val rightOpen = face.rightEyeOpenProbability ?: 1f
        val smileProb = face.smilingProbability ?: 0f

        val detected: GesturePrefs.FaceGesture? = when {
            pitch > threshold -> GesturePrefs.FaceGesture.HEAD_UP
            pitch < -threshold -> GesturePrefs.FaceGesture.HEAD_DOWN
            yaw > threshold + 4f -> GesturePrefs.FaceGesture.HEAD_LEFT
            yaw < -(threshold + 4f) -> GesturePrefs.FaceGesture.HEAD_RIGHT
            roll > threshold + 2f -> GesturePrefs.FaceGesture.TILT_LEFT
            roll < -(threshold + 2f) -> GesturePrefs.FaceGesture.TILT_RIGHT
            leftOpen < 0.22f && rightOpen < 0.22f -> GesturePrefs.FaceGesture.BLINK_BOTH
            smileProb > 0.78f -> GesturePrefs.FaceGesture.SMILE
            else -> null
        }

        if (detected != null) {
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
                    GesturePrefs.FaceGesture.TILT_LEFT -> "↶"
                    GesturePrefs.FaceGesture.TILT_RIGHT -> "↷"
                    GesturePrefs.FaceGesture.BLINK_BOTH -> "◉"
                    GesturePrefs.FaceGesture.SMILE -> "★"
                }
                overlayManager.updateDirection(arrow, true)
                uiHandler.postDelayed({ overlayManager.updateDirection("●", false) }, 650L)
                FaceActionExecutor.execute(this, action)
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        isRunning = false
        stopCameraAnalysis()
        overlayManager.hide()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
