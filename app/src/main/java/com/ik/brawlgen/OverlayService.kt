package com.ik.brawlgen

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class OverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var container: LinearLayout? = null
    private var statusText: TextView? = null
    private var toggleBtn: Button? = null
    private var isRunning = false
    private val handler = Handler(Looper.getMainLooper())

    private val aiLoop = object : Runnable {
        override fun run() {
            if (!isRunning) return

            val bot = BrawlBotService.instance
            val frame = ScreenCaptureService.latestFrame
            val err = ScreenCaptureService.lastError

            when {
                bot == null -> {
                    statusText?.text = "НЕТ СЕРВИСА"
                    statusText?.setTextColor(Color.YELLOW)
                }
                err != null -> {
                    statusText?.text = err
                    statusText?.setTextColor(Color.RED)
                }
                !ScreenCaptureService.isCapturing -> {
                    statusText?.text = "ЗАХВАТ НЕ ЗАПУЩЕН"
                    statusText?.setTextColor(Color.YELLOW)
                }
                frame == null || frame.isRecycled -> {
                    statusText?.text = "ЖДУ КАДР..."
                    statusText?.setTextColor(Color.CYAN)
                }
                else -> {
                    try {
                        val decision = VisionBrain.analyze(frame)
                        statusText?.text = decision.stateLabel
                        statusText?.setTextColor(Color.GREEN)

                        val w = frame.width * 2f
                        val h = frame.height * 2f

                        if (decision.isInMenu) {
                            // Нажимаем кнопку «Играть» / «Играть снова»
                            bot.tap(w * 0.85f, h * 0.88f)
                        } else {
                            // 1. Движение джойстиком
                            if (decision.moveX != 0f || decision.moveY != 0f) {
                                bot.moveJoystick(w * 0.16f, h * 0.78f, decision.moveX, decision.moveY)
                            }
                            // 2. Прицельная атака
                            if (decision.shouldAttack) {
                                bot.aimAndShoot(w * 0.84f, h * 0.78f, decision.aimX, decision.aimY)
                            }
                            // 3. Супер
                            if (decision.useSuper) {
                                bot.tap(w * 0.77f, h * 0.76f)
                            }
                            // 4. Гаджет
                            if (decision.useGadget) {
                                bot.tap(w * 0.85f, h * 0.90f)
                            }
                        }
                    } catch (e: Exception) {
                        statusText?.text = "AI ERR: ${e.javaClass.simpleName}"
                        statusText?.setTextColor(Color.RED)
                    }
                }
            }

            handler.postDelayed(this, 260L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#CC121212"))
            setPadding(16, 12, 16, 12)
        }

        statusText = TextView(this).apply {
            text = "IKBrawlGen READY"
            setTextColor(Color.GREEN)
            textSize = 11f
            setPadding(0, 0, 0, 6)
        }

        toggleBtn = Button(this).apply {
            text = "START"
            setBackgroundColor(Color.parseColor("#DD1E88E5"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                isRunning = !isRunning
                if (isRunning) {
                    text = "STOP"
                    setBackgroundColor(Color.parseColor("#DDE53935"))
                    handler.post(aiLoop)
                } else {
                    text = "START"
                    setBackgroundColor(Color.parseColor("#DD1E88E5"))
                    statusText?.text = "ПАУЗА"
                    statusText?.setTextColor(Color.LTGRAY)
                    handler.removeCallbacks(aiLoop)
                }
            }
        }

        container?.addView(statusText)
        container?.addView(toggleBtn)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 140
        }

        // Перетаскивание окна за верхнюю часть (текст статуса)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        statusText?.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 4 || abs(dy) > 4) {
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager?.updateViewLayout(container, params)
                    }
                    true
                }
                else -> false
            }
        }

        windowManager?.addView(container, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacks(aiLoop)
        container?.let { windowManager?.removeView(it) }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
