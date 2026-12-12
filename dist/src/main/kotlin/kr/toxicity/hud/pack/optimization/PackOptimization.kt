package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import kr.toxicity.hud.configuration.PluginConfiguration
import kr.toxicity.hud.layout.HudLayout
import kr.toxicity.hud.layout.TextLayout
import java.util.BitSet
import java.util.concurrent.ConcurrentHashMap

object PackOptimization {
    private val usage = ConcurrentHashMap<HudLayout.Identifier, FontUsage>()
    private val patterns = HashMap<String, BitSet?>()
    private var rules = GlyphRule(emptyList())
    private var subset = false
    private var deduplicate = false
    private var share = false
    var compactPages = false
        private set
    var cachedFonts = 0
        private set

    fun reload() {
        usage.clear()
        patterns.clear()
        val yaml = PluginConfiguration.OPTIMIZATION.create()
        val enabled = yaml.getAsBoolean("enabled", true)
        SharedTextRendering.reset(enabled && yaml.getAsBoolean("share-unicode-glyphs", true))
        subset = enabled && yaml.getAsBoolean("subset-static-text", false)
        deduplicate = enabled && yaml.getAsBoolean("deduplicate-font-textures", true)
        share = enabled && yaml.getAsBoolean("share-identical-fonts", true)
        compactPages = enabled && yaml.getAsBoolean("compact-font-pages", true)
        cachedFonts = if (enabled) yaml.getAsInt("cached-fonts", 4).coerceIn(0, 16) else 0
        val sets = HashMap<String, BitSet>()
        yaml["character-sets"]?.asObject()?.forEach { (name, element) ->
            val section = element.asObject()
            val chars = BitSet()
            section["characters"]?.asString()?.codePoints()?.forEach { chars.set(it) }
            section["ranges"]?.asArray()?.forEach { range ->
                val ends = range.asString().split('-')
                require(ends.size in 1..2) { "Invalid Unicode range in optimization.yml: ${range.asString()}" }
                val start = ends.first().removePrefix("U+").toInt(16)
                val end = ends.last().removePrefix("U+").toInt(16)
                require(start in 0..0x10FFFF && end in start..0x10FFFF) { "Invalid Unicode range: ${range.asString()}" }
                chars.set(start, end + 1)
            }
            sets[name] = chars
        }
        rules = GlyphRule(yaml["placeholder-character-sets"]?.asObject()?.map { (name, value) ->
            val chars = BitSet()
            value.asArray().forEach { set ->
                chars.or(requireNotNull(sets[set.asString()]) { "Unknown character set in optimization.yml: ${set.asString()}" })
            }
            GlyphRule.wildcard(name) to chars
        } ?: emptyList())
    }

    fun track(identifier: HudLayout.Identifier, layout: TextLayout) {
        if (!subset || layout.source.textScale == null) return
        val chars = synchronized(patterns) {
            if (!patterns.containsKey(layout.pattern)) patterns[layout.pattern] = rules.characters(layout.pattern)
            patterns[layout.pattern]
        }
        usage.computeIfAbsent(identifier) { FontUsage() }.include(chars)
    }

    fun providers(identifier: HudLayout.Identifier, source: JsonArray): JsonArray = usage[identifier]?.providers(source) ?: source

    @JvmOverloads
    fun optimize(files: MutableMap<String, ByteArray>, generatedPages: Sequence<String> = emptySequence()) {
        if (deduplicate || share) FontResourcePool.optimize(files, deduplicate, share)
        if (compactPages) {
            // 先保留原有去重结果，再压缩本次生成且仍在包内的静态字形页。
            for (path in generatedPages) {
                val png = files[path] ?: continue
                if ("$path.mcmeta" !in files) files[path] = MonochromeFontPng.compact(png)
            }
        }
    }
}
