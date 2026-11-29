package kr.toxicity.hud.shader

import kr.toxicity.hud.animation.smooth.SmoothAnimationSettings
import kr.toxicity.hud.animation.smooth.SmoothComponentCodec
import kr.toxicity.hud.animation.smooth.SmoothMotionProfile
import kr.toxicity.hud.pack.PackGenerator
import kr.toxicity.hud.resource.GlobalResource
import kr.toxicity.hud.util.jsonArrayOf
import kr.toxicity.hud.util.jsonObjectOf
import kr.toxicity.hud.util.toByteArray

/** 生成客户端连续采样的曲线；原有静态布局和共享字形解码保持独立。 */
object SmoothAnimationShader {
    fun compile(resource: GlobalResource) {
        if (SmoothMotionProfile.all().isEmpty()) return
        PackGenerator.addTask(resource.font + "smooth_animation.json") {
            jsonObjectOf("providers" to jsonArrayOf(jsonObjectOf("type" to "space", "advances" to
                jsonObjectOf("\uE000" to SmoothComponentCodec.MARKER, "\uE001" to -SmoothComponentCodec.MARKER,
                    "\uE002" to -2 * SmoothComponentCodec.MARKER, "\uE003" to 2 * SmoothComponentCodec.MARKER)))).toByteArray()
        }
    }

    fun prepare(source: List<String>, explicitLocations: Boolean): List<String> {
        if (SmoothMotionProfile.all().isEmpty()) return source
        return source.flatMap { line ->
            when (line.trim()) {
                "void main() {" -> listOf("${if (explicitLocations) "layout(location = 5) " else ""}out vec3 smoothClip;") + functions() + line
                "vec3 pos = Position;" -> listOf(line, "smoothClip = vec3(-1.0);")
                "int property = 0;" -> listOf(line, "int smoothProfile = 0;", "int smoothIndex = 0;",
                    "float smoothBarX = 0.0; float smoothBarWidth = 0.0; float smoothBarTicks = 1.0; vec3 smoothBarTint = vec3(1.0);")
                "//Wave" -> apply() + line
                else -> listOf(line)
            }
        }
    }

    fun prepareFragment(source: List<String>, explicitLocations: Boolean): List<String> {
        if (SmoothMotionProfile.all().isEmpty()) return source
        return source.flatMap { line ->
            when (line.trim()) {
                "void main() {" -> listOf("${if (explicitLocations) "layout(location = 5) " else ""}in vec3 smoothClip;", line)
                "#GenerateOtherMainMethod" -> listOf(
                    "if (smoothClip.z > 0.0) { if (smoothClip.y <= 0.0) color.a = 0.0; else if (smoothClip.y < smoothClip.z) color.a *= clamp((smoothClip.y - smoothClip.x) / max(fwidth(smoothClip.x), 0.0001) + 0.5, 0.0, 1.0); }", line)
                else -> listOf(line)
            }
        }
    }

    private fun number(value: Double): String {
        require(value.isFinite()) { "Non-finite smooth animation coordinate" }
        return value.toFloat().toString()
    }

    private fun functions(): List<String> = buildList {
        add("float smoothAge(int start) { if (start >= 240) return 240.0; float age = mod(GameTime * 24000.0 - float(start) + 240.0, 240.0); return age > 220.0 ? 0.0 : age; }")
        val palette = SmoothAnimationSettings.palette.joinToString(",") { color ->
            "vec3(${color ushr 16 and 255}.0,${color ushr 8 and 255}.0,${color and 255}.0)/255.0"
        }
        add("const vec3 smoothPalette[${SmoothAnimationSettings.palette.size}] = vec3[]($palette);")
        for (profile in SmoothMotionProfile.all()) {
            val points = profile.layout.animation.continuous
            add("vec3 smoothCurve${profile.id}(float time) {")
            add("const vec3 points[${points.size}] = vec3[](${points.joinToString(",") { (x, y, opacity) -> "vec3(${number(x)},${number(y)},${number(opacity)})" }});")
            add("float t = clamp(time, 0.0, ${points.lastIndex}.0); int i = int(floor(t)); return mix(points[i], points[min(i + 1, ${points.lastIndex})], fract(t)); }")
            add("vec2 smoothPosition${profile.id}(float index, vec2 ui) {")
            add("const vec4 points[${profile.positions.size}] = vec4[](${profile.positions.joinToString(",") { "vec4(${it.pixel.x}.0,${it.pixel.y}.0,${number(it.gui.x)},${number(it.gui.y)})" }});")
            add("float t = clamp(index, 0.0, ${profile.positions.lastIndex}.0); int i = int(floor(t)); vec4 p = mix(points[i], points[min(i + 1, ${profile.positions.lastIndex})], fract(t)); return p.xy + p.zw * ui / 100.0; }")
        }
        add("void smoothMotion(int profile, int target, int entry, int moveStart, int previous, vec2 ui, inout vec3 pos, inout vec4 color) {")
        add("float time = smoothAge(entry); float progress = clamp(smoothAge(moveStart) / ${SmoothAnimationSettings.positionTicks}.0, 0.0, 1.0);")
        add("vec3 curve = vec3(0.0, 0.0, 1.0); vec2 delta = vec2(0.0);")
        add("switch (profile) {")
        for (profile in SmoothMotionProfile.all()) {
            val previous = if (SmoothAnimationSettings.positionTicks == 1) "float(previous)" else "float(previous) * ${profile.positions.lastIndex}.0 / 255.0"
            add("case ${profile.id}: curve = smoothCurve${profile.id}(time); delta = (smoothPosition${profile.id}($previous, ui) - smoothPosition${profile.id}(float(target), ui)) * (1.0 - progress); break;")
        }
        add("} pos.xy += curve.xy + delta; color.a *= clamp(curve.z, 0.0, 1.0); }")
    }

    private fun apply() = listOf(
        "if (smoothProfile > 0 && pos.x >= 1024.0 && pos.x < 3072.0) {",
        "pos.x -= ${SmoothComponentCodec.MARKER}.0;",
        "int alpha = int(round(Color.a * 255.0));",
        "if (alpha >= 1 && alpha <= 128) {",
        "ivec3 rgb = ivec3(round(Color.rgb * 255.0));",
        "int payload = ((alpha - 1) << 24) | (rgb.r << 16) | (rgb.g << 8) | rgb.b;",
        "int palette = payload & 127;",
        "vertexColor = vec4(smoothPalette[min(palette, ${SmoothAnimationSettings.palette.lastIndex})], opacity);",
        "pos.xy -= vec2(1.0);",
        "smoothMotion(smoothProfile, smoothIndex, (payload >> 7) & 255, (payload >> 15) & 255, (payload >> 23) & 255, ui, pos, vertexColor);",
        "} else { vertexColor = vec4(0.0); }",
        "} else if (smoothProfile > 0 && smoothBarWidth > 0.0 && pos.x >= -3072.0 && pos.x < -1024.0) {",
        "pos.x += ${SmoothComponentCodec.MARKER}.0;",
        "int alpha = int(round(Color.a * 255.0));",
        "if (alpha >= 1 && alpha <= 128) {",
        "ivec3 rgb = ivec3(round(Color.rgb * 255.0));",
        "int payload = ((alpha - 1) << 24) | (rgb.r << 16) | (rgb.g << 8) | rgb.b;",
        "int stamp = (payload >> 22) & 511;",
        "float age = stamp >= 400 ? 400.0 : mod(GameTime * 24000.0 - float(stamp) + 400.0, 400.0);",
        "if (stamp < 400 && age > 200.0) age = 0.0;",
        "float progress = mix(float(payload & 2047), float((payload >> 11) & 2047), clamp(age / smoothBarTicks, 0.0, 1.0)) / 2047.0;",
        "vertexColor = vec4(smoothBarTint, opacity); pos.xy -= vec2(1.0);",
        "smoothClip = vec3(pos.x - smoothBarX, progress * smoothBarWidth, smoothBarWidth);",
        "smoothMotion(smoothProfile, smoothIndex, 240, 240, smoothIndex, ui, pos, vertexColor);",
        "} else { vertexColor = vec4(0.0); }",
        "}"
    )
}
