package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import java.util.BitSet
import kotlin.test.*

class GlyphOptimizationTest {
    private fun chars(value: String) = BitSet().apply { value.codePoints().forEach { set(it) } }
    private val sample = """[{"type":"bitmap","file":"betterhud:text_font1_1.png","ascent":-100,"height":8,"chars":["A中한😀"]},{"type":"bitmap","file":"betterhud:image_icon.png","chars":["\ue001"],"ascent":3,"height":8}]"""

    @Test fun lateLanguageUsersContributeToTheSameFont() {
        val usage = FontUsage()
        usage.include(chars("A中"))
        usage.include(chars("한😀"))
        assertEquals(JsonParser.parseString(sample), usage.providers(JsonParser.parseString(sample).asJsonArray))
    }

    @Test fun unknownDynamicContentKeepsTheOriginalFontEvenAfterStaticUsers() {
        val usage = FontUsage()
        usage.include(chars("中"))
        usage.include(null)
        assertEquals(JsonParser.parseString(sample), usage.providers(JsonParser.parseString(sample).asJsonArray))
    }

    @Test fun maskingPreservesCellCoordinatesAndSupplementaryCharacters() {
        val usage = FontUsage()
        usage.include(chars("中😀"))
        val original = JsonParser.parseString(sample).asJsonArray
        val filtered = usage.providers(original)
        assertEquals(listOf(0, 0x4e2d, 0, 0x1f600), filtered[0].asJsonObject.getAsJsonArray("chars")[0].asString.codePoints().toArray().toList())
        assertEquals(-100, filtered[0].asJsonObject.get("ascent").asInt)
        assertEquals(original[1], filtered[1])
        assertEquals("A中한😀", original[0].asJsonObject.getAsJsonArray("chars")[0].asString)
    }

    @Test fun unknownPlaceholdersAndDynamicTranslationsNeverGetGuessed() {
        val rules = GlyphRule(listOf(GlyphRule.wildcard("papi:kills") to chars("0123456789")))
        assertNull(rules.characters("[papi:displayname]"))
        assertNull(rules.characters("<lang:unknown>"))
        val needed = assertNotNull(rules.characters("击杀 [papi:kills]"))
        assertTrue(needed['击'.code])
        assertTrue(needed['9'.code])
    }

    @Test fun resourceAliasesPreserveOriginalFontNamesWithoutReferenceCycles() {
        val bytes = byteArrayOf(1, 2, 3)
        fun font(file: String) = """{"providers":[{"type":"bitmap","file":"hud:$file.png","chars":["中"],"ascent":4,"height":8}]}""".toByteArray()
        val files = mutableMapOf("assets/hud/textures/text_font1_1.png" to bytes, "assets/hud/textures/text_font2_1.png" to bytes,
            "assets/hud/font/a.json" to font("text_font1_1"), "assets/hud/font/b.json" to font("text_font2_1"))
        FontResourcePool.optimize(files, true, true)
        assertFalse(files.containsKey("assets/hud/textures/text_font2_1.png"))
        val alias = JsonParser.parseString(files.getValue("assets/hud/font/b.json").decodeToString())
        assertEquals("hud:a", alias.asJsonObject.getAsJsonArray("providers")[0].asJsonObject.get("id").asString)
        assertEquals("bitmap", JsonParser.parseString(files.getValue("assets/hud/font/a.json").decodeToString()).asJsonObject.getAsJsonArray("providers")[0].asJsonObject.get("type").asString)
    }

    @Test fun animatedAndExternallyReferencedTexturesAreNotDeleted() {
        val files = mutableMapOf("assets/hud/textures/a.png" to byteArrayOf(1), "assets/hud/textures/b.png" to byteArrayOf(1),
            "assets/hud/textures/b.png.mcmeta" to "{}".toByteArray(),
            "assets/hud/font/a.json" to """{"providers":[{"type":"bitmap","file":"hud:a.png","chars":["A"]},{"type":"bitmap","file":"hud:b.png","chars":["B"]}]}""".toByteArray())
        FontResourcePool.optimize(files, true, true)
        assertTrue(files.containsKey("assets/hud/textures/b.png"))
    }

    @Test fun fontPagesReuseEncodedDataAndRetainTransparentPixels() {
        var draws = 0
        val page = FontPageCache.Page(JsonArray(), 16.0) {
            draws++
            BufferedImage(32, 16, BufferedImage.TYPE_INT_ARGB).apply { setRGB(31, 15, -1) }
        }
        assertFalse(page.ready())
        val packed = page.encode(true)
        assertSame(packed, page.encode(true))
        assertTrue(page.ready())
        for (bytes in listOf(packed, page.encode(false), page.encode(true))) {
            val pixels = ImageIO.read(bytes.inputStream())
            assertEquals(-1, pixels.getRGB(31, 15))
            assertEquals(0, pixels.getRGB(0, 0) ushr 24)
        }
        assertEquals(1, draws)
    }

    @Test fun coloredGlyphsStayColoredAndFontKeysIncludeMergeSetting() {
        val key = FontPageCache.Key("demo", 16, setOf("en_us"), false)
        assertNotEquals(key, key.copy(mergeBitmap = true))
        val page = FontPageCache.Page(JsonArray(), 8.0) {
            BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, 0x7fff0000) }
        }
        val image = ImageIO.read(page.encode(true).inputStream())
        assertEquals(0x7fff0000, image.getRGB(0, 0))
    }
}
