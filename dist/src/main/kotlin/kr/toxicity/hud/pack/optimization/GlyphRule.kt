package kr.toxicity.hud.pack.optimization

import java.util.BitSet

/** null 表示输出字符不可预知，必须保留原字库。所有语言共用同一个并集。 */
internal class GlyphRule(private val rules: List<Pair<Regex, BitSet>>) {
    private val placeholders = Regex("\\[([^]\\r\\n]+)]")
    private val dynamicTags = Regex("<(?:(?:translatable|lang|translate|keybind|selector|score|nbt|font)(?:[:>]))", RegexOption.IGNORE_CASE)

    fun characters(pattern: String): BitSet? {
        if (dynamicTags.containsMatchIn(pattern)) return null
        // 保留原始文本中的字符：转义标签、小型大写字母及补充平面字符都不能误删。
        val result = BitSet().apply { pattern.codePoints().forEach { set(it) } }
        for (placeholder in placeholders.findAll(pattern)) {
            val matched = rules.filter { it.first.matches(placeholder.groupValues[1]) }
            if (matched.isEmpty()) return null
            matched.forEach { result.or(it.second) }
        }
        return result
    }

    companion object {
        fun wildcard(value: String) = Regex(value.split('*').joinToString(".*") { Regex.escape(it) })
    }
}
