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
        (service as? FaceControlService)?.logAudit("EXEC -> ${action.name} (${action.label})")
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
            GesturePrefs.FaceAction.CENTER_UP -> dispatchSwipe(service, cx, cy, cx, h * 0.15f, 200L)
            GesturePrefs.FaceAction.CENTER_DOWN -> dispatchSwipe(service, cx, cy, cx, h * 0.85f, 200L)
            GesturePrefs.FaceAction.CENTER_LEFT -> dispatchSwipe(service, cx, cy, w * 0.12f, cy, 190L)
            GesturePrefs.FaceAction.CENTER_RIGHT -> dispatchSwipe(service, cx, cy, w * 0.88f, cy, 190L)
            GesturePrefs.FaceAction.CENTER_UP_LEFT -> dispatchSwipe(service, cx, cy, w * 0.15f, h * 0.18f, 210L)
            GesturePrefs.FaceAction.CENTER_UP_RIGHT -> dispatchSwipe(service, cx, cy, w * 0.85f, h * 0.18f, 210L)
            GesturePrefs.FaceAction.CENTER_DOWN_LEFT -> dispatchSwipe(service, cx, cy, w * 0.15f, h * 0.82f, 210L)
            GesturePrefs.FaceAction.CENTER_DOWN_RIGHT -> dispatchSwipe(service, cx, cy, w * 0.85f, h * 0.82f, 210L)
            GesturePrefs.FaceAction.THREE_QUARTER_UP -> dispatchSwipe(service, cx, h * 0.75f, cx, h * 0.15f, 230L)
            GesturePrefs.FaceAction.THREE_QUARTER_DOWN -> dispatchSwipe(service, cx, h * 0.25f, cx, h * 0.85f, 230L)
            GesturePrefs.FaceAction.THREE_QUARTER_LEFT -> dispatchSwipe(service, w * 0.75f, cy, w * 0.12f, cy, 220L)
            GesturePrefs.FaceAction.THREE_QUARTER_RIGHT -> dispatchSwipe(service, w * 0.25f, cy, w * 0.88f, cy, 220L)
            GesturePrefs.FaceAction.THREE_QUARTER_UP_LEFT -> dispatchSwipe(service, w * 0.75f, h * 0.75f, w * 0.15f, h * 0.15f, 240L)
            GesturePrefs.FaceAction.THREE_QUARTER_UP_RIGHT -> dispatchSwipe(service, w * 0.25f, h * 0.75f, w * 0.85f, h * 0.15f, 240L)
            GesturePrefs.FaceAction.THREE_QUARTER_DOWN_LEFT -> dispatchSwipe(service, w * 0.75f, h * 0.25f, w * 0.15f, h * 0.85f, 240L)
            GesturePrefs.FaceAction.THREE_QUARTER_DOWN_RIGHT -> dispatchSwipe(service, w * 0.25f, h * 0.25f, w * 0.85f, h * 0.85f, 240L)
            GesturePrefs.FaceAction.SHORT_UP -> dispatchSwipe(service, cx, h * 0.58f, cx, h * 0.42f, 150L)
            GesturePrefs.FaceAction.SHORT_DOWN -> dispatchSwipe(service, cx, h * 0.42f, cx, h * 0.58f, 150L)
            GesturePrefs.FaceAction.SHORT_LEFT -> dispatchSwipe(service, w * 0.62f, cy, w * 0.38f, cy, 150L)
            GesturePrefs.FaceAction.SHORT_RIGHT -> dispatchSwipe(service, w * 0.38f, cy, w * 0.62f, cy, 150L)
            GesturePrefs.FaceAction.EDGE_BOTTOM_UP -> dispatchSwipe(service, cx, h * 0.96f, cx, h * 0.35f, 240L)
            GesturePrefs.FaceAction.EDGE_TOP_DOWN -> dispatchSwipe(service, cx, h * 0.04f, cx, h * 0.65f, 240L)
            GesturePrefs.FaceAction.EDGE_LEFT_RIGHT -> dispatchSwipe(service, w * 0.03f, cy, w * 0.70f, cy, 220L)
            GesturePrefs.FaceAction.EDGE_RIGHT_LEFT -> dispatchSwipe(service, w * 0.97f, cy, w * 0.30f, cy, 220L)
            GesturePrefs.FaceAction.CLICK_AT_CURSOR -> {
                val svc = service as? FaceControlService
                val tx = (svc?.getCursorX() ?: cx).coerceIn(w * 0.05f, w * 0.95f)
                val ty = (svc?.getCursorY() ?: cy).coerceIn(h * 0.05f, h * 0.95f)
                svc?.showGestureTrail(tx, ty, tx + 2f, ty + 2f)
                dispatchTap(service, tx, ty)
            }
            GesturePrefs.FaceAction.SWIPE_UP_AT_CURSOR -> {
                val svc = service as? FaceControlService
                val tx = (svc?.getCursorX() ?: cx).coerceIn(w * 0.08f, w * 0.92f)
                val startY = (svc?.getCursorY() ?: (h * 0.72f)).coerceIn(h * 0.45f, h * 0.88f)
                val endY = (startY - h * 0.48f).coerceAtLeast(h * 0.12f)
                dispatchSwipe(service, tx, startY, tx, endY, 220L)
            }
            GesturePrefs.FaceAction.SWIPE_DOWN_AT_CURSOR -> {
                val svc = service as? FaceControlService
                val tx = (svc?.getCursorX() ?: cx).coerceIn(w * 0.08f, w * 0.92f)
                val startY = (svc?.getCursorY() ?: (h * 0.28f)).coerceIn(h * 0.12f, h * 0.55f)
                val endY = (startY + h * 0.48f).coerceAtMost(h * 0.88f)
                dispatchSwipe(service, tx, startY, tx, endY, 220L)
            }
        }
    }

    private fun dispatchSwipe(service: AccessibilityService, x1: Float, y1: Float, x2: Float, y2: Float, duration: Long) {
        mainHandler.post {
            (service as? FaceControlService)?.showGestureTrail(x1, y1, x2, y2)
            val dm = service.resources.displayMetrics
            val coordInfo = "Swipe (${x1.toInt()},${y1.toInt()}->${x2.toInt()},${y2.toInt()}) [Pantalla ${dm.widthPixels}x${dm.heightPixels}]"
            try {
                val path = Path().apply {
                    moveTo(x1, y1)
                    lineTo(x2, y2)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
                val gesture = GestureDescription.Builder().addStroke(stroke).build()
                val sent = service.dispatchGesture(gesture, buildCallback(coordInfo), null)
                lastDispatchResult = if (sent) {
                    "ENVIADO: $coordInfo"
                } else {
                    "ERROR: dispatchGesture devolvio false en $coordInfo"
                }
            } catch (e: Exception) {
                lastDispatchResult = "EXCEPCION dispatchGesture: ${e.message}"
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

    private fun buildCallback(label: String): AccessibilityService.GestureResultCallback {
        return object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                lastDispatchResult = "OK: $label"
                FaceControlService.instance?.logAudit("GESTURE OK: $label")
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                lastDispatchResult = "CANCELADO: $label"
                FaceControlService.instance?.logAudit("GESTURE CANCELADO (bloqueado por sistema/app): $label")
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
