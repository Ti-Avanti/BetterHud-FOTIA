package kr.toxicity.hud.hud

import kr.toxicity.hud.api.component.PixelComponent
import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.update.UpdateEvent
import kr.toxicity.hud.image.LoadedImage
import kr.toxicity.hud.layout.BackgroundLayout
import kr.toxicity.hud.layout.TextLayout
import kr.toxicity.hud.location.GuiLocation
import kr.toxicity.hud.location.PixelLocation
import kr.toxicity.hud.manager.EncodeManager
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.pack.optimization.PackOptimization
import kr.toxicity.hud.pack.optimization.SharedTextRendering
import kr.toxicity.hud.renderer.TextRenderer
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.text.BackgroundKey
import kr.toxicity.hud.text.HudTextData
import kr.toxicity.hud.util.*
import net.kyori.adventure.text.Component
import kotlin.math.roundToInt

class HudTextParser(
    globalIndex: Int,
    parent: HudImpl,
    resource: GlobalResource,
    private val text: TextLayout,
    gui: GuiLocation,
    pixel: PixelLocation
) : HudSubParser {

    private val renderer = run {
        val loc = text.location + pixel
        val render = text.renderScale + pixel
        val shader = HudShader(
            gui,
            render,
            text.layer,
            text.outline,
            loc.opacity,
            text.property
        )
        val scaledImageMap = text.imageCharMap.intEntries.associate { (k, v) ->
            k to v * text.scale * text.emoji.scale
        }
        val index2 = ++parent.textIndex
        val keys = (0..<text.line).map { lineIndex ->
            val yAxis = (loc.y + lineIndex * text.lineWidth).coerceAtLeast(-HUD_ADD_HEIGHT).coerceAtMost(HUD_ADD_HEIGHT)
            val identifier = text.identifier(shader, yAxis)
            PackOptimization.track(identifier, text)
            text(identifier) {
                val array = text.startJson()
                val shared = SharedTextRendering.register(text, shader, yAxis, loc.x)
                val sharedFont = if (shared != null) SharedTextRendering.font(text, resource.font, scaledImageMap) else null
                if (shared == null) text.source.array.forEach {
                    createAscent(shader, yAxis - it.ascent(text.scale)) { y ->
                        array += jsonObjectOf(
                            "type" to "bitmap",
                            "file" to "$NAME_SPACE_ENCODED:${it.file}",
                            "ascent" to y,
                            "height" to (it.height * text.scale).roundToInt(),
                            "chars" to it.chars
                        )
                    }
                }
                var textIndex = TEXT_IMAGE_START_CODEPOINT + scaledImageMap.size
                val textEncoded = "hud_${parent.name}_text_${globalIndex}_${index2 + 1}_${lineIndex + 1}".encodeKey(EncodeManager.EncodeNamespace.FONT)
                val key = createAdventureKey(textEncoded)
                if (shared == null) scaledImageMap.forEach { (k, v) ->
                    createAscent(shader, loc.y + v.location.y + lineIndex * text.lineWidth + v.ascent) { y ->
                        array += jsonObjectOf(
                            "type" to "bitmap",
                            "file" to v.fileName,
                            "ascent" to y,
                            "height" to v.normalizedHeight,
                            "chars" to jsonArrayOf(k.parseChar())
                        )
                    }
                }
                PackGenerator.addTask(resource.font + "$textEncoded.json") {
                    jsonObjectOf("providers" to PackOptimization.providers(identifier, array)).toByteArray()
                }
                BackgroundKey(
                    key,
                    //TODO replace it to proper background in the future.
                    text.background.source?.let {
                        fun getString(image: LoadedImage, file: String): WidthComponent {
                            val result = (++textIndex).parseChar()
                            val height = (image.image.height.toDouble() * text.background.scale).roundToInt()
                            val div = height.toDouble() / image.image.height
                            createAscent(shader.toBackground(it.location.opacity), loc.y + it.location.y + lineIndex * text.lineWidth) { y ->
                                array += jsonObjectOf(
                                    "type" to "bitmap",
                                    "file" to "$NAME_SPACE_ENCODED:$file.png",
                                    "ascent" to y,
                                    "height" to height,
                                    "chars" to jsonArrayOf(result)
                                )
                            }
                            return WidthComponent(Component.text()
                                .content(result)
                                .append(NEGATIVE_ONE_SPACE_COMPONENT.finalizeFont().component), (image.image.width.toDouble() * div).roundToInt())
                        }
                        BackgroundLayout(
                            it.location.x,
                            getString(it.left, "background_${it.id}_left".encodeKey(EncodeManager.EncodeNamespace.TEXTURES)),
                            getString(it.right, "background_${it.id}_right".encodeKey(EncodeManager.EncodeNamespace.TEXTURES)),
                            getString(it.body, "background_${it.id}_body".encodeKey(EncodeManager.EncodeNamespace.TEXTURES))
                        )
                    },
                    shared,
                    sharedFont ?: key
                )
            }
        }
        TextRenderer(
            text,
            HudTextData(
                keys,
                text.source.glyphWidths.widths(text.scale, scaledImageMap.entries.associate { (k, v) ->
                    k to v.normalizedWidth
                }),
                scaledImageMap.map {
                    it.value.name to it.key
                }.toMap(),
                text.splitWidth,
            ),
            loc.x
        )
    }.render(UpdateEvent.EMPTY)

    override fun render(player: HudPlayer): (Long) -> PixelComponent = renderer(player)
}
