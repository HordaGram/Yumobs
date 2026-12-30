package com.yumobs.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.yumobs.app.model.KeymapProfile
import kotlin.math.hypot

class OverlayCanvasView(context: Context) : View(context) {

    var profile: KeymapProfile = KeymapProfile("")
        set(value) {
            field = value
            invalidate()
        }

    var isEditMode: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var onEmptyTap: ((x: Float, y: Float) -> Unit)? = null
    var onProfileChanged: ((KeymapProfile) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val btnRadius = 26f * density
    private val camRadius = 32f * density
    private val deleteRadius = 11f * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55A864FF")
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFA864FF")
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }
    private val joyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#33A864FF")
        style = Paint.Style.FILL
    }
    private val camStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF3DDC84")
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val hintBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC15151E")
        style = Paint.Style.FILL
    }
    private val deleteBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFF5252")
        style = Paint.Style.FILL
    }
    private val resizeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFFB74D")
        style = Paint.Style.FILL
    }

    private enum class DragTarget {
        NONE, BUTTON, JOYSTICK_MOVE, JOYSTICK_RESIZE, CAMERA
    }

    private var dragTarget = DragTarget.NONE
    private var dragButtonIndex = -1
    private var downX = 0f
    private var downY = 0f
    private var hasMoved = false

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!isEditMode && profile.buttonsHidden) {
            return
        }

        if (isEditMode) {
            canvas.drawColor(Color.parseColor("#55000000"))
            val banner = RectF(width / 2f - 260f * density, 16f * density, width / 2f + 260f * density, 50f * density)
            canvas.drawRoundRect(banner, 14f * density, 14f * density, hintBgPaint)
            canvas.drawText(
                "Режим настройки: тап по экрану = новый бинд • тяни кружок = двигать",
                width / 2f,
                37f * density,
                textPaint
            )
        }

        val baseAlpha = if (isEditMode) 255 else 135
        fillPaint.alpha = if (isEditMode) 110 else 65
        strokePaint.alpha = baseAlpha
        joyFillPaint.alpha = if (isEditMode) 80 else 45
        camStrokePaint.alpha = baseAlpha
        textPaint.alpha = baseAlpha

        // 1. Рисуем джойстик WASD
        profile.joystick?.let { joy ->
            canvas.drawCircle(joy.centerX, joy.centerY, joy.radius, joyFillPaint)
            canvas.drawCircle(joy.centerX, joy.centerY, joy.radius, strokePaint)
            canvas.drawCircle(joy.centerX, joy.centerY, joy.radius * 0.35f, strokePaint)
            canvas.drawText("WASD", joy.centerX, joy.centerY + 5f * density, textPaint)

            if (isEditMode) {
                val delX = joy.centerX + joy.radius * 0.72f
                val delY = joy.centerY - joy.radius * 0.72f
                drawDeleteBadge(canvas, delX, delY)

                val resX = joy.centerX + joy.radius * 0.72f
                val resY = joy.centerY + joy.radius * 0.72f
                canvas.drawCircle(resX, resY, deleteRadius, resizeBgPaint)
                canvas.drawText("↔", resX, resY + 4f * density, textPaint)
            }
        }

        // 2. Рисуем область камеры
        profile.camera?.let { cam ->
            canvas.drawCircle(cam.centerX, cam.centerY, camRadius, joyFillPaint)
            canvas.drawCircle(cam.centerX, cam.centerY, camRadius, camStrokePaint)
            canvas.drawLine(cam.centerX - 12f * density, cam.centerY, cam.centerX + 12f * density, cam.centerY, camStrokePaint)
            canvas.drawLine(cam.centerX, cam.centerY - 12f * density, cam.centerX, cam.centerY + 12f * density, camStrokePaint)
            canvas.drawText("КАМЕРА", cam.centerX, cam.centerY + camRadius + 16f * density, textPaint)

            if (isEditMode) {
                drawDeleteBadge(canvas, cam.centerX + camRadius * 0.78f, cam.centerY - camRadius * 0.78f)
            }
        }

        // 3. Рисуем обычные кнопки
        for (btn in profile.buttons) {
            canvas.drawCircle(btn.x, btn.y, btnRadius, fillPaint)
            canvas.drawCircle(btn.x, btn.y, btnRadius, strokePaint)
            canvas.drawText(btn.label, btn.x, btn.y + 5f * density, textPaint)

            if (isEditMode) {
                drawDeleteBadge(canvas, btn.x + btnRadius * 0.78f, btn.y - btnRadius * 0.78f)
            }
        }
    }

    private fun drawDeleteBadge(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x, y, deleteRadius, deleteBgPaint)
        canvas.drawText("×", x, y + 4f * density, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEditMode) return false

        val x = event.x
        val y = event.y

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                hasMoved = false
                dragTarget = DragTarget.NONE
                dragButtonIndex = -1

                // Проверяем удаление кнопок
                for (i in profile.buttons.indices.reversed()) {
                    val btn = profile.buttons[i]
                    val delX = btn.x + btnRadius * 0.78f
                    val delY = btn.y - btnRadius * 0.78f
                    if (hypot(x - delX, y - delY) <= deleteRadius * 1.5f) {
                        val updated = profile.buttons.toMutableList().apply { removeAt(i) }
                        profile = profile.copy(buttons = updated)
                        onProfileChanged?.invoke(profile)
                        return true
                    }
                }

                // Проверяем удаление / ресайз джойстика
                profile.joystick?.let { joy ->
                    val delX = joy.centerX + joy.radius * 0.72f
                    val delY = joy.centerY - joy.radius * 0.72f
                    if (hypot(x - delX, y - delY) <= deleteRadius * 1.5f) {
                        profile = profile.copy(joystick = null)
                        onProfileChanged?.invoke(profile)
                        return true
                    }
                    val resX = joy.centerX + joy.radius * 0.72f
                    val resY = joy.centerY + joy.radius * 0.72f
                    if (hypot(x - resX, y - resY) <= deleteRadius * 1.7f) {
                        dragTarget = DragTarget.JOYSTICK_RESIZE
                        return true
                    }
                }

                // Проверяем удаление камеры
                profile.camera?.let { cam ->
                    val delX = cam.centerX + camRadius * 0.78f
                    val delY = cam.centerY - camRadius * 0.78f
                    if (hypot(x - delX, y - delY) <= deleteRadius * 1.5f) {
                        profile = profile.copy(camera = null)
                        onProfileChanged?.invoke(profile)
                        return true
                    }
                }

                // Проверяем захват кнопки для перетаскивания
                for (i in profile.buttons.indices.reversed()) {
                    val btn = profile.buttons[i]
                    if (hypot(x - btn.x, y - btn.y) <= btnRadius * 1.2f) {
                        dragTarget = DragTarget.BUTTON
                        dragButtonIndex = i
                        return true
                    }
                }

                // Захват камеры
                profile.camera?.let { cam ->
                    if (hypot(x - cam.centerX, y - cam.centerY) <= camRadius * 1.2f) {
                        dragTarget = DragTarget.CAMERA
                        return true
                    }
                }

                // Захват джойстика
                profile.joystick?.let { joy ->
                    if (hypot(x - joy.centerX, y - joy.centerY) <= joy.radius) {
                        dragTarget = DragTarget.JOYSTICK_MOVE
                        return true
                    }
                }

                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (hypot(x - downX, y - downY) > touchSlop) {
                    hasMoved = true
                }
                when (dragTarget) {
                    DragTarget.BUTTON -> {
                        if (dragButtonIndex in profile.buttons.indices) {
                            val updated = profile.buttons.toMutableList()
                            updated[dragButtonIndex] = updated[dragButtonIndex].copy(x = x, y = y)
                            profile = profile.copy(buttons = updated)
                        }
                    }
                    DragTarget.JOYSTICK_MOVE -> {
                        profile.joystick?.let { joy ->
                            profile = profile.copy(joystick = joy.copy(centerX = x, centerY = y))
                        }
                    }
                    DragTarget.JOYSTICK_RESIZE -> {
                        profile.joystick?.let { joy ->
                            val newRadius = hypot(x - joy.centerX, y - joy.centerY)
                                .coerceIn(45f * density, 180f * density)
                            profile = profile.copy(joystick = joy.copy(radius = newRadius))
                        }
                    }
                    DragTarget.CAMERA -> {
                        profile.camera?.let { cam ->
                            profile = profile.copy(camera = cam.copy(centerX = x, centerY = y))
                        }
                    }
                    DragTarget.NONE -> {}
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (dragTarget != DragTarget.NONE) {
                    onProfileChanged?.invoke(profile)
                } else if (!hasMoved) {
                    onEmptyTap?.invoke(x, y)
                }
                dragTarget = DragTarget.NONE
                dragButtonIndex = -1
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
