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
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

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

            if (bot != null && frame != null) {
                val decision = VisionBrain.analyze(frame)
                statusText?.text = decision.stateLabel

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
            } else {
                statusText?.text = if (frame == null) "НЕТ КАДРА" else "НЕТ СЕРВИСА"
            }

            handler.postDelayed(this, 260L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#AA121212"))
            setPadding(16, 12, 16, 12)
        }

        statusText = TextView(this).apply {
            text = "IKBrawlGen READY"
            setTextColor(Color.GREEN)
            textSize = 11f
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
