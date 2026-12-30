package com.yumobs.app.model

import android.content.Context
import android.view.KeyEvent
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedGame(
    val packageName: String,
    val name: String
)

data class BindPoint(
    val id: String,
    val keyCode: Int,       // Код клавиши или кнопки мыши
    val isMouseButton: Boolean = false,
    val x: Float,           // Координата на экране (0f..1f или пиксели)
    val y: Float,
    val label: String
)

data class JoystickConfig(
    val centerX: Float,
    val centerY: Float,
    val radius: Float = 140f,
    val keyUp: Int = KeyEvent.KEYCODE_W,
    val keyDown: Int = KeyEvent.KEYCODE_S,
    val keyLeft: Int = KeyEvent.KEYCODE_A,
    val keyRight: Int = KeyEvent.KEYCODE_D
)

data class CameraConfig(
    val centerX: Float,
    val centerY: Float,
    val sensitivity: Float = 1.0f
)

data class KeymapProfile(
    val packageName: String,
    val buttons: MutableList<BindPoint> = mutableListOf(),
    val joystick: JoystickConfig? = null,
    val camera: CameraConfig? = null,
    val hideBindsKeyCode: Int = KeyEvent.KEYCODE_F1, // Бинд на скрытие/показ кнопок
    val buttonsHidden: Boolean = false
)

object ProfileStorage {
    private const val PREFS_NAME = "yumobs_storage"
    private const val KEY_GAMES = "saved_games"
    private const val KEY_PROFILE_PREFIX = "profile_"
    private val gson = Gson()

    fun getSavedGames(context: Context): MutableList<SavedGame> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_GAMES, null) ?: return mutableListOf()
        return try {
            val type = object : TypeToken<MutableList<SavedGame>>() {}.type
            gson.fromJson(json, type) ?: mutableListOf()
        } catch (e: Exception) {
            AppLog.log("Ошибка чтения списка игр: ${e.message}")
            mutableListOf()
        }
    }

    fun saveGames(context: Context, games: List<SavedGame>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_GAMES, gson.toJson(games)).apply()
    }

    fun getProfile(context: Context, packageName: String): KeymapProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_PROFILE_PREFIX + packageName, null)
            ?: return KeymapProfile(packageName)
        return try {
            gson.fromJson(json, KeymapProfile::class.java) ?: KeymapProfile(packageName)
        } catch (e: Exception) {
            AppLog.log("Ошибка чтения профиля $packageName: ${e.message}")
            KeymapProfile(packageName)
        }
    }

    fun saveProfile(context: Context, profile: KeymapProfile) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PROFILE_PREFIX + profile.packageName, gson.toJson(profile)).apply()
    }
}

object AppLog {
    private val lines = mutableListOf<String>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    @Synchronized
    fun log(message: String) {
        val entry = "[${timeFormat.format(Date())}] $message"
        lines.add(entry)
        if (lines.size > 150) {
            lines.removeAt(0)
        }
    }

    @Synchronized
    fun getText(): String {
        return if (lines.isEmpty()) "Логов пока нет." else lines.joinToString("\n")
    }

    @Synchronized
    fun clear() {
        lines.clear()
    }
}
