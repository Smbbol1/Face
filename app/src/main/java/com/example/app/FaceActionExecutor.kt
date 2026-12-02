package com.example.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Point
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast

object FaceActionExecutor {

    private val mainHandler = Handler(Looper.getMainLooper())
    var lastDispatchResult = "Sin gestos ejecutados aun"

    fun execute(service: AccessibilityService, action: GesturePrefs.FaceAction) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val size = Point()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealSize(size)
        val w = if (size.x > 0) size.x.toFloat() else service.resources.displayMetrics.widthPixels.toFloat()
        val h = if (size.y > 0) size.y.toFloat() else service.resources.displayMetrics.heightPixels.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f
        val safeX = w * 0.42f

        when (action) {
            FaceAction.NONE -> Unit
            FaceAction.CENTER_UP -> performSwipe(cx, cy, cx, height * 0.15f, 200L)
            FaceAction.CENTER_DOWN -> performSwipe(cx, cy, cx, height * 0.85f, 200L)
            FaceAction.CENTER_LEFT -> performSwipe(cx, cy, width * 0.12f, cy, 190L)
            FaceAction.CENTER_RIGHT -> performSwipe(cx, cy, width * 0.88f, cy, 190L)
            FaceAction.CENTER_UP_LEFT -> performSwipe(cx, cy, width * 0.15f, height * 0.18f, 210L)
            FaceAction.CENTER_UP_RIGHT -> performSwipe(cx, cy, width * 0.85f, height * 0.18f, 210L)
            FaceAction.CENTER_DOWN_LEFT -> performSwipe(cx, cy, width * 0.15f, height * 0.82f, 210L)
            FaceAction.CENTER_DOWN_RIGHT -> performSwipe(cx, cy, width * 0.85f, height * 0.82f, 210L)
            FaceAction.THREE_QUARTER_UP -> performSwipe(cx, height * 0.75f, cx, height * 0.15f, 230L)
            FaceAction.THREE_QUARTER_DOWN -> performSwipe(cx, height * 0.25f, cx, height * 0.85f, 230L)
            FaceAction.THREE_QUARTER_LEFT -> performSwipe(width * 0.75f, cy, width * 0.12f, cy, 220L)
            FaceAction.THREE_QUARTER_RIGHT -> performSwipe(width * 0.25f, cy, width * 0.88f, cy, 220L)
            FaceAction.THREE_QUARTER_UP_LEFT -> performSwipe(width * 0.75f, height * 0.75f, width * 0.15f, height * 0.15f, 240L)
            FaceAction.THREE_QUARTER_UP_RIGHT -> performSwipe(width * 0.25f, height * 0.75f, width * 0.85f, height * 0.15f, 240L)
            FaceAction.THREE_QUARTER_DOWN_LEFT -> performSwipe(width * 0.75f, height * 0.25f, width * 0.15f, height * 0.85f, 240L)
            FaceAction.THREE_QUARTER_DOWN_RIGHT -> performSwipe(width * 0.25f, height * 0.25f, width * 0.85f, height * 0.85f, 240L)
            FaceAction.SHORT_UP -> performSwipe(cx, height * 0.58f, cx, height * 0.42f, 150L)
            FaceAction.SHORT_DOWN -> performSwipe(cx, height * 0.42f, cx, height * 0.58f, 150L)
            FaceAction.SHORT_LEFT -> performSwipe(width * 0.62f, cy, width * 0.38f, cy, 150L)
            FaceAction.SHORT_RIGHT -> performSwipe(width * 0.38f, cy, width * 0.62f, cy, 150L)
            FaceAction.EDGE_BOTTOM_UP -> performSwipe(cx, height * 0.96f, cx, height * 0.35f, 240L)
            FaceAction.EDGE_TOP_DOWN -> performSwipe(cx, height * 0.04f, cx, height * 0.65f, 240L)
            FaceAction.EDGE_LEFT_RIGHT -> performSwipe(width * 0.03f, cy, width * 0.70f, cy, 220L)
            FaceAction.EDGE_RIGHT_LEFT -> performSwipe(width * 0.97f, cy, width * 0.30f, cy, 220L)
        }
    }

    private fun buildCallback(desc: String): AccessibilityService.GestureResultCallback {
        return object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                lastDispatchResult = "OK: $desc completado"
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                lastDispatchResult = "CANCELADO: $desc rechazado por el sistema"
            }
        }
    }

    private fun dispatchSwipe(service: AccessibilityService, x1: Float, y1: Float, x2: Float, y2: Float, duration: Long) {
        mainHandler.post {
            val path = Path().apply {
                moveTo(x1, y1)
                lineTo(x2, y2)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val sent = service.dispatchGesture(gesture, buildCallback("Swipe (${x1.toInt()},${y1.toInt()}->${x2.toInt()},${y2.toInt()})"), null)
            if (!sent) {
                lastDispatchResult = "ERROR: dispatchGesture devolvio false (revisar permiso gestos)"
            }
        }
    }

    private fun dispatchTap(service: AccessibilityService, x: Float, y: Float) {
        mainHandler.post {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 80L)
            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            val sent = service.dispatchGesture(gesture, buildCallback("Tap (${x.toInt()},${y.toInt()})"), null)
            if (!sent) {
                lastDispatchResult = "ERROR: dispatchGesture Tap devolvio false"
            }
        }
    }

    private fun openTargetApp(service: AccessibilityService) {
        val pkg = GesturePrefs.getTargetPackage(service)
        val launchIntent = service.packageManager.getLaunchIntentForPackage(pkg)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            service.startActivity(launchIntent)
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(service, "App no instalada: $pkg", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
