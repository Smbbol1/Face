package com.example.app

import android.content.Context

object GesturePrefs {
    private const val PREF_NAME = "face_pilot_prefs"

    enum class FaceGesture(
        val key: String,
        val label: String,
        val defaultAction: FaceAction
    ) {
        HEAD_UP("gesture_head_up", "Cabeza: Arriba (Normal)", FaceAction.THREE_QUARTER_UP),
        HEAD_UP_SLOW("gesture_head_up_slow", "Cabeza: Arriba Lento", FaceAction.NONE),
        HEAD_UP_FAST("gesture_head_up_fast", "Cabeza: Arriba Rápido", FaceAction.NONE),
        HEAD_DOWN("gesture_head_down", "Cabeza: Abajo (Normal)", FaceAction.THREE_QUARTER_DOWN),
        HEAD_DOWN_SLOW("gesture_head_down_slow", "Cabeza: Abajo Lento", FaceAction.NONE),
        HEAD_DOWN_FAST("gesture_head_down_fast", "Cabeza: Abajo Rápido", FaceAction.NONE),
        HEAD_LEFT("gesture_head_left", "Cabeza: Izquierda", FaceAction.THREE_QUARTER_LEFT),
        HEAD_RIGHT("gesture_head_right", "Cabeza: Derecha", FaceAction.THREE_QUARTER_RIGHT),
        HEAD_UP_LEFT("gesture_head_up_left", "Cabeza: Diagonal Arriba-Izquierda", FaceAction.NONE),
        HEAD_UP_RIGHT("gesture_head_up_right", "Cabeza: Diagonal Arriba-Derecha", FaceAction.NONE),
        HEAD_DOWN_LEFT("gesture_head_down_left", "Cabeza: Diagonal Abajo-Izquierda", FaceAction.NONE),
        HEAD_DOWN_RIGHT("gesture_head_down_right", "Cabeza: Diagonal Abajo-Derecha", FaceAction.NONE),
        TILT_LEFT("gesture_tilt_left", "Cabeza: Inclinar Izquierda", FaceAction.SHORT_LEFT),
        TILT_RIGHT("gesture_tilt_right", "Cabeza: Inclinar Derecha", FaceAction.SHORT_RIGHT),
        BLINK_BOTH("gesture_blink_both", "Ojos: Parpadeo Sostenido (Ambos)", FaceAction.NONE),
        EYES_LOOK_UP("gesture_eyes_look_up", "Ojos: Mirando Arriba (Seleccionar)", FaceAction.CLICK_AT_CURSOR),
        WINK_LEFT("gesture_wink_left", "Ojos: Guiño Ojo Izquierdo", FaceAction.NONE),
        WINK_RIGHT("gesture_wink_right", "Ojos: Guiño Ojo Derecho", FaceAction.NONE),
        EYES_WIDE("gesture_eyes_wide", "Ojos: Bien Abiertos", FaceAction.NONE),
        SMILE("gesture_smile", "Boca: Sonrisa Suave", FaceAction.NONE),
        BIG_SMILE("gesture_big_smile", "Boca: Sonrisa Amplia", FaceAction.NONE),
        MOUTH_OPEN("gesture_mouth_open", "Boca: Abrir Boca", FaceAction.NONE),
        MOUTH_WIDE_OPEN("gesture_mouth_wide_open", "Boca: Abrir Boca Grande", FaceAction.NONE),
        LIPS_PRESSED("gesture_lips_pressed", "Boca: Comprimir / Fruncir Labios", FaceAction.NONE),
        TONGUE_OUT("gesture_tongue_out", "Lengua: Sacar Lengua (1 Vez)", FaceAction.NONE),
        TONGUE_DOUBLE("gesture_tongue_double", "Lengua: Sacar Lengua (2 Veces Seguidas)", FaceAction.NONE),
        ACCEL_TILT_FORWARD("gesture_accel_forward", "Acelerómetro: Inclinar Teléfono Adelante", FaceAction.NONE),
        ACCEL_TILT_BACKWARD("gesture_accel_backward", "Acelerómetro: Inclinar Teléfono Atrás", FaceAction.NONE),
        ACCEL_TILT_LEFT("gesture_accel_left", "Acelerómetro: Inclinar Teléfono Izquierda", FaceAction.NONE),
        ACCEL_TILT_RIGHT("gesture_accel_right", "Acelerómetro: Inclinar Teléfono Derecha", FaceAction.NONE),
        ACCEL_SHAKE("gesture_accel_shake", "Acelerómetro: Sacudida Rápida", FaceAction.NONE),
        GYRO_PITCH_UP("gesture_gyro_pitch_up", "Giroscopio: Cabeceo Arriba (Precisión)", FaceAction.NONE),
        GYRO_PITCH_DOWN("gesture_gyro_pitch_down", "Giroscopio: Cabeceo Abajo (Precisión)", FaceAction.NONE),
        GYRO_ROLL_LEFT("gesture_gyro_roll_left", "Giroscopio: Volteo Lateral Izquierda", FaceAction.NONE),
        GYRO_ROLL_RIGHT("gesture_gyro_roll_right", "Giroscopio: Volteo Lateral Derecha", FaceAction.NONE),
        GYRO_TWIST_LEFT("gesture_gyro_twist_left", "Giroscopio: Giro Muñeca Izquierda", FaceAction.NONE),
        GYRO_TWIST_RIGHT("gesture_gyro_twist_right", "Giroscopio: Giro Muñeca Derecha", FaceAction.NONE)
    }

    enum class FaceAction(val id: String, val label: String) {
        NONE("none", "Desactivado (Ninguna)"),
        CENTER_UP("center_up", "Centro -> Arriba"),
        CENTER_DOWN("center_down", "Centro -> Abajo"),
        CENTER_LEFT("center_left", "Centro -> Izquierda"),
        CENTER_RIGHT("center_right", "Centro -> Derecha"),
        CENTER_UP_LEFT("center_up_left", "Centro -> Diagonal Arriba-Izquierda"),
        CENTER_UP_RIGHT("center_up_right", "Centro -> Diagonal Arriba-Derecha"),
        CENTER_DOWN_LEFT("center_down_left", "Centro -> Diagonal Abajo-Izquierda"),
        CENTER_DOWN_RIGHT("center_down_right", "Centro -> Diagonal Abajo-Derecha"),
        THREE_QUARTER_UP("three_quarter_up", "3/4 Abajo -> Arriba (Largo)"),
        THREE_QUARTER_DOWN("three_quarter_down", "3/4 Arriba -> Abajo (Largo)"),
        THREE_QUARTER_LEFT("three_quarter_left", "3/4 Derecha -> Izquierda (Largo)"),
        THREE_QUARTER_RIGHT("three_quarter_right", "3/4 Izquierda -> Derecha (Largo)"),
        THREE_QUARTER_UP_LEFT("three_quarter_up_left", "3/4 -> Diagonal Arriba-Izquierda"),
        THREE_QUARTER_UP_RIGHT("three_quarter_up_right", "3/4 -> Diagonal Arriba-Derecha"),
        THREE_QUARTER_DOWN_LEFT("three_quarter_down_left", "3/4 -> Diagonal Abajo-Izquierda"),
        THREE_QUARTER_DOWN_RIGHT("three_quarter_down_right", "3/4 -> Diagonal Abajo-Derecha"),
        SHORT_UP("short_up", "Desplazamiento Corto -> Arriba"),
        SHORT_DOWN("short_down", "Desplazamiento Corto -> Abajo"),
        SHORT_LEFT("short_left", "Desplazamiento Corto -> Izquierda"),
        SHORT_RIGHT("short_right", "Desplazamiento Corto -> Derecha"),
        EDGE_BOTTOM_UP("edge_bottom_up", "Borde Inferior -> Arriba"),
        EDGE_TOP_DOWN("edge_top_down", "Borde Superior -> Abajo"),
        EDGE_LEFT_RIGHT("edge_left_right", "Borde Izquierdo -> Derecha"),
        EDGE_RIGHT_LEFT("edge_right_left", "Borde Derecho -> Izquierda"),
        CLICK_AT_CURSOR("click_at_cursor", "Clic en Posición del Cursor"),
        SWIPE_UP_AT_CURSOR("swipe_up_at_cursor", "Cursor -> Deslizar Video Arriba"),
        SWIPE_DOWN_AT_CURSOR("swipe_down_at_cursor", "Cursor -> Deslizar Video Abajo");

        companion object {
            fun fromId(id: String?): FaceAction =
                entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    fun getAction(ctx: Context, gesture: FaceGesture): FaceAction {
        val id = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(gesture.key, gesture.defaultAction.id)
        return FaceAction.fromId(id)
    }

    fun setAction(ctx: Context, gesture: FaceGesture, action: FaceAction) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putString(gesture.key, action.id).apply()
    }

    fun isControlEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean("control_enabled", true)

    fun setControlEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("control_enabled", enabled)
            .apply()
    }

    fun getAngleThreshold(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat("angle_threshold", 15f)

    fun setAngleThreshold(ctx: Context, angle: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putFloat("angle_threshold", angle)
            .apply()
    }

    fun getCooldownMs(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong("cooldown_ms", 1200L)

    fun setCooldownMs(ctx: Context, ms: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putLong("cooldown_ms", ms)
            .apply()
    }

    fun getTargetPackage(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("target_pkg", "com.zhiliaoapp.musically") ?: "com.zhiliaoapp.musically"

    fun getTargetAppName(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("target_app_name", "TikTok") ?: "TikTok"

    fun setTargetApp(ctx: Context, pkg: String, name: String) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString("target_pkg", pkg)
            .putString("target_app_name", name)
            .apply()
    }

    fun isCursorMode(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean("cursor_mode", false)

    fun setCursorMode(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("cursor_mode", enabled)
            .apply()
    }

    fun getFastSpeedThreshold(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat("fast_speed_deg_sec", 50f)

    fun setFastSpeedThreshold(ctx: Context, degPerSec: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putFloat("fast_speed_deg_sec", degPerSec)
            .apply()
    }

    fun getBlinkHoldMs(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong("blink_hold_ms", 260L)

    fun setBlinkHoldMs(ctx: Context, ms: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putLong("blink_hold_ms", ms)
            .apply()
    }

    fun getMouthSensitivity(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat("mouth_sensitivity", 0.065f)

    fun setMouthSensitivity(ctx: Context, ratio: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putFloat("mouth_sensitivity", ratio)
            .apply()
    }

    fun getEyeCloseThreshold(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat("eye_close_threshold", 0.40f)

    fun setEyeCloseThreshold(ctx: Context, prob: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putFloat("eye_close_threshold", prob)
            .apply()
    }

    fun isCategoryEnabled(ctx: Context, catKey: String): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean("cat_enabled_$catKey", true)

    fun setCategoryEnabled(ctx: Context, catKey: String, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean("cat_enabled_$catKey", enabled).apply()
    }

    fun getCategoryForGesture(g: FaceGesture): String = when (g) {
        FaceGesture.HEAD_UP, FaceGesture.HEAD_DOWN, FaceGesture.HEAD_LEFT, FaceGesture.HEAD_RIGHT -> "head_basic"
        FaceGesture.HEAD_UP_SLOW, FaceGesture.HEAD_UP_FAST, FaceGesture.HEAD_DOWN_SLOW, FaceGesture.HEAD_DOWN_FAST -> "head_speed"
        FaceGesture.TILT_LEFT, FaceGesture.TILT_RIGHT, FaceGesture.HEAD_UP_LEFT, FaceGesture.HEAD_UP_RIGHT, FaceGesture.HEAD_DOWN_LEFT, FaceGesture.HEAD_DOWN_RIGHT -> "head_diag_tilt"
        FaceGesture.BLINK_BOTH, FaceGesture.EYES_LOOK_UP, FaceGesture.WINK_LEFT, FaceGesture.WINK_RIGHT, FaceGesture.EYES_WIDE -> "eyes"
        FaceGesture.SMILE, FaceGesture.BIG_SMILE -> "smile"
        FaceGesture.MOUTH_OPEN, FaceGesture.MOUTH_WIDE_OPEN, FaceGesture.LIPS_PRESSED -> "mouth"
        FaceGesture.TONGUE_OUT, FaceGesture.TONGUE_DOUBLE -> "tongue"
        FaceGesture.ACCEL_TILT_FORWARD, FaceGesture.ACCEL_TILT_BACKWARD, FaceGesture.ACCEL_TILT_LEFT, FaceGesture.ACCEL_TILT_RIGHT, FaceGesture.ACCEL_SHAKE -> "accel"
        FaceGesture.GYRO_PITCH_UP, FaceGesture.GYRO_PITCH_DOWN, FaceGesture.GYRO_ROLL_LEFT, FaceGesture.GYRO_ROLL_RIGHT, FaceGesture.GYRO_TWIST_LEFT, FaceGesture.GYRO_TWIST_RIGHT -> "gyro"
    }

    fun isModuleEnabled(ctx: Context, modKey: String): Boolean {
        val defaultOn = (modKey == "face")
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean("module_enabled_$modKey", defaultOn)
    }

    fun setModuleEnabled(ctx: Context, modKey: String, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean("module_enabled_$modKey", enabled).apply()
    }

    fun getAccelAngleThreshold(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getFloat("accel_angle_deg", 22f)

    fun setAccelAngleThreshold(ctx: Context, deg: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putFloat("accel_angle_deg", deg).apply()
    }

    fun getGyroAngleThreshold(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getFloat("gyro_angle_deg", 20f)

    fun setGyroAngleThreshold(ctx: Context, deg: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putFloat("gyro_angle_deg", deg).apply()
    }

    fun getBlinkBothSec(ctx: Context): Int =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt("blink_both_sec", 1)

    fun setBlinkBothSec(ctx: Context, sec: Int) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putInt("blink_both_sec", sec.coerceIn(1, 5)).apply()
    }

    fun getEyesLookUpSec(ctx: Context): Int =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getInt("eyes_look_up_sec", 1)

    fun setEyesLookUpSec(ctx: Context, sec: Int) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putInt("eyes_look_up_sec", sec.coerceIn(1, 5)).apply()
    }

    fun getDoubleGestureWindowMs(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong("double_gesture_ms", 950L)

    fun setDoubleGestureWindowMs(ctx: Context, ms: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putLong("double_gesture_ms", ms)
            .apply()
    }

    fun getGestureAngle(ctx: Context, gesture: FaceGesture): Float {
        val fallback = if (getCategoryForGesture(gesture) == "gyro") getGyroAngleThreshold(ctx) else getAccelAngleThreshold(ctx)
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getFloat("gesture_angle_${gesture.key}", fallback)
    }

    fun setGestureAngle(ctx: Context, gesture: FaceGesture, deg: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putFloat("gesture_angle_${gesture.key}", deg)
            .apply()
    }

    fun getMotionNeutralHoldMs(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getLong("motion_neutral_hold_ms", 600L)

    fun setMotionNeutralHoldMs(ctx: Context, ms: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putLong("motion_neutral_hold_ms", ms)
            .apply()
    }

    fun isNeutralManualMode(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean("neutral_manual_mode", false)

    fun setNeutralManualMode(ctx: Context, manual: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean("neutral_manual_mode", manual)
            .apply()
    }
}
