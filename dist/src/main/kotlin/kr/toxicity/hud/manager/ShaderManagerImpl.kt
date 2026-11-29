package kr.toxicity.hud.manager

import kr.toxicity.hud.api.manager.ShaderManager
import kr.toxicity.hud.api.manager.ShaderManager.*
import kr.toxicity.hud.api.plugin.ReloadInfo
import kr.toxicity.hud.configuration.PluginConfiguration
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.pack.PackOverlay
import kr.toxicity.hud.pack.optimization.SharedTextRendering
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.shader.HudShader
import kr.toxicity.hud.shader.HudShaderAddress
import kr.toxicity.hud.shader.SmoothAnimationShader
import kr.toxicity.hud.shader.SmoothProgressShader
import kr.toxicity.hud.util.*
import net.kyori.adventure.bossbar.BossBar
import java.awt.image.BufferedImage
import java.io.File
import java.security.MessageDigest
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

object ShaderManagerImpl : BetterHudManager, ShaderManager {

    override val managerName: String = "Shader"
    override val supportExternalPacks: Boolean = false

    var barColor = BossBar.Color.YELLOW
        private set

    private val tagPattern = Pattern.compile("#(?<name>[a-zA-Z]+)")
    private val tagBuilders: MutableMap<String, () -> List<String>> = mutableMapOf(
        "CreateConstant" to {
            constants.map {
                "#define ${it.key} ${it.value}"
            }
        },
        "CreateLayout" to {
            compiledLayout
        },
    )

    private val hudShaders = TreeMap<HudShader, MutableList<(Int) -> Unit>>()
    private var compiledLayout = arrayListOf<String>()

    private val tagSupplierMap = ConcurrentHashMap<ShaderType, ShaderTagSupplier>()


    @Synchronized
    fun addHudShader(shader: HudShader, consumer: (Int) -> Unit) {
        synchronized(hudShaders) {
            hudShaders.computeIfAbsent(shader) {
                ArrayList()
            }.add(consumer)
        }
    }

    override fun addTagSupplier(type: ShaderType, supplier: ShaderTagSupplier) {
        tagSupplierMap[type] = tagSupplierMap[type]?.let {
            it + supplier
        } ?: supplier
    }

    private val constants = mutableMapOf<String, String>()
    private var replaceSet = mutableSetOf<String>()

    private val shaderConstants = mutableMapOf(
        "HEIGHT_BIT" to HUD_DEFAULT_BIT.toString(),
        "MAX_BIT" to HUD_MAX_BIT.toString(),
        "ADD_OFFSET" to HUD_ADD_HEIGHT.toString()
    )

    override fun addConstant(key: String, value: String) {
        shaderConstants[key] = value
    }

    override fun start() {
        ShaderType.entries.forEach {
            addTagSupplier(it, EMPTY_SUPPLIER)
        }
    }

    override fun reload(workingDirectory: File, info: ReloadInfo, resource: GlobalResource) {
        constants.clear()
        replaceSet = mutableSetOf()
        constants += shaderConstants
        constants["DEFAULT_OFFSET"] = "${10 + 17 * (ConfigManagerImpl.bossbarResourcePackLine - 1)}"
        runCatching {
            val yaml = PluginConfiguration.SHADER.create()
            barColor = yaml["bar-color"]?.asString()?.let {
                runCatching {
                    BossBar.Color.valueOf(it.uppercase())
                }.getOrNull()
            } ?: BossBar.Color.RED
            fun copy(suffix: String) {
                BOOTSTRAP.resource("background.png")?.buffered()?.use { input ->
                    val byte = input.readAllBytes()
                    PackGenerator.addTask(resource.bossBar + listOf("sprites", "boss_bar", "${barColor.name.lowercase()}_$suffix.png")) {
                        byte
                    }
                }
            }
            copy("background")
            copy("progress")
            BOOTSTRAP.resource("bars.png")?.buffered()?.use { target ->
                val oldImage = target.toImage()
                val yAxis = 10 * barColor.ordinal
                PackGenerator.addTask(resource.bossBar + "bars.png") {
                    BufferedImage(oldImage.width, oldImage.height, BufferedImage.TYPE_INT_ARGB).apply {
                        createGraphics().run {
                            if (barColor.ordinal > 0) drawImage(
                                oldImage.getSubimage(
                                    0,
                                    0,
                                    oldImage.width,
                                    yAxis
                                ), 0, 0, null
                            )
                            drawImage(
                                oldImage.getSubimage(
                                    0,
                                    yAxis + 10,
                                    oldImage.width,
                                    oldImage.height - yAxis - 10
                                ), 0, yAxis + 10, null
                            )
                            dispose()
                        }
                    }.toByteArray()
                }
            }
            if (yaml.getAsBoolean("disable-level-text", false)) replaceSet += "HideExp"
            compileShader(resource)
        }.handleFailure(info) {
            "Unable to load shader.yml"
        }
    }

    private fun compactSmoothShaders(): TreeMap<HudShader, MutableList<(Int) -> Unit>> {
        val progressVariants = TreeMap<HudShader, HudShader>()
        hudShaders.keys.forEach { shader ->
            if (shader.smoothProfile > 0 && shader.smoothProgress.width > 0)
                progressVariants.putIfAbsent(shader.copy(smoothProgress = SmoothProgressShader.NONE), shader)
        }
        val result = TreeMap<HudShader, MutableList<(Int) -> Unit>>()
        hudShaders.forEach { (shader, consumers) ->
            // 裁剪参数只由进度条标记启用；普通字形可共用相同的渲染编号。
            val shared = progressVariants[shader] ?: shader
            result.computeIfAbsent(shared) { ArrayList() }.addAll(consumers)
        }
        return result
    }

    private fun compileShader(resource: GlobalResource) {
        val shaders = compactSmoothShaders()
        require(shaders.size <= HudShaderAddress.MAX_ID) {
            "HUD shader count ${shaders.size} exceeds the encoded limit ${HudShaderAddress.MAX_ID}"
        }
        compiledLayout = shaders.entries.foldIndexed(arrayListOf()) { index, arr, entry ->
            val shader = entry.key
            val id = index + 1
            arr.add("case ${id}:")
            if (shader.property > 0) arr.add("    property = ${shader.property};")
            if (shader.opacity < 1.0) arr.add("    opacity = ${shader.opacity.toFloat()};")
            val static = shader.renderScale.scale.staticScale
            fun applyScale(offset: Int, scale: Double, pos: String) {
                if (scale != 1.0 || static) {
                    val scaleFloat = scale.toFloat()
                    arr.add("    pos.$pos = (pos.$pos - (${offset})) * ${if (static) "$scaleFloat * uiScreen.$pos" else scaleFloat} + (${offset});")
                }
            }
            applyScale(shader.renderScale.relativeOffset.x, shader.renderScale.scale.x, "x")
            applyScale(shader.renderScale.relativeOffset.y, shader.renderScale.scale.y, "y")
            if (shader.gui.x != 0.0) arr.add("    xGui = ui.x * ${shader.gui.x.toFloat()} / 100.0;")
            if (shader.gui.y != 0.0) arr.add("    yGui = ui.y * ${shader.gui.y.toFloat()} / 100.0;")
            if (shader.layer != 0) arr.add("    layer = ${shader.layer};")
            if (shader.outline != 0) {
                arr.add("#ifdef FOTIA_LEGACY_HUD_OUTLINE")
                arr.add("    outline = true;")
                arr.add("#endif")
            }
            if (shader.smoothProfile > 0) {
                arr.add("    smoothProfile = ${shader.smoothProfile};")
                arr.add("    smoothIndex = ${shader.smoothIndex};")
                val bar = shader.smoothProgress
                if (bar.width > 0) {
                    arr.add("    smoothBarX = ${bar.x}.0; smoothBarWidth = ${bar.width}.0; smoothBarTicks = ${bar.ticks}.0;")
                    arr.add("    smoothBarTint = vec3(${bar.tint ushr 16 and 255}.0, ${bar.tint ushr 8 and 255}.0, ${bar.tint and 255}.0) / 255.0;")
                }
            }
            arr.add("    break;")
            entry.value.forEach {
                it(id)
            }
            arr
        }
        SharedTextRendering.compile(resource)
        SmoothAnimationShader.compile(resource)
        for (overlay in PackOverlay.entries) {
            loadShaders(overlay, shaders.size).forEach { (key, byte) ->
                val path = resource.core + key
                PackGenerator.addTask(listOf(overlay.overlayName) + path) {
                    byte
                }
            }
        }
        compiledLayout = arrayListOf()
        hudShaders.clear()
    }

    private fun shaderTemplate(type: ShaderType, overlay: PackOverlay): List<String> {
        val lines = type.lines(overlay.overlayName)
        if (type != ShaderType.TEXT_VERTEX || overlay != PackOverlay.V1_21_6) return lines

        // 仅替换上游 2.2.0 原样导出的旧模板，保留管理员自定义的着色器。
        val digest = MessageDigest.getInstance("SHA-256").digest(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
        if (HexFormat.of().formatHex(digest) != "86a5abaa08197e2c6fce0c7caf7c3a6fa59327e275266fe3a23182b9ec0b52d8") return lines
        return BOOTSTRAP.resource("shaders/${overlay.overlayName}/text.vsh")
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readLines() } ?: lines
    }

    private fun loadShaders(overlay: PackOverlay, lastId: Int): List<Pair<String, ByteArray>> {
        val shaders = ShaderType.entries.map {
            val lines = shaderTemplate(it, overlay)
            it to if (it == ShaderType.TEXT_VERTEX)
                SmoothAnimationShader.prepare(HudShaderAddress.vertexSource(lines, lastId), overlay == PackOverlay.V26_3)
            else SmoothAnimationShader.prepareFragment(lines, overlay == PackOverlay.V26_3)
        }
        return shaders.map { (key, args) ->
            val tagSupplier = (tagSupplierMap[key] ?: EMPTY_SUPPLIER).get()
            val bytes = buildString {
                args.forEach write@ { string ->
                    // 在现有模板的 HUD 解码点插入共享字体地址解码，保留管理员其他修改。
                    if (string.trim() == "int id = bit - (1 << MAX_BIT);") {
                        appendLine(string)
                        SharedTextRendering.shaderLines().forEach { appendLine(it) }
                        return@write
                    }
                    var s = string
                    if (s.startsWith("//")) {
                        val get = s.substringBefore(' ')
                        if (replaceSet.contains(get.substring(2))) s = s.substring(get.length)
                    }
                    if (s.isEmpty()) return@write
                    val tagMatcher = tagPattern.matcher(s)
                    if (tagMatcher.find()) {
                        val group = tagMatcher.group("name")
                        (tagBuilders[group]?.invoke() ?: tagSupplier[group])?.let {
                            it.forEach apply@ { methodString ->
                                if (methodString.isEmpty() || methodString.startsWith("//")) return@apply
                                val appendEnter = methodString.first() == '#'
                                if (appendEnter && (isEmpty() || last() != '\n')) append('\n')
                                append(methodString.replace("  ", ""))
                                if (appendEnter) append('\n')
                            }
                            return@write
                        }
                    }
                    var tr = s.trim()
                    if (tr.isNotEmpty()) {
                        if (isNotEmpty() && tr.first() == '#') {
                            if (last() != '\n') tr = '\n' + tr
                            tr += '\n'
                        }
                        append(tr.substringBeforeLast("//"))
                    }
                }
            }.toByteArray()
            "${overlay.shaderCoreName}.${key.extension}" to bytes
        }
    }

    override fun end() {
    }
}
