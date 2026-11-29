package kr.toxicity.hud.pack.optimization

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.HexFormat

/** 在全部字体生成完成之后归并资源；字体 ID、字符坐标及渲染参数不变。 */
internal object FontResourcePool {
    fun optimize(files: MutableMap<String, ByteArray>, deduplicateTextures: Boolean, shareFonts: Boolean) {
        val fonts = files.keys.sorted().filter { it.startsWith("assets/") && "/font/" in it && it.endsWith(".json") }
            .associateWith { JsonParser.parseString(files.getValue(it).toString(UTF_8)).asJsonObject }
        val outsideFonts by lazy {
            files.filterKeys { it.endsWith(".json") && it !in fonts }.values.map { it.toString(UTF_8) }
        }
        fun externallyUsed(path: String): Boolean {
            val resource = resource(path, "textures")
            return outsideFonts.any { resource in it || resource.removeSuffix(".png") in it }
        }
        if (deduplicateTextures) {
            val known = HashMap<String, String>()
            val aliases = HashMap<String, String>()
            val textures = fonts.values.flatMap { font ->
                font.getAsJsonArray("providers")?.mapNotNull { entry ->
                    val p = entry.asJsonObject
                    if (p.get("type")?.asString in listOf("bitmap", "minecraft:bitmap"))
                        p.get("file")?.asString?.let(::texturePath) else null
                } ?: emptyList()
            }.toSortedSet()
            for (path in textures) {
                val bytes = files[path] ?: continue
                if (files.containsKey("$path.mcmeta")) continue
                val original = known.putIfAbsent(digest(bytes), path)
                if (original != null && files.getValue(original).contentEquals(bytes)) aliases[path] = original
            }
            for (font in fonts.values) {
                for (entry in font.getAsJsonArray("providers") ?: JsonArray()) {
                    val provider = entry.asJsonObject
                    if (provider.get("type")?.asString !in listOf("bitmap", "minecraft:bitmap")) continue
                    val path = provider.get("file")?.asString?.let(::texturePath) ?: continue
                    aliases[path]?.let { provider.addProperty("file", resource(it, "textures")) }
                }
            }
            // 命名图标可能被之后合并的其他插件材质引用，保留其公开文件路径。
            // 只有内部生成的字形页可删除；字体提供方仍可指向共享的同内容图片。
            aliases.keys.filter { "/textures/text_font" in it && !externallyUsed(it) }.forEach(files::remove)

            // 仅清理本插件生成且已无引用的字形页，外部资源保持原样。
            val referenced = fonts.values.flatMap { font ->
                font.getAsJsonArray("providers")?.mapNotNull { p ->
                    p.asJsonObject.get("file")?.asString?.let(::texturePath)
                } ?: emptyList()
            }.toSet()
            files.keys.filter { it.startsWith("assets/") && "/textures/text_font" in it && it.endsWith(".png")
                    && it !in referenced && !files.containsKey("$it.mcmeta") && !externallyUsed(it) }
                .toList().forEach(files::remove)
        }
        val identical = HashMap<String, String>()
        for ((path, font) in fonts) {
            val content = font.toString()
            val canonical = if (shareFonts) identical.putIfAbsent(content, path) else null
            val output = if (canonical == null) font else JsonObject().apply {
                add("providers", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("type", "reference")
                        addProperty("id", resource(canonical, "font").removeSuffix(".json"))
                    })
                })
            }
            files[path] = output.toString().toByteArray(UTF_8)
        }
    }

    private fun digest(bytes: ByteArray) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun texturePath(value: String): String {
        val namespace = if (':' in value) value.substringBefore(':') else "minecraft"
        return "assets/$namespace/textures/${value.substringAfter(':')}"
    }

    private fun resource(path: String, directory: String): String =
        path.removePrefix("assets/").substringBefore('/') + ":" + path.substringAfter("/$directory/")
}
