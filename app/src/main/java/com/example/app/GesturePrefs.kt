package com.example.app

import android.content.Context

object GesturePrefs {
    private const val PREF_NAME = "face_pilot_prefs"

    enum class FaceGesture(val key: String, val label: String, val defaultAction: FaceAction) {
        HEAD_UP("head_up", "Cabeza hacia Arriba", FaceAction.SWIPE_UP),
        HEAD_DOWN("head_down", "Cabeza hacia Abajo", FaceAction.SWIPE_DOWN),
        HEAD_LEFT("head_left", "Mirar a la Izquierda", FaceAction.SWIPE_RIGHT),
        HEAD_RIGHT("head_right", "Mirar a la Derecha", FaceAction.SWIPE_LEFT),
        TILT_LEFT("tilt_left", "Inclinar Cabeza Izquierda", FaceAction.GLOBAL_BACK),
        TILT_RIGHT("tilt_right", "Inclinar Cabeza Derecha", FaceAction.DOUBLE_TAP),
        BLINK_BOTH("blink_both", "Parpadeo (Cerrar Ojos)", FaceAction.TAP_CENTER),
        SMILE("smile", "Sonreír / Abrir Boca", FaceAction.OPEN_TARGET_APP)
    }

    enum class FaceAction(val id: Int, val label: String) {
        NONE(0, "Desactivado (Ninguna)"),
        SWIPE_UP(1, "Deslizar Arriba (Siguiente video)"),
        SWIPE_DOWN(2, "Deslizar Abajo (Video anterior)"),
        SWIPE_LEFT(3, "Deslizar Izquierda"),
        SWIPE_RIGHT(4, "Deslizar Derecha"),
        TAP_CENTER(5, "Toque en el centro (Pausar/Play)"),
        DOUBLE_TAP(6, "Doble toque (Me gusta)"),
        GLOBAL_BACK(7, "Botón Atrás"),
        GLOBAL_HOME(8, "Ir a Inicio (Minimizar)"),
        GLOBAL_RECENTS(9, "Apps Recientes"),
        OPEN_TARGET_APP(10, "Abrir App Rápida elegida");

        companion object {
            fun fromId(id: Int): FaceAction = values().firstOrNull { it.id == id } ?: NONE
        }
    }

    fun getAngleThreshold(ctx: Context): Float =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getFloat("angle_threshold", 16f)

    fun setAngleThreshold(ctx: Context, value: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putFloat("angle_threshold", value).apply()
    }

    fun getCooldownMs(ctx: Context): Long =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getLong("cooldown_ms", 1200L)

    fun setCooldownMs(ctx: Context, value: Long) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putLong("cooldown_ms", value).apply()
    }

    fun isControlEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean("control_enabled", true)

    fun setControlEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean("control_enabled", enabled).apply()
    }

    fun getAction(ctx: Context, gesture: FaceGesture): FaceAction {
        val id = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getInt(gesture.key, gesture.defaultAction.id)
        return FaceAction.fromId(id)
    }

    fun setAction(ctx: Context, gesture: FaceGesture, action: FaceAction) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putInt(gesture.key, action.id).apply()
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
}
