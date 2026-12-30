package com.ik.brawlgen

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class BrawlBotService : AccessibilityService() {

    companion object {
        var instance: BrawlBotService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        instance = null
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    fun tap(x: Float, y: Float, durationMs: Long = 50L) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun moveJoystick(
        centerX: Float,
        centerY: Float,
        dirX: Float, // от -1f до 1f
        dirY: Float, // от -1f до 1f
        radius: Float = 140f,
        durationMs: Long = 280L
    ) {
        val path = Path().apply {
            moveTo(centerX, centerY)
            lineTo(centerX + dirX * radius, centerY + dirY * radius)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun aimAndShoot(
        atkX: Float,
        atkY: Float,
        dirX: Float,
        dirY: Float,
        radius: Float = 110f,
        durationMs: Long = 90L
    ) {
        val path = Path().apply {
            moveTo(atkX, atkY)
            lineTo(atkX + dirX * radius, atkY + dirY * radius)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
