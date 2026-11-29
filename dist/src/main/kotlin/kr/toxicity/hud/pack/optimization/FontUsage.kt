package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import java.util.BitSet

/** 同一渲染位置可能被多语言或不同条件共用；生成资源时统一采用全部使用者的并集。 */
internal class FontUsage {
    private var unrestricted = false
    private val needed = BitSet()

    @Synchronized fun include(characters: BitSet?) {
        if (characters == null) unrestricted = true else needed.or(characters)
    }

    @Synchronized fun providers(source: JsonArray): JsonArray {
        if (unrestricted) return source
        val result = JsonArray()
        for (entry in source) {
            val provider = entry.asJsonObject
            val file = provider.get("file")?.asString.orEmpty()
            // 图标、背景、头像与手工 bitmap 字体不裁剪；这里只裁剪生成的字形页。
            if (provider.get("type")?.asString != "bitmap" || !file.substringAfter(':').startsWith("text_font")) {
                result.add(entry)
                continue
            }
            var present = false
            val rows = JsonArray()
            for (row in provider.getAsJsonArray("chars")) {
                val value = StringBuilder()
                row.asString.codePoints().forEach { codepoint ->
                    if (codepoint != 0 && needed[codepoint]) {
                        present = true
                        value.appendCodePoint(codepoint)
                    } else value.append('\u0000')
                }
                rows.add(value.toString())
            }
            if (present) result.add(provider.deepCopy().apply { add("chars", rows) })
        }
        return result
    }
}
