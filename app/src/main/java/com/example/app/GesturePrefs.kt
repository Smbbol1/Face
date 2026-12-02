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

    enum class FaceAction(val label: String) {
        NONE("Desactivado (Ninguna)"),
        CENTER_UP("Centro -> Arriba"),
        CENTER_DOWN("Centro -> Abajo"),
        CENTER_LEFT("Centro -> Izquierda"),
        CENTER_RIGHT("Centro -> Derecha"),
        CENTER_UP_LEFT("Centro -> Diagonal Arriba-Izquierda"),
        CENTER_UP_RIGHT("Centro -> Diagonal Arriba-Derecha"),
        CENTER_DOWN_LEFT("Centro -> Diagonal Abajo-Izquierda"),
        CENTER_DOWN_RIGHT("Centro -> Diagonal Abajo-Derecha"),
        THREE_QUARTER_UP("3/4 Abajo -> Arriba (Largo)"),
        THREE_QUARTER_DOWN("3/4 Arriba -> Abajo (Largo)"),
        THREE_QUARTER_LEFT("3/4 Derecha -> Izquierda (Largo)"),
        THREE_QUARTER_RIGHT("3/4 Izquierda -> Derecha (Largo)"),
        THREE_QUARTER_UP_LEFT("3/4 -> Diagonal Arriba-Izquierda"),
        THREE_QUARTER_UP_RIGHT("3/4 -> Diagonal Arriba-Derecha"),
        THREE_QUARTER_DOWN_LEFT("3/4 -> Diagonal Abajo-Izquierda"),
        THREE_QUARTER_DOWN_RIGHT("3/4 -> Diagonal Abajo-Derecha"),
        SHORT_UP("Desplazamiento Corto -> Arriba"),
        SHORT_DOWN("Desplazamiento Corto -> Abajo"),
        SHORT_LEFT("Desplazamiento Corto -> Izquierda"),
        SHORT_RIGHT("Desplazamiento Corto -> Derecha"),
        EDGE_BOTTOM_UP("Borde Inferior -> Arriba"),
        EDGE_TOP_DOWN("Borde Superior -> Abajo"),
        EDGE_LEFT_RIGHT("Borde Izquierdo -> Derecha"),
        EDGE_RIGHT_LEFT("Borde Derecho -> Izquierda");

        companion object {
            fun fromName(name: String?): FaceAction =
                entries.firstOrNull { it.name == name } ?: NONE
        }
    }

    enum class FaceGesture(val prefKey: String, val label: String, val defaultAction: FaceAction) {
        HEAD_UP("gesture_head_up", "Cabeza: Arriba", FaceAction.CENTER_DOWN),
        HEAD_DOWN("gesture_head_down", "Cabeza: Abajo", FaceAction.CENTER_UP),
        HEAD_LEFT("gesture_head_left", "Cabeza: Izquierda", FaceAction.CENTER_RIGHT),
        HEAD_RIGHT("gesture_head_right", "Cabeza: Derecha", FaceAction.CENTER_LEFT),
        HEAD_UP_LEFT("gesture_head_up_left", "Cabeza: Diagonal Arriba-Izquierda", FaceAction.NONE),
        HEAD_UP_RIGHT("gesture_head_up_right", "Cabeza: Diagonal Arriba-Derecha", FaceAction.NONE),
        HEAD_DOWN_LEFT("gesture_head_down_left", "Cabeza: Diagonal Abajo-Izquierda", FaceAction.NONE),
        HEAD_DOWN_RIGHT("gesture_head_down_right", "Cabeza: Diagonal Abajo-Derecha", FaceAction.NONE),
        TILT_LEFT("gesture_tilt_left", "Cabeza: Inclinar Izquierda", FaceAction.SHORT_LEFT),
        TILT_RIGHT("gesture_tilt_right", "Cabeza: Inclinar Derecha", FaceAction.SHORT_RIGHT),
        BLINK_BOTH("gesture_blink_both", "Ojos: Parpadeo (Ambos)", FaceAction.NONE),
        WINK_LEFT("gesture_wink_left", "Ojos: Guiño Ojo Izquierdo", FaceAction.NONE),
        WINK_RIGHT("gesture_wink_right", "Ojos: Guiño Ojo Derecho", FaceAction.NONE),
        EYES_WIDE("gesture_eyes_wide", "Ojos: Bien Abiertos", FaceAction.NONE),
        SMILE("gesture_smile", "Boca: Sonrisa Suave", FaceAction.NONE),
        BIG_SMILE("gesture_big_smile", "Boca: Sonrisa Amplia", FaceAction.NONE),
        MOUTH_OPEN("gesture_mouth_open", "Boca: Abrir Boca", FaceAction.NONE),
        MOUTH_WIDE_OPEN("gesture_mouth_wide_open", "Boca: Abrir Boca Grande", FaceAction.NONE),
        LIPS_PRESSED("gesture_lips_pressed", "Boca: Comprimir / Fruncir Labios", FaceAction.NONE),
        TONGUE_OUT("gesture_tongue_out", "Lengua: Sacar Lengua / Estirar Mentón", FaceAction.NONE)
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
