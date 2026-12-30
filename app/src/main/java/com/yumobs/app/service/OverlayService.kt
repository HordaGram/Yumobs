package com.yumobs.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.yumobs.app.R
import com.yumobs.app.databinding.LayoutCapsuleBinding
import com.yumobs.app.databinding.LayoutKeyWaitDialogBinding
import com.yumobs.app.model.AppLog
import com.yumobs.app.model.BindPoint
import com.yumobs.app.model.CameraConfig
import com.yumobs.app.model.JoystickConfig
import com.yumobs.app.model.KeymapProfile
import com.yumobs.app.model.ProfileStorage
import com.yumobs.app.ui.OverlayCanvasView
import java.util.UUID
import kotlin.math.abs

class OverlayService : Service() {

    companion object {
        const val EXTRA_PACKAGE_NAME = "extra_pkg"
        const val EXTRA_GAME_NAME = "extra_game_name"
        private const val CHANNEL_ID = "yumobs_overlay_channel"
        private const val NOTIF_ID = 2001
    }

    private lateinit var windowManager: WindowManager
    private lateinit var themedInflater: LayoutInflater

    private lateinit var canvasView: OverlayCanvasView
    private lateinit var canvasParams: WindowManager.LayoutParams

    private lateinit var capsuleBinding: LayoutCapsuleBinding
    private lateinit var capsuleParams: WindowManager.LayoutParams

    private var waitContainer: View? = null

    private var currentPackage = ""
    private var currentGameName = "Игра"
    private var profile = KeymapProfile("")
    private var isMenuExpanded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val themedContext = ContextThemeWrapper(this, R.style.Theme_Yumobs)
        themedInflater = LayoutInflater.from(themedContext)

        startForegroundNotification()
        setupCanvasOverlay()
        setupCapsuleOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE_NAME)
        val gameName = intent?.getStringExtra(EXTRA_GAME_NAME)
        if (!pkg.isNullOrEmpty()) {
            currentPackage = pkg
            currentGameName = gameName ?: pkg
            profile = ProfileStorage.getProfile(this, currentPackage)
            canvasView.profile = profile
            refreshMenuUi()
            AppLog.log("Капсула загружена для: $currentGameName")
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        removeWaitDialog()
        try {
            windowManager.removeView(capsuleBinding.root)
        } catch (_: Exception) {}
        try {
            windowManager.removeView(canvasView)
        } catch (_: Exception) {}
        AppLog.log("Капсула закрыта")
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Капсула yumobs",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("yumobs активен")
            .setContentText("Плавающая капсула запущена")
            .setSmallIcon(R.drawable.ic_yumobs_logo)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun setupCanvasOverlay() {
        canvasView = OverlayCanvasView(this)
        canvasParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        canvasView.onEmptyTap = { x, y ->
            showWaitDialogForButton(x, y)
        }
        canvasView.onProfileChanged = { updated ->
            profile = updated
            ProfileStorage.saveProfile(this, profile)
        }

        windowManager.addView(canvasView, canvasParams)
    }

    private fun setupCapsuleOverlay() {
        capsuleBinding = LayoutCapsuleBinding.inflate(themedInflater)

        val density = resources.displayMetrics.density
        capsuleBinding.btnCapsule.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#E615151E"))
            setStroke((2f * density).toInt(), Color.parseColor("#A864FF"))
        }
        capsuleBinding.llCapsuleMenu.background = GradientDrawable().apply {
            cornerRadius = 16f * density
            setColor(Color.parseColor("#F215151E"))
            setStroke((1.5f * density).toInt(), Color.parseColor("#A864FF"))
        }

        capsuleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (140 * density).toInt()
        }

        var startX = 0
        var startY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var moved = false

        capsuleBinding.btnCapsule.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = capsuleParams.x
                    startY = capsuleParams.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchStartX
                    val dy = event.rawY - touchStartY
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        capsuleParams.x = startX + dx.toInt()
                        capsuleParams.y = startY + dy.toInt()
                        windowManager.updateViewLayout(capsuleBinding.root, capsuleParams)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        isMenuExpanded = !isMenuExpanded
                        capsuleBinding.llCapsuleMenu.visibility =
                            if (isMenuExpanded) View.VISIBLE else View.GONE
                    }
                    true
                }
                else -> false
            }
        }

        capsuleBinding.btnToggleEdit.setOnClickListener {
            setEditMode(!canvasView.isEditMode)
        }

        capsuleBinding.btnAddJoystick.setOnClickListener {
            if (!canvasView.isEditMode) setEditMode(true)
            if (profile.joystick == null) {
                val dm = resources.displayMetrics
                val joy = JoystickConfig(
                    centerX = dm.widthPixels * 0.2f,
                    centerY = dm.heightPixels * 0.7f,
                    radius = 75f * dm.density
                )
                profile = profile.copy(joystick = joy)
                canvasView.profile = profile
                ProfileStorage.saveProfile(this, profile)
            } else {
                Toast.makeText(this, "Джойстик уже есть на экране (перетащи его)", Toast.LENGTH_SHORT).show()
            }
        }

        capsuleBinding.btnAddCamera.setOnClickListener {
            if (!canvasView.isEditMode) setEditMode(true)
            if (profile.camera == null) {
                val dm = resources.displayMetrics
                val cam = CameraConfig(
                    centerX = dm.widthPixels * 0.72f,
                    centerY = dm.heightPixels * 0.48f
                )
                profile = profile.copy(camera = cam)
                canvasView.profile = profile
                ProfileStorage.saveProfile(this, profile)
            } else {
                Toast.makeText(this, "Область камеры уже на экране (перетащи её)", Toast.LENGTH_SHORT).show()
            }
        }

        capsuleBinding.btnBindHideKey.setOnClickListener {
            showWaitDialogForHideKey()
        }

        capsuleBinding.btnToggleButtonsVis.setOnClickListener {
            profile = profile.copy(buttonsHidden = !profile.buttonsHidden)
            canvasView.profile = profile
            ProfileStorage.saveProfile(this, profile)
            refreshMenuUi()
        }

        capsuleBinding.btnSaveClose.setOnClickListener {
            ProfileStorage.saveProfile(this, profile)
            setEditMode(false)
            isMenuExpanded = false
            capsuleBinding.llCapsuleMenu.visibility = View.GONE
            Toast.makeText(this, "Настройки сохранены!", Toast.LENGTH_SHORT).show()
        }

        capsuleBinding.btnStopOverlay.setOnClickListener {
            stopSelf()
        }

        windowManager.addView(capsuleBinding.root, capsuleParams)
        refreshMenuUi()
    }

    private fun setEditMode(enabled: Boolean) {
        canvasView.isEditMode = enabled
        canvasParams.flags = if (enabled) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        }
        windowManager.updateViewLayout(canvasView, canvasParams)
        refreshMenuUi()
    }

    private fun refreshMenuUi() {
        capsuleBinding.tvMenuTitle.text = "yumobs • $currentGameName"
        capsuleBinding.btnToggleEdit.text =
            if (canvasView.isEditMode) "Редактор кнопок: ВКЛ" else "Редактор кнопок: ВЫКЛ"
        capsuleBinding.btnBindHideKey.text =
            "Скрытие кнопок: ${formatKeyLabel(profile.hideBindsKeyCode, false)}"
        capsuleBinding.btnToggleButtonsVis.text =
            if (profile.buttonsHidden) "Показать кнопки на экране" else "Скрыть кнопки на экране"
    }

    private fun showWaitDialogForButton(x: Float, y: Float) {
        showWaitKeyWindow(
            title = "Ожидание ввода...",
            subtitle = "Нажмите клавишу на клавиатуре\nили кнопку мыши для этой точки",
            allowMouseButtons = true
        ) { code, isMouse, label ->
            val updated = profile.buttons.toMutableList()
            updated.add(
                BindPoint(
                    id = UUID.randomUUID().toString(),
                    keyCode = code,
                    isMouseButton = isMouse,
                    x = x,
                    y = y,
                    label = label
                )
            )
            profile = profile.copy(buttons = updated)
            canvasView.profile = profile
            ProfileStorage.saveProfile(this, profile)
            AppLog.log("Добавлен бинд [$label] в (${x.toInt()}, ${y.toInt()})")
        }
    }

    private fun showWaitDialogForHideKey() {
        showWaitKeyWindow(
            title = "Бинд скрытия кнопок",
            subtitle = "Нажмите клавишу на клавиатуре,\nкоторая будет скрывать/показывать кнопки",
            allowMouseButtons = false
        ) { code, _, label ->
            profile = profile.copy(hideBindsKeyCode = code)
            ProfileStorage.saveProfile(this, profile)
            refreshMenuUi()
            Toast.makeText(this, "Клавиша скрытия: $label", Toast.LENGTH_SHORT).show()
            AppLog.log("Установлена клавиша скрытия кнопок: $label")
        }
    }

    private fun showWaitKeyWindow(
        title: String,
        subtitle: String,
        allowMouseButtons: Boolean,
        onCaptured: (code: Int, isMouse: Boolean, label: String) -> Unit
    ) {
        removeWaitDialog()

        val waitBinding = LayoutKeyWaitDialogBinding.inflate(themedInflater)
        waitBinding.tvWaitTitle.text = title
        waitBinding.tvWaitSubtitle.text = subtitle

        val density = resources.displayMetrics.density
        waitBinding.root.background = GradientDrawable().apply {
            cornerRadius = 18f * density
            setColor(Color.parseColor("#F515151E"))
            setStroke((2f * density).toInt(), Color.parseColor("#A864FF"))
        }

        val container = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN && event.keyCode != KeyEvent.KEYCODE_UNKNOWN) {
                    val code = event.keyCode
                    val label = formatKeyLabel(code, false)
                    removeWaitDialog()
                    onCaptured(code, false, label)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
                if (allowMouseButtons && event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) {
                    val btn = event.actionButton
                    if (btn != 0) {
                        removeWaitDialog()
                        onCaptured(btn, true, formatKeyLabel(btn, true))
                        return true
                    }
                }
                return super.dispatchGenericMotionEvent(event)
            }

            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    // Если нажали по кнопке "Отмена", даём ей сработать
                    val cancelRect = Rect()
                    waitBinding.btnWaitCancel.getGlobalVisibleRect(cancelRect)
                    if (cancelRect.contains(event.rawX.toInt(), event.rawY.toInt())) {
                        return super.dispatchTouchEvent(event)
                    }
                    // Если кликнули мышью (не пальцем) — биндим кнопку мыши
                    if (allowMouseButtons && event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) {
                        val btn = when {
                            event.actionButton != 0 -> event.actionButton
                            event.buttonState != 0 -> event.buttonState
                            else -> MotionEvent.BUTTON_PRIMARY
                        }
                        removeWaitDialog()
                        onCaptured(btn, true, formatKeyLabel(btn, true))
                        return true
                    }
                }
                return super.dispatchTouchEvent(event)
            }
        }

        container.isFocusable = true
        container.isFocusableInTouchMode = true
        container.addView(waitBinding.root)

        waitBinding.btnWaitCancel.setOnClickListener {
            removeWaitDialog()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        waitContainer = container
        windowManager.addView(container, params)
        container.requestFocus()
    }

    private fun removeWaitDialog() {
        waitContainer?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        waitContainer = null
    }

    private fun formatKeyLabel(code: Int, isMouse: Boolean): String {
        if (isMouse) {
            return when (code) {
                MotionEvent.BUTTON_PRIMARY -> "ЛКМ"
                MotionEvent.BUTTON_SECONDARY -> "ПКМ"
                MotionEvent.BUTTON_TERTIARY -> "СКМ"
                MotionEvent.BUTTON_BACK -> "M4"
                MotionEvent.BUTTON_FORWARD -> "M5"
                else -> "Мышь"
            }
        }
        val raw = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
        return when (raw) {
            "SPACE" -> "Пробел"
            "SHIFT_LEFT", "SHIFT_RIGHT" -> "Shift"
            "CTRL_LEFT", "CTRL_RIGHT" -> "Ctrl"
            "ALT_LEFT", "ALT_RIGHT" -> "Alt"
            "TAB" -> "Tab"
            "ENTER" -> "Enter"
            "ESCAPE" -> "Esc"
            "DEL" -> "Back"
            else -> raw
        }
    }
}
