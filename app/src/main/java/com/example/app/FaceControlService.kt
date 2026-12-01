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
        if (GesturePrefs.isControlEnabled(this)) {
            overlayManager.show()
        }
        startFrontCameraAnalysis()
    }

    fun applyEnabledState(enabled: Boolean) {
        if (enabled) {
            overlayManager.isPausedByUser = false
            overlayManager.show()
            overlayManager.updateDirection("●", false)
        } else {
            overlayManager.hide()
        }
    }

    private fun isTargetOrTikTok(pkg: String): Boolean {
        val targetPkg = GesturePrefs.getTargetPackage(this)
        if (pkg == targetPkg) return true
        val tikTokPackages = setOf(
            "com.zhiliaoapp.musically",
            "com.zhiliaoapp.musically.go",
            "com.ss.android.ugc.trill",
            "com.ss.android.ugc.trill.go"
        )
        return targetPkg in tikTokPackages && pkg in tikTokPackages
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg == packageName || pkg == "com.android.systemui") return
            if (pkg.contains("inputmethod") || pkg.contains("keyboard")) return

            val inTarget = isTargetOrTikTok(pkg)
            val enabled = GesturePrefs.isControlEnabled(this)

            if (inTarget) {
                wasInTargetApp = true
                if (enabled) {
                    overlayManager.show()
                } else if (lastPromptedPkg != pkg) {
                    lastPromptedPkg = pkg
                    val label = if (pkg.endsWith(".go")) "TikTok Lite" else GesturePrefs.getTargetAppName(this)
                    overlayManager.showEnablePrompt(label) {
                        GesturePrefs.setControlEnabled(this, true)
                        applyEnabledState(true)
                    }
                }
            } else {
                lastPromptedPkg = ""
                overlayManager.hide()
                if (wasInTargetApp) {
                    wasInTargetApp = false
                    if (enabled) {
                        val homeIntent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(homeIntent)
                    }
                }
            }
        }
    }

    private fun startFrontCameraAnalysis() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val cameraProvider = providerFuture.get()
            val options = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
            val detector = FaceDetection.getClient(options)
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor) { proxy -> processFrame(proxy, detector) }
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(this))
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
        overlayManager.hide()
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
