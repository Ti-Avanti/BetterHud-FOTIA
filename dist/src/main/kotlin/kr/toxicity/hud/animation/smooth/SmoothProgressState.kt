package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import kotlin.math.roundToInt

/** 以更新间隔为窗口插值真实 listener 数值，不外推冷却完成时间。 */
class SmoothProgressState(private val duration: Int) {
    private var previous = 0.0
    private var target = -1
    private var start = 0L
    private var lastTime = Long.MIN_VALUE

    fun render(full: PixelComponent, progress: Double, now: Long): PixelComponent? {
        if (!progress.isFinite() || progress !in 0.0..1.0) return null
        val value = (progress * 2047).roundToInt()
        val presentation = now + SmoothAnimationSettings.delayTicks
        if (target < 0 || now < lastTime || now - lastTime > 40) {
            previous = value.toDouble()
            target = value
            start = presentation
        } else if (target != value) {
            previous += (target - previous) * ((presentation - start).toDouble() / duration).coerceIn(0.0, 1.0)
            target = value
            start = presentation
        }
        lastTime = now
        val stamp = if (now - start >= duration + 5) 400 else Math.floorMod(start, 400)
        val payload = previous.roundToInt() or (target shl 11) or (stamp shl 22)
        val body = full.component.copy().component.shadowColor(SmoothComponentCodec.shadow(payload))
        fun marker(char: Char) = Component.text(char.toString()).font(SmoothComponentCodec.key)
            .decoration(TextDecoration.BOLD, false).decoration(TextDecoration.ITALIC, false)
        // 外层整行 +2048，进度组件 -4096，最终以 -2048 标识独立的进度参数。
        return PixelComponent(WidthComponent(Component.text().font(SmoothComponentCodec.key)
            .append(marker('\uE002')).append(body).append(marker('\uE003')), full.component.width), full.pixel)
    }
}
