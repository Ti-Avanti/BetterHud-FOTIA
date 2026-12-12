package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import kr.toxicity.hud.text.TextScale
import kr.toxicity.hud.util.IntKeyMap
import kr.toxicity.hud.util.toByteArray
import java.awt.image.BufferedImage
import java.util.concurrent.ConcurrentHashMap

/** 只缓存不可变字形数据，输出路径、图标和条件属于每次构建。 */
internal object FontPageCache {
    data class Key(val source: String, val scale: Int, val languages: Set<String>?, val mergeBitmap: Boolean)
    data class Font(val widths: IntKeyMap<TextScale>, val pages: List<Page>)

    class Page(val chars: JsonArray, val height: Double, draw: () -> BufferedImage) {
        private var drawPage: (() -> BufferedImage)? = draw
        private var png: ByteArray? = null
        private var compact: Boolean? = null

        @Synchronized fun encode(compactPage: Boolean): ByteArray {
            if (compact == compactPage) return requireNotNull(png)
            val image = drawPage?.invoke() ?: requireNotNull(javax.imageio.ImageIO.read(requireNotNull(png).inputStream()))
            val bytes = (if (compactPage) MonochromeFontPng.encode(image) else null) ?: image.toByteArray()
            png = bytes
            compact = compactPage
            drawPage = null
            return bytes
        }

        @Synchronized fun ready() = png != null
    }

    private val active = ConcurrentHashMap<Key, Font>()
    @Volatile private var retained = emptyMap<Key, Font>()

    fun begin(force: Boolean) {
        active.clear()
        if (force || PackOptimization.cachedFonts == 0) retained = emptyMap()
    }

    fun get(key: Key, generate: () -> Font): Font =
        active.computeIfAbsent(key) { retained[it] ?: generate() }

    fun finish(success: Boolean) {
        if (success) retained = active.entries.asSequence()
            .filter { entry -> entry.value.pages.all { it.ready() } }
            .sortedByDescending { it.value.pages.size }
            .take(PackOptimization.cachedFonts)
            .associate { it.key to it.value }
        active.clear()
    }
}
