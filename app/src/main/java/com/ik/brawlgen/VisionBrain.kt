package com.ik.brawlgen

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.hypot

data class BotDecision(
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val shouldAttack: Boolean = false,
    val aimX: Float = 0f,
    val aimY: Float = 0f,
    val useSuper: Boolean = false,
    val useGadget: Boolean = false,
    val isInMenu: Boolean = false,
    val stateLabel: String = "ПОИСК"
)

object VisionBrain {

    fun analyze(frame: Bitmap): BotDecision {
        val w = frame.width
        val h = frame.height
        val centerX = w / 2f
        val centerY = h / 2f

        // 1. Проверяем, не в меню ли мы (по яркой жёлтой кнопке «Играть» внизу справа)
        val playColor = frame.getPixel((w * 0.85f).toInt(), (h * 0.88f).toInt())
        if (isPlayButtonYellow(playColor)) {
            return BotDecision(isInMenu = true, stateLabel = "МЕНЮ")
        }

        // 2. Проверяем своё здоровье (зелёная полоска чуть выше центра экрана)
        val myHpPercent = estimateMyHp(frame, w, h)

        // 3. Проверяем готовность Супера и Гаджета
        val superReady = isSuperReady(frame, w, h)
        val gadgetReady = isGadgetReady(frame, w, h)

        // 4. Ищем ближайшего врага (красные полоски HP)
        val enemy = findNearestPixel(frame, step = 12, minY = (h * 0.1f).toInt(), maxY = (h * 0.85f).toInt()) { c ->
            isEnemyRed(c)
        }

        // 5. Ищем ближайшие кусты (насыщенный тёмно-зелёный)
        val bush = findNearestPixel(frame, step = 16, minY = (h * 0.15f).toInt(), maxY = (h * 0.85f).toInt()) { c ->
            isBushGreen(c)
        }

        // ЛОГИКА ПРИНЯТИЯ РЕШЕНИЙ:

        // Если МАЛО ЗДОРОВЬЯ (меньше 40%) -> прячемся в кусты или отступаем от врага
        if (myHpPercent < 0.40f) {
            if (enemy != null) {
                val dx = centerX - enemy.first
                val dy = centerY - enemy.second
                val len = hypot(dx, dy).coerceAtLeast(1f)
                return BotDecision(
                    moveX = dx / len,
                    moveY = dy / len,
                    useGadget = gadgetReady, // при малом HP жмём гаджет на спасение/хил
                    stateLabel = "ОТСТУПЛЕНИЕ (HP ${(myHpPercent * 100).toInt()}%)"
                )
            }
            if (bush != null) {
                val dx = bush.first - centerX
                val dy = bush.second - centerY
                val len = hypot(dx, dy).coerceAtLeast(1f)
                return BotDecision(
                    moveX = dx / len,
                    moveY = dy / len,
                    stateLabel = "В КУСТЫ (HP ${(myHpPercent * 100).toInt()}%)"
                )
            }
        }

        // Если ВИДИМ ВРАГА -> сближаемся/стреляем, жмём Супер и Гаджет
        if (enemy != null) {
            val dx = enemy.first - centerX
            val dy = enemy.second - centerY
            val dist = hypot(dx, dy).coerceAtLeast(1f)
            val normX = dx / dist
            val normY = dy / dist

            return BotDecision(
                moveX = if (dist > w * 0.28f) normX else -normY, // если далеко — бежим к нему, если близко — стрейфим
                moveY = if (dist > w * 0.28f) normY else normX,
                shouldAttack = true,
                aimX = normX,
                aimY = normY,
                useSuper = superReady && dist < w * 0.42f,
                useGadget = gadgetReady && dist < w * 0.30f,
                stateLabel = "АТАКА"
            )
        }

        // Если врагов нет и HP нормальное -> идём к ближайшим кустам или вперёд к центру
        if (bush != null) {
            val dx = bush.first - centerX
            val dy = bush.second - centerY
            val len = hypot(dx, dy).coerceAtLeast(1f)
            return BotDecision(
                moveX = dx / len,
                moveY = dy / len,
                stateLabel = "ПАТРУЛЬ (КУСТЫ)"
            )
        }

        return BotDecision(moveX = 0f, moveY = -0.8f, stateLabel = "ПОИСК ВРАГА")
    }

    private fun estimateMyHp(frame: Bitmap, w: Int, h: Int): Float {
        val startX = (w * 0.43f).toInt()
        val endX = (w * 0.57f).toInt()
        val y = (h * 0.42f).toInt()
        var greenCount = 0
        var total = 0
        for (x in startX..endX step 2) {
            val c = frame.getPixel(x, y)
            if (Color.green(c) > 150 && Color.red(c) < 120) greenCount++
            total++
        }
        return if (total > 0) greenCount.toFloat() / total else 1f
    }

    private fun isSuperReady(frame: Bitmap, w: Int, h: Int): Boolean {
        val c = frame.getPixel((w * 0.77f).toInt(), (h * 0.76f).toInt())
        return Color.red(c) > 210 && Color.green(c) > 170 && Color.blue(c) < 90
    }

    private fun isGadgetReady(frame: Bitmap, w: Int, h: Int): Boolean {
        val c = frame.getPixel((w * 0.85f).toInt(), (h * 0.90f).toInt())
        return Color.green(c) > 170 && Color.red(c) < 110 && Color.blue(c) < 110
    }

    private fun isPlayButtonYellow(c: Int): Boolean {
        return Color.red(c) > 220 && Color.green(c) > 165 && Color.blue(c) < 60
    }

    private fun isEnemyRed(c: Int): Boolean {
        return Color.red(c) > 200 && Color.green(c) < 75 && Color.blue(c) < 75
    }

    private fun isBushGreen(c: Int): Boolean {
        val r = Color.red(c)
        val g = Color.green(c)
        val b = Color.blue(c)
        return g in 85..155 && r in 25..90 && b in 20..70 && g > r + 25
    }

    private fun findNearestPixel(
        frame: Bitmap,
        step: Int,
        minY: Int,
        maxY: Int,
        matcher: (Int) -> Boolean
    ): Pair<Float, Float>? {
        val cx = frame.width / 2f
        val cy = frame.height / 2f
        var bestDist = Float.MAX_VALUE
        var bestPoint: Pair<Float, Float>? = null

        for (y in minY until maxY step step) {
            for (x in step until frame.width - step step step) {
                if (matcher(frame.getPixel(x, y))) {
                    val d = hypot(x - cx, y - cy)
                    // Игнорируем слишком близкие пиксели (самого персонажа)
                    if (d > 35f && d < bestDist) {
                        bestDist = d
                        bestPoint = Pair(x.toFloat(), y.toFloat())
                    }
                }
            }
        }
        return bestPoint
    }
}
