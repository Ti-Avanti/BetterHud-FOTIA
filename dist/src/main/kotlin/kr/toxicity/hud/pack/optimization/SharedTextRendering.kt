package kr.toxicity.hud.pack.optimization

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.layout.TextLayout
import kr.toxicity.hud.manager.EncodeManager
import kr.toxicity.hud.manager.ShaderManagerImpl
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.text.ImageTextScale
import kr.toxicity.hud.util.*
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.format.Style
import java.security.MessageDigest
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** 字形页只携带公共基线；每段文本用净宽度为零的 space 字符传送渲染位置。 */
object SharedTextRendering {
    const val STRIDE = 8192
    private const val LIMIT = 512
    private val markerBase = (1 shl HUD_MAX_BIT shl HUD_DEFAULT_BIT) + HUD_ADD_HEIGHT
    private data class Placement(val shader: HudShader, val y: Int) : Comparable<Placement> {
        override fun compareTo(other: Placement) = shader.compareTo(other.shader).takeIf { it != 0 } ?: y.compareTo(other.y)
    }
    private val placements = TreeMap<Placement, Offset>()
    private var enabled = false
    private var offsetsName = ""
    fun isOffsetFont(key: Key?) = offsetsName.isNotEmpty() && key == createAdventureKey(offsetsName)

    class Offset internal constructor() {
        @Volatile internal var index = 0
        internal var shaderId = 0
        @Volatile internal var offsetsKey: Key? = null
        fun wrap(value: WidthComponent, ownedFonts: Set<Key>): WidthComponent {
            check(index in 1..LIMIT) { "Shared font offsets are not compiled" }
            val key = checkNotNull(offsetsKey)
            fun marker(codepoint: Int) = Component.text(codepoint.parseChar()).font(key)
                .decoration(TextDecoration.BOLD, false).decoration(TextDecoration.ITALIC, false)
            fun wrapComponent(component: Component, inherited: Key?): TextComponent {
                val effective = component.font() ?: inherited
                val self = component.children(emptyList()).style(Style.empty())
                val root = Component.text().style(component.style())
                if (self !is TextComponent || self.content().isNotEmpty()) {
                    if (effective in ownedFonts) root.append(marker(0xE000 + index * 2)).append(self)
                        .append(marker(0xE001 + index * 2)) else root.append(self)
                }
                component.children().forEach { root.append(wrapComponent(it, effective)) }
                return root.build()
            }
            return WidthComponent(wrapComponent(value.component.build(), null).toBuilder(), value.width)
        }
    }

    @Synchronized fun reset(useSharedFonts: Boolean) {
        placements.clear()
        enabled = useSharedFonts
        offsetsName = ""
        if (enabled) {
            DATA_FOLDER.resolve("shaders").walkTopDown().filter { it.isFile && it.name == "text.vsh" }.forEach {
                require(it.readLines(Charsets.UTF_8).count { line -> line.trim() == "int id = bit - (1 << MAX_BIT);" } == 1) {
                    "Custom shader ${it.name} has no compatible HUD decode point; set optimization.yml share-unicode-glyphs: false"
                }
            }
        }
    }

    @Synchronized fun register(layout: TextLayout, shader: HudShader, y: Int, x: Int): Offset? {
        // 保留超宽文字/极端偏移的原渲染方式，避免水平地址越界。
        if (!enabled || layout.source.textScale == null || abs(x) > 1024
            || (layout.splitWidth != Int.MAX_VALUE && layout.splitWidth > 2048)) return null
        val placement = Placement(shader, y)
        placements[placement]?.let { return it }
        require(placements.size < LIMIT) { "Too many shared Unicode placements; disable optimization.yml share-unicode-glyphs for this layout set" }
        return Offset().also { offset ->
            placements[placement] = offset
            ShaderManagerImpl.addHudShader(shader) { offset.shaderId = it }
        }
    }

    fun font(layout: TextLayout, directory: List<String>, images: Map<Int, ImageTextScale>): Key {
        val providers = layout.startJson()
        layout.source.array.forEach {
            providers.add(jsonObjectOf("type" to "bitmap", "file" to "$NAME_SPACE_ENCODED:${it.file}",
                "ascent" to -(markerBase - it.ascent(layout.scale)),
                "height" to (it.height * layout.scale).roundToInt(), "chars" to it.chars))
        }
        images.forEach { (codepoint, image) ->
            providers.add(jsonObjectOf("type" to "bitmap", "file" to image.fileName,
                "ascent" to -(markerBase + image.location.y + image.ascent),
                "height" to image.normalizedHeight, "chars" to jsonArrayOf(codepoint.parseChar())))
        }
        val bytes = jsonObjectOf("providers" to providers).toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).take(12).joinToString("") { "%02x".format(it) }
        val name = "shared_text_$hash".encodeKey(EncodeManager.EncodeNamespace.FONT)
        PackGenerator.addTask(directory + "$name.json") { bytes }
        return createAdventureKey(name)
    }

    @Synchronized fun compile(resource: GlobalResource) {
        if (placements.isEmpty()) return
        offsetsName = "shared_offsets".encodeKey(EncodeManager.EncodeNamespace.FONT)
        val advances = buildJsonObject {
            placements.values.forEachIndexed { i, offset ->
                offset.index = i + 1
                offset.offsetsKey = createAdventureKey(offsetsName)
                check(offset.shaderId > 0)
                addProperty((0xE000 + offset.index * 2).parseChar(), offset.index * STRIDE)
                addProperty((0xE001 + offset.index * 2).parseChar(), -offset.index * STRIDE)
            }
        }
        PackGenerator.addTask(resource.font + "$offsetsName.json") {
            jsonObjectOf("providers" to jsonArrayOf(jsonObjectOf("type" to "space", "advances" to advances))).toByteArray()
        }
    }

    @Synchronized fun shaderLines(): List<String> {
        if (placements.isEmpty()) return emptyList()
        return buildList {
            add("int sharedTextOffset = int(floor((pos.x - 0.5 * ui.x + 4096.0) / 8192.0));")
            add("switch (sharedTextOffset) {")
            placements.forEach { (placement, offset) ->
                add("case ${offset.index}: pos.x -= ${offset.index * STRIDE}.0; if (id == 0) { id = ${offset.shaderId}; pos.y += ${placement.y}.0; } break;")
            }
            add("}")
        }
    }
}
