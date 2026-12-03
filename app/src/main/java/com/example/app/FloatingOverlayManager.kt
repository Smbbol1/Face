package com.example.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs

class FloatingOverlayManager(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var bubbleView: FaceIndicatorView? = null
    private var params: WindowManager.LayoutParams? = null
    private var promptDialog: AlertDialog? = null
    private var trailView: GestureTrailView? = null
    private var cursorView: CursorView? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    var cursorX = 400f
        private set
    var cursorY = 670f
        private set
    private val handler = Handler(Looper.getMainLooper())
    var isPausedByUser = false

    fun showEnablePrompt(appName: String, onConfirm: () -> Unit) {
        handler.post {
            if (promptDialog?.isShowing == true) return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return@post

            val d = AlertDialog.Builder(context)
                .setTitle("FacePilot")
                .setMessage("Abriste $appName. ¿Deseas habilitar el control facial?")
                .setPositiveButton("Sí, habilitar") { _, _ ->
                    promptDialog = null
                    onConfirm()
                }
                .setNegativeButton("No") { _, _ ->
                    promptDialog = null
                }
                .setOnDismissListener { promptDialog = null }
                .create()

            val winType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            d.window?.setType(winType)
            promptDialog = d
            try {
                d.show()
            } catch (_: Exception) {
                promptDialog = null
            }
        }
    }

    fun show() {
        if (bubbleView != null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val sizePx = (74 * context.resources.displayMetrics.density).toInt()
        params = WindowManager.LayoutParams(
            sizePx, sizePx, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 260
        }

        bubbleView = FaceIndicatorView(context).apply {
            setupTouchAndLongPress(this)
        }

        try {
            windowManager.addView(bubbleView, params)
        } catch (_: Exception) {
            bubbleView = null
        }
    }

    fun isShowing(): Boolean = bubbleView != null

    fun hide() {
        bubbleView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        bubbleView = null
        trailView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        trailView = null
        hideCursor()
    }

    fun showCursor() {
        handler.post {
            if (cursorView != null) return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return@post
            val dm = context.resources.displayMetrics
            cursorX = dm.widthPixels / 2f
            cursorY = dm.heightPixels / 2f
            val sizePx = (38 * dm.density).toInt()
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val lp = WindowManager.LayoutParams(
                sizePx, sizePx, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (cursorX - sizePx / 2f).toInt()
                y = (cursorY - sizePx / 2f).toInt()
            }
            val cv = CursorView(context)
            cursorParams = lp
            cursorView = cv
            try {
                windowManager.addView(cv, lp)
            } catch (_: Exception) {
                cursorView = null
            }
        }
    }

    fun hideCursor() {
        handler.post {
            cursorView?.let {
                try { windowManager.removeView(it) } catch (_: Exception) {}
            }
            cursorView = null
            cursorParams = null
        }
    }

    fun updateCursorFromHead(yaw: Float, pitch: Float) {
        handler.post {
            val cv = cursorView ?: return@post
            val lp = cursorParams ?: return@post
            val dm = context.resources.displayMetrics
            val w = dm.widthPixels.toFloat().coerceAtLeast(1f)
            val h = dm.heightPixels.toFloat().coerceAtLeast(1f)
            val normX = ((-yaw).coerceIn(-25f, 25f) + 25f) / 50f
            val normY = ((-pitch).coerceIn(-22f, 22f) + 22f) / 44f
            val targetX = normX * w
            val targetY = normY * h
            cursorX += (targetX - cursorX) * 0.35f
            cursorY += (targetY - cursorY) * 0.35f
            val half = cv.width / 2f
            lp.x = (cursorX - half).toInt()
            lp.y = (cursorY - half).toInt()
            try {
                windowManager.updateViewLayout(cv, lp)
            } catch (_: Exception) {}
        }
    }

    fun showGestureTrail(x1: Float, y1: Float, x2: Float, y2: Float) {
        handler.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) return@post
            trailView?.let {
                try { windowManager.removeView(it) } catch (_: Exception) {}
            }
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            )
            val tv = GestureTrailView(context, x1, y1, x2, y2)
            trailView = tv
            try {
                windowManager.addView(tv, lp)
                handler.postDelayed({
                    if (trailView === tv) {
                        try { windowManager.removeView(tv) } catch (_: Exception) {}
                        trailView = null
                    }
                }, 550L)
            } catch (_: Exception) {
                trailView = null
            }
        }
    }

    fun updateDirection(arrow: String, activeColor: Boolean) {
        handler.post {
            bubbleView?.setDirection(arrow, activeColor, isPausedByUser)
        }
    }

    private fun setupTouchAndLongPress(view: FaceIndicatorView) {
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var longPressed = false
        val longPressRunnable = Runnable {
            if (!moved) {
                longPressed = true
                showQuickSettingsDialog()
            }
        }

        view.setOnTouchListener { _, event ->
            val p = params ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = p.x
                    initY = p.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    longPressed = false
                    handler.postDelayed(longPressRunnable, 700L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    p.x = initX + dx
                    p.y = initY + dy
                    try { windowManager.updateViewLayout(view, p) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPressRunnable)
                    if (!moved && !longPressed) {
                        FaceControlService.instance?.toggleQuickPauseFromBubble()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    true
                }
                else -> false
            }
        }
    }

    private fun showQuickSettingsDialog() {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(44, 36, 44, 36)
        }

        val tvTitle = TextView(context).apply {
            text = "FacePilot - Ajuste Rápido"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 18f
        }

        val curAngle = GesturePrefs.getAngleThreshold(context).toInt()
        val tvAngle = TextView(context).apply {
            text = "Sensibilidad (Ángulo): ${curAngle}°"
            setTextColor(Color.WHITE)
            setPadding(0, 24, 0, 8)
        }
        val seekAngle = SeekBar(context).apply {
            max = 22
            progress = (curAngle - 8).coerceIn(0, 22)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val valDeg = p + 8
                    tvAngle.text = "Sensibilidad (Ángulo): ${valDeg}°"
                    GesturePrefs.setAngleThreshold(context, valDeg.toFloat())
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }

        val curCd = GesturePrefs.getCooldownMs(context)
        val tvCd = TextView(context).apply {
            text = "Pausa entre gestos: ${String.format("%.1f", curCd / 1000f)} s"
            setTextColor(Color.WHITE)
            setPadding(0, 20, 0, 8)
        }
        val seekCd = SeekBar(context).apply {
            max = 25
            progress = ((curCd - 500L) / 100L).toInt().coerceIn(0, 25)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val ms = 500L + (p * 100L)
                    tvCd.text = "Pausa entre gestos: ${String.format("%.1f", ms / 1000f)} s"
                    GesturePrefs.setCooldownMs(context, ms)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }

        box.addView(tvTitle)
        box.addView(tvAngle)
        box.addView(seekAngle)
        box.addView(tvCd)
        box.addView(seekCd)

        val dialog = AlertDialog.Builder(context)
            .setView(box)
            .setPositiveButton("Ajustes") { _, _ ->
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(intent)
            }
            .setNeutralButton(if (isPausedByUser) "Reanudar" else "Pausar") { _, _ ->
                FaceControlService.instance?.toggleQuickPauseFromBubble()
            }
            .setNegativeButton("Apagar y ocultar") { _, _ ->
                GesturePrefs.setControlEnabled(context, false)
                FaceControlService.instance?.applyEnabledState(false)
            }
            .create()

        val winType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        dialog.window?.setType(winType)
        dialog.show()
    }

    private class FaceIndicatorView(context: Context) : View(context) {
        private var arrowText = "●"
        private var isTriggered = false
        private var isPaused = false

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(135, 15, 23, 42)
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
            color = Color.argb(190, 0, 229, 255)
        }
        private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.argb(170, 248, 250, 252)
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 44f
            isFakeBoldText = true
            color = Color.parseColor("#00E5FF")
        }

        fun setDirection(arrow: String, triggered: Boolean, paused: Boolean) {
            arrowText = arrow
            isTriggered = triggered
            isPaused = paused
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val r = (width / 2f) - 8f

            ringPaint.color = when {
                isPaused -> Color.argb(190, 239, 68, 68)
                isTriggered -> Color.argb(235, 16, 185, 129)
                else -> Color.argb(180, 0, 229, 255)
            }
            textPaint.color = ringPaint.color

            canvas.drawCircle(cx, cy, r, bgPaint)
            canvas.drawCircle(cx, cy, r, ringPaint)

            val faceRect = RectF(cx - r * 0.48f, cy - r * 0.56f, cx + r * 0.48f, cy + r * 0.56f)
            canvas.drawRoundRect(faceRect, r * 0.4f, r * 0.4f, facePaint)
            canvas.drawCircle(cx - r * 0.18f, cy - r * 0.14f, 4f, facePaint)
            canvas.drawCircle(cx + r * 0.18f, cy - r * 0.14f, 4f, facePaint)

            val yPos = cy + r * 0.36f
            canvas.drawText(arrowText, cx, yPos, textPaint)
        }
    }

    private class GestureTrailView(
        context: Context,
        private val x1: Float,
        private val y1: Float,
        private val x2: Float,
        private val y2: Float
    ) : View(context) {
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 12f
            strokeCap = Paint.Cap.ROUND
            color = Color.argb(220, 16, 185, 129)
        }
        private val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(230, 0, 229, 255)
        }
        private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(240, 16, 185, 129)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawLine(x1, y1, x2, y2, linePaint)
            canvas.drawCircle(x1, y1, 20f, startPaint)
            val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
            val headLen = 42.0
            val p1x = (x2 - headLen * cos(angle - 0.5)).toFloat()
            val p1y = (y2 - headLen * sin(angle - 0.5)).toFloat()
            val p2x = (x2 - headLen * cos(angle + 0.5)).toFloat()
            val p2y = (y2 - headLen * sin(angle + 0.5)).toFloat()
            val path = Path().apply {
                moveTo(x2, y2)
                lineTo(p1x, p1y)
                lineTo(p2x, p2y)
                close()
            }
            canvas.drawPath(path, arrowPaint)
        }
    }

    private class CursorView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#00E5FF")
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#0F172A")
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(170, 16, 185, 129)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawCircle(w * 0.25f, h * 0.25f, w * 0.18f, ringPaint)
            val arrow = Path().apply {
                moveTo(w * 0.18f, h * 0.14f)
                lineTo(w * 0.18f, h * 0.86f)
                lineTo(w * 0.38f, h * 0.68f)
                lineTo(w * 0.54f, h * 0.92f)
                lineTo(w * 0.66f, h * 0.85f)
                lineTo(w * 0.50f, h * 0.61f)
                lineTo(w * 0.78f, h * 0.61f)
                close()
            }
            canvas.drawPath(arrow, fillPaint)
            canvas.drawPath(arrow, strokePaint)
        }
    }
}
