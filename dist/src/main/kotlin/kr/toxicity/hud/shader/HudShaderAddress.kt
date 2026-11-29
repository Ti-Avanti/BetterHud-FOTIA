package kr.toxicity.hud.shader

import kr.toxicity.hud.util.HUD_MAX_BIT

internal object HudShaderAddress {
    private const val BANK_SIZE = 1 shl HUD_MAX_BIT
    const val MAX_ID = 2 * BANK_SIZE - 2
    private const val MARKER_TEST = "if (((bit >> MAX_BIT) & 1) == 1) {"
    private const val DECODE = "int id = bit - (1 << MAX_BIT);"

    // 原有编号仍使用上半区；溢出的编号向下分配。两区均位于浮点可精确表示的整数范围。
    // 第 0 段保留给正常屏幕坐标，编号 0 仍然是共享 Unicode 字形的标记。
    fun band(id: Int) = if (id < BANK_SIZE) BANK_SIZE + id else 2 * BANK_SIZE - 1 - id

    fun vertexSource(lines: List<String>, lastId: Int): List<String> {
        if (lastId < BANK_SIZE) return lines
        require(lines.count { it.trim() == MARKER_TEST } == 1 && lines.count { it.trim() == DECODE } == 1) {
            "Custom text vertex shader has no compatible extended HUD decode point"
        }
        val first = band(lastId)
        return lines.flatMap { line ->
            when (line.trim()) {
                MARKER_TEST -> listOf("if ((((bit >> MAX_BIT) & 1) == 1) || (bit >= $first && bit < (1 << MAX_BIT))) {")
                DECODE -> listOf(line, "if (id < 0) id = (1 << MAX_BIT) - 1 - id;")
                else -> listOf(line)
            }
        }
    }
}
