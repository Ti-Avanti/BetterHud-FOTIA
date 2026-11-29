package kr.toxicity.hud.animation.smooth

import kotlin.math.roundToInt

/** 每个弹窗实例一份状态，所有图片和文字使用同一时钟。仅由 HUD 更新线程推进。 */
class SmoothMotionState {
    data class Frame(val entry: Int, val move: Int, val previous: Int, val now: Long, val entryAge: Long) {
        val payload: Int get() = (entry shl 7) or (move shl 15) or (previous shl 23)
    }

    private var start = Long.MIN_VALUE
    private var moveStart = Long.MIN_VALUE
    private var lastTime = Long.MIN_VALUE
    private var target = -1
    private var previous = 0.0
    var frame: Frame? = null
        private set

    fun update(now: Long, index: Int, popupTick: Long, duration: Int, positions: Int) {
        if (now < 0 || index !in 0..255) {
            frame = null
            return
        }
        if (start == Long.MIN_VALUE || now < lastTime || now - lastTime > 40) {
            start = now - popupTick.coerceAtMost(240) + SmoothAnimationSettings.delayTicks
            target = index
            previous = index.toDouble()
            moveStart = Long.MIN_VALUE
        } else if (target != index) {
            val age = now + SmoothAnimationSettings.delayTicks - moveStart
            val progress = if (moveStart == Long.MIN_VALUE) 1.0
                else (age.toDouble() / SmoothAnimationSettings.positionTicks).coerceIn(0.0, 1.0)
            previous += (target - previous) * progress
            target = index
            moveStart = now + SmoothAnimationSettings.delayTicks
        }
        lastTime = now
        val age = now - start
        frame = Frame(
            if (age > duration + 5) 240 else Math.floorMod(start, 240),
            if (moveStart == Long.MIN_VALUE || now - moveStart > SmoothAnimationSettings.positionTicks + 5) 240
            else Math.floorMod(moveStart, 240),
            if (SmoothAnimationSettings.positionTicks == 1) previous.roundToInt().coerceIn(0, 255)
            else (previous * 255 / (positions - 1).coerceAtLeast(1)).roundToInt().coerceIn(0, 255), now, age
        )
    }
}
