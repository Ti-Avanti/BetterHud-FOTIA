package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.util.NAME_SPACE_ENCODED
import kr.toxicity.hud.util.SPACE_KEY
import kr.toxicity.hud.pack.optimization.SharedTextRendering
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration

/** 显式阴影颜色携带 31 位状态；原始颜色用精确调色板恢复，不量化 RGB。 */
object SmoothComponentCodec {
    const val MARKER = 2048
    val key: Key get() = Key.key(NAME_SPACE_ENCODED, "smooth_animation")

    fun shadow(payload: Int): ShadowColor = ShadowColor.shadowColor(
        ((1 + (payload ushr 24)) shl 24) or (payload and 0xFFFFFF)
    )

    fun encode(value: WidthComponent, frame: SmoothMotionState.Frame, ownedFonts: Set<Key>): WidthComponent? {
        var supported = true
        fun transform(node: Component, inheritedColor: TextColor?, inheritedFont: Key?): Component {
            if (node.font() == key) return node
            if (listOf(TextDecoration.OBFUSCATED, TextDecoration.UNDERLINED, TextDecoration.STRIKETHROUGH)
                    .any { node.decoration(it) == TextDecoration.State.TRUE }) supported = false
            val color = node.color() ?: inheritedColor
            val font = node.font() ?: inheritedFont
            var result = node
            if (node !is TextComponent) supported = false
            else if (node.content().isNotEmpty() && font != SPACE_KEY && font != key
                && !SharedTextRendering.isOffsetFont(font)) {
                val index = SmoothAnimationSettings.colorIndex(color?.value() ?: 0xFFFFFF)
                if (index == null || font !in ownedFonts) supported = false
                else result = result.shadowColor(shadow(frame.payload or index))
            }
            return result.children(node.children().map { transform(it, color, font) })
        }
        val result = transform(value.component.build(), null, SPACE_KEY)
        return if (supported) wrap(WidthComponent(Component.text().append(result), value.width)) else null
    }

    fun wrap(value: WidthComponent): WidthComponent {
        fun marker(char: Char) = Component.text(char.toString()).font(key)
            .decoration(TextDecoration.BOLD, false).decoration(TextDecoration.ITALIC, false)
        return WidthComponent(Component.text().append(marker('\uE000')).append(value.component)
            .append(marker('\uE001')), value.width)
    }
}
