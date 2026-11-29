package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.component.WidthComponent
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.format.TextColor
import kotlin.test.*

class SharedTextRenderingTest {
    private val own = Key.key("hud", "shared")
    private val external = Key.key("other", "icons")
    private val offsets = Key.key("hud", "offsets")
    private fun carrier(index: Int) = SharedTextRendering.Offset().apply { this.index = index; offsetsKey = offsets }
    private fun texts(root: Component): List<TextComponent> = buildList {
        if (root is TextComponent && root.content().isNotEmpty()) add(root)
        root.children().forEach { addAll(texts(it)) }
    }
    private fun color(root: Component, text: String, inherited: TextColor? = null): TextColor? {
        val effective = root.color() ?: inherited
        if (root is TextComponent && root.content() == text) return effective
        return root.children().firstNotNullOfOrNull { color(it, text, effective) }
    }
    private fun font(root: Component, text: String, inherited: Key? = null): Key? {
        val effective = root.font() ?: inherited
        if (root is TextComponent && root.content() == text) return effective
        return root.children().firstNotNullOfOrNull { font(it, text, effective) }
    }

    @Test fun mixedFontsKeepExternalIconsUnshiftedAndPreserveWidth() {
        val source = Component.text().font(own).append(Component.text("中文", NamedTextColor.GOLD))
            .append(Component.text("ICON").font(external)).append(Component.text("日本語"))
        val result = carrier(3).wrap(WidthComponent(source, 97), setOf(own))
        val parts = texts(result.component.build())
        assertEquals(97, result.width)
        assertEquals(listOf("\uE006", "中文", "\uE007", "ICON", "\uE006", "日本語", "\uE007"), parts.map { it.content() })
        assertEquals(external, font(result.component.build(), "ICON"))
        assertEquals(NamedTextColor.GOLD, color(result.component.build(), "中文"))
    }

    @Test fun addressSpacesCannotInheritBoldOrItalicAdvance() {
        val source = Component.text().font(own).decorate(TextDecoration.BOLD, TextDecoration.ITALIC).content("A한😀")
        val result = carrier(1).wrap(WidthComponent(source, 41), setOf(own))
        val markers = texts(result.component.build()).filter { it.font() == offsets }
        assertEquals(2, markers.size)
        markers.forEach {
            assertEquals(TextDecoration.State.FALSE, it.decoration(TextDecoration.BOLD))
            assertEquals(TextDecoration.State.FALSE, it.decoration(TextDecoration.ITALIC))
        }
        assertEquals("A한😀", texts(result.component.build()).single { it.font() != offsets }.content())
    }

    @Test fun lateColorOverridesStillReachOwnedText() {
        val value = WidthComponent(Component.text().font(own).color(NamedTextColor.GOLD).content("颜色"), 20)
        val result = carrier(1).wrap(value, setOf(own))
        result.component.color(NamedTextColor.RED)
        assertEquals(NamedTextColor.RED, color(result.component.build(), "颜色"))
    }
}
