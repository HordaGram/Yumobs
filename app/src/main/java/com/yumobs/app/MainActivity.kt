package com.yumobs.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.InputDevice
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.yumobs.app.databinding.ActivityMainBinding
import com.yumobs.app.databinding.DialogAppPickerBinding
import com.yumobs.app.model.AppLog
import com.yumobs.app.model.ProfileStorage
import com.yumobs.app.model.SavedGame
import com.yumobs.app.service.OverlayService
import com.yumobs.app.ui.AddedGamesAdapter
import com.yumobs.app.ui.AppPickerAdapter
import com.yumobs.app.ui.PickerAppInfo
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), InputManager.InputDeviceListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var gamesAdapter: AddedGamesAdapter
    private lateinit var inputManager: InputManager
    private val savedGames = mutableListOf<SavedGame>()
    private val executor = Executors.newSingleThreadExecutor()

    companion object {
        private const val SHIZUKU_PERMISSION_CODE = 1001
        private const val NOTIFICATION_PERMISSION_CODE = 1002
        private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        AppLog.log("Shizuku Binder получен! Версия API: ${Shizuku.getVersion()}")
        runOnUiThread { updateStatuses() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        AppLog.log("Shizuku Binder отключён")
        runOnUiThread { updateStatuses() }
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_PERMISSION_CODE) {
            val granted = grantResult == PackageManager.PERMISSION_GRANTED
            AppLog.log(if (granted) "Разрешение Shizuku выдано" else "Разрешение Shizuku отклонено")
            runOnUiThread { updateStatuses() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AppLog.log("Запуск yumobs на Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")

        inputManager = getSystemService(Context.INPUT_SERVICE) as InputManager
        inputManager.registerInputDeviceListener(this, null)

        // Sticky-слушатель ловит Shizuku даже если он ответил до загрузки экрана
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        logShizukuDiagnostics()
        setupGamesGrid()
        setupClicks()
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        updateStatuses()
        updateOtgStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        inputManager.unregisterInputDeviceListener(this)
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        executor.shutdown()
    }

    private fun logShizukuDiagnostics() {
        val shizukuInstalled = try {
            packageManager.getPackageInfo(SHIZUKU_PKG, 0)
            true
        } catch (_: Exception) {
            false
        }
        AppLog.log("Shizuku установлен: $shizukuInstalled, pingBinder: ${Shizuku.pingBinder()}")
    }

    private fun setupGamesGrid() {
        savedGames.clear()
        savedGames.addAll(ProfileStorage.getSavedGames(this))

        gamesAdapter = AddedGamesAdapter(
            pm = packageManager,
            onGameClick = { game -> launchGame(game) },
            onGameRemove = { game ->
                savedGames.removeAll { it.packageName == game.packageName }
                ProfileStorage.saveGames(this, savedGames)
                gamesAdapter.submitList(savedGames)
                AppLog.log("Удалена игра: ${game.name}")
            },
            onAddClick = { openAppPickerDialog() }
        )

        binding.rvGames.layoutManager = GridLayoutManager(this, 4)
        binding.rvGames.adapter = gamesAdapter
        gamesAdapter.submitList(savedGames)
    }

    private fun setupClicks() {
        binding.cardShizuku.setOnClickListener {
            logShizukuDiagnostics()
            if (!Shizuku.pingBinder()) {
                val launchShizuku = packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)
                MaterialAlertDialogBuilder(this)
                    .setTitle("Shizuku не отвечает")
                    .setMessage(
                        "Если Shizuku у тебя уже запущен по Wi-Fi отладке:\n" +
                        "1. Открой Shizuku → «Авторизованные приложения».\n" +
                        "2. Полностью закрой yumobs из списка недавних окон и открой снова (на Xiaomi это нужно после старта Shizuku)."
                    )
                    .setPositiveButton("Открыть Shizuku") { _, _ ->
                        if (launchShizuku != null) startActivity(launchShizuku)
                        else Toast.makeText(this, "Shizuku не найден", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Закрыть", null)
                    .show()
                return@setOnClickListener
            }

            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_CODE)
            } else {
                Toast.makeText(this, "Shizuku уже подключён и готов!", Toast.LENGTH_SHORT).show()
            }
        }

        binding.cardOverlay.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Разрешение поверх окон уже выдано!", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnLogs.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("Консоль логов yumobs")
                .setMessage(AppLog.getText())
                .setPositiveButton("Закрыть", null)
                .setNeutralButton("Очистить") { _, _ -> AppLog.clear() }
                .show()
        }
    }

    private fun updateStatuses() {
        if (!Shizuku.pingBinder()) {
            binding.tvShizukuStatus.text = "Не запущен (нажми)"
            binding.tvShizukuStatus.setTextColor(ContextCompat.getColor(this, R.color.status_err))
        } else if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            binding.tvShizukuStatus.text = "Нужно разрешение (нажми)"
            binding.tvShizukuStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
        } else {
            binding.tvShizukuStatus.text = "Подключён и готов"
            binding.tvShizukuStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        }

        if (Settings.canDrawOverlays(this)) {
            binding.tvOverlayStatus.text = "Разрешено"
            binding.tvOverlayStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        } else {
            binding.tvOverlayStatus.text = "Нужно разрешение (нажми)"
            binding.tvOverlayStatus.setTextColor(ContextCompat.getColor(this, R.color.status_warn))
        }
    }

    private fun updateOtgStatus() {
        var hasMouse = false
        var hasKeyboard = false

        for (id in inputManager.inputDeviceIds) {
            val dev = inputManager.getInputDevice(id) ?: continue
            if (dev.isVirtual) continue
            if ((dev.sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) {
                hasMouse = true
            }
            if (dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
                hasKeyboard = true
            }
        }

        val text = when {
            hasMouse && hasKeyboard -> "Мышь + Клавиатура"
            hasMouse -> "Только Мышь"
            hasKeyboard -> "Только Клавиатура"
            else -> "Не обнаружено"
        }

        val colorRes = if (hasMouse || hasKeyboard) R.color.status_ok else R.color.text_secondary
        binding.tvOtgStatus.text = text
        binding.tvOtgStatus.setTextColor(ContextCompat.getColor(this, colorRes))
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        updateOtgStatus()
        AppLog.log("Подключено OTG устройство (id=$deviceId)")
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        updateOtgStatus()
        AppLog.log("Отключено OTG устройство (id=$deviceId)")
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        updateOtgStatus()
    }

    private fun openAppPickerDialog() {
        val dialogBinding = DialogAppPickerBinding.inflate(layoutInflater)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Выбрать игру")
            .setView(dialogBinding.root)
            .setNegativeButton("Закрыть", null)
            .create()

        val autoCloseAdapter = AppPickerAdapter { selected ->
            if (savedGames.none { it.packageName == selected.packageName }) {
                savedGames.add(SavedGame(selected.packageName, selected.name))
                ProfileStorage.saveGames(this, savedGames)
                gamesAdapter.submitList(savedGames)
                AppLog.log("Добавлена игра: ${selected.name}")
            } else {
                Toast.makeText(this, "Эта игра уже добавлена", Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        }

        dialogBinding.rvPickerApps.layoutManager = LinearLayoutManager(this)
        dialogBinding.rvPickerApps.adapter = autoCloseAdapter

        dialogBinding.etSearchApp.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                autoCloseAdapter.filter(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.show()

        executor.execute {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(mainIntent, 0)
            }

            val list = apps
                .mapNotNull { info ->
                    val pkg = info.activityInfo.packageName
                    if (pkg == packageName) return@mapNotNull null
                    PickerAppInfo(
                        name = info.loadLabel(packageManager).toString(),
                        packageName = pkg,
                        icon = info.loadIcon(packageManager)
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.name.lowercase() }

            runOnUiThread {
                autoCloseAdapter.submitApps(list)
            }
        }
    }

    private fun launchGame(game: SavedGame) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Сначала выдай разрешение «Капсула поверх игр»!", Toast.LENGTH_LONG).show()
            binding.cardOverlay.performClick()
            return
        }

        val intent = packageManager.getLaunchIntentForPackage(game.packageName)
        if (intent == null) {
            Toast.makeText(this, "Игра не найдена на устройстве", Toast.LENGTH_SHORT).show()
            return
        }

        // Запускаем плавающую капсулу для этой игры
        val overlayIntent = Intent(this, OverlayService::class.java).apply {
            putExtra(OverlayService.EXTRA_PACKAGE_NAME, game.packageName)
            putExtra(OverlayService.EXTRA_GAME_NAME, game.name)
        }
        ContextCompat.startForegroundService(this, overlayIntent)

        AppLog.log("Запуск игры с капсулой: ${game.name}")
        startActivity(intent)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_PERMISSION_CODE
                )
            }
        }
    }
}
