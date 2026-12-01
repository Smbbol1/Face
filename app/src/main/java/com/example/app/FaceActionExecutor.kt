package com.example.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.widget.Toast

object FaceActionExecutor {

    fun execute(service: AccessibilityService, action: GesturePrefs.FaceAction) {
        val dm = service.resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val cx = w * 0.5f
        val cy = h * 0.5f

        when (action) {
            GesturePrefs.FaceAction.NONE -> Unit
            GesturePrefs.FaceAction.SWIPE_UP -> dispatchSwipe(service, cx, h * 0.78f, cx, h * 0.22f, 240L)
            GesturePrefs.FaceAction.SWIPE_DOWN -> dispatchSwipe(service, cx, h * 0.25f, cx, h * 0.78f, 240L)
            GesturePrefs.FaceAction.SWIPE_LEFT -> dispatchSwipe(service, w * 0.82f, cy, w * 0.18f, cy, 240L)
            GesturePrefs.FaceAction.SWIPE_RIGHT -> dispatchSwipe(service, w * 0.18f, cy, w * 0.82f, cy, 240L)
            GesturePrefs.FaceAction.TAP_CENTER -> dispatchTap(service, cx, cy)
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

    private fun dispatchSwipe(service: AccessibilityService, x1: Float, y1: Float, x2: Float, y2: Float, duration: Long) {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        service.dispatchGesture(gesture, null, null)
    }

    private fun dispatchTap(service: AccessibilityService, x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        service.dispatchGesture(gesture, null, null)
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
