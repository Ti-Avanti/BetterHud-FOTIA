package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.api.version.MinecraftVersion
import kr.toxicity.hud.configuration.PluginConfiguration
import kr.toxicity.hud.util.BOOTSTRAP
import kr.toxicity.hud.util.DATA_FOLDER
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor

/** 重载时生成不可变设置；渲染线程不访问文件或 Bukkit API。 */
object SmoothAnimationSettings {
    var enabled = false
        private set
    var delayTicks = 1
        private set
    var positionTicks = 1
        private set
    var suppressUnchangedPackets = false
        private set
    var palette: List<Int> = emptyList()
        private set
    private var colorIndices: Map<Int, Int> = emptyMap()
    private var popups: List<Regex> = emptyList()
    private var progress: Map<String, Int> = emptyMap()

    fun reload() {
        val yaml = PluginConfiguration.SMOOTH_ANIMATION.create()
        enabled = yaml.getAsBoolean("enabled", true) && !BOOTSTRAP.isFolia
            && BOOTSTRAP.minecraftVersion() >= MinecraftVersion.V1_21_4
        delayTicks = yaml.getAsInt("presentation-delay-ticks", 1).coerceIn(0, 5)
        positionTicks = yaml.getAsInt("position-interpolation-ticks", 1).coerceIn(1, 20)
        suppressUnchangedPackets = enabled && yaml.getAsBoolean("suppress-unchanged-packets", true)
        popups = yaml["popups"]?.asArray()?.map {
            Regex(it.asString().split('*').joinToString(".*") { part -> Regex.escape(part) })
        } ?: emptyList()
        progress = yaml["progress"]?.asObject()?.associate { (name, ticks) ->
            name to ticks.asInt().coerceIn(1, 20)
        } ?: emptyMap()
        val colors = LinkedHashSet<Int>()
        NamedTextColor.NAMES.values().sortedBy { it.value() }.forEach { colors.add(it.value()) }
        yaml["colors"]?.asArray()?.forEach {
            colors.add(requireNotNull(TextColor.fromHexString(it.asString())) {
                "Invalid color in smooth-animation.yml: ${it.asString()}"
            }.value())
        }
        val hex = Regex("#[0-9a-fA-F]{6}(?![0-9a-fA-F])")
        val automaticColors = sortedSetOf<Int>()
        for (directory in listOf("layouts", "texts", "images")) {
            DATA_FOLDER.resolve(directory).walkTopDown().filter { it.isFile && it.extension in setOf("yml", "yaml") }.forEach { file ->
                hex.findAll(file.readText(Charsets.UTF_8)).forEach { match ->
                    automaticColors.add(match.value.substring(1).toInt(16))
                }
            }
        }
        colors.addAll(automaticColors)
        palette = colors.take(128)
        colorIndices = palette.withIndex().associate { it.value to it.index }
        // 自定义模板必须保留这些解码锚点，否则整项回退，不生成无法解码的组件。
        DATA_FOLDER.resolve("shaders").walkTopDown().filter { it.isFile && it.name in setOf("text.vsh", "text.fsh") }.forEach { file ->
            val source = file.readText(Charsets.UTF_8)
            val anchors = if (file.name == "text.vsh") listOf("void main() {", "int property = 0;", "//Wave", "vec3 pos = Position;")
                else listOf("void main() {", "#GenerateOtherMainMethod")
            if (!anchors.all { anchor -> source.lineSequence().count { it.trim() == anchor } == 1 }) enabled = false
        }
        SmoothMotionProfile.reset()
    }

    fun includes(popup: String) = enabled && popups.any { it.matches(popup) }
    fun colorIndex(color: Int) = colorIndices[color]
    fun progressTicks(image: String) = if (enabled) progress[image] else null
}
