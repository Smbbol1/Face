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
            GesturePrefs.FaceAction.NONE -> Unit
            GesturePrefs.FaceAction.SWIPE_UP -> dispatchSwipe(service, safeX, h * 0.82f, safeX, h * 0.18f, 420L)
            GesturePrefs.FaceAction.SWIPE_DOWN -> dispatchSwipe(service, safeX, h * 0.20f, safeX, h * 0.82f, 420L)
            GesturePrefs.FaceAction.SWIPE_LEFT -> dispatchSwipe(service, w * 0.85f, cy, w * 0.15f, cy, 380L)
            GesturePrefs.FaceAction.SWIPE_RIGHT -> dispatchSwipe(service, w * 0.15f, cy, w * 0.85f, cy, 380L)
            GesturePrefs.FaceAction.TAP_CENTER -> dispatchTap(service, safeX, cy)
            GesturePrefs.FaceAction.DOUBLE_TAP -> {
                dispatchTap(service, cx, cy)
                Handler(Looper.getMainLooper()).postDelayed({ dispatchTap(service, cx, cy) }, 110L)
            }
            GesturePrefs.FaceAction.GLOBAL_BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            GesturePrefs.FaceAction.GLOBAL_HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            GesturePrefs.FaceAction.GLOBAL_RECENTS -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            GesturePrefs.FaceAction.OPEN_TARGET_APP -> openTargetApp(service)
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
