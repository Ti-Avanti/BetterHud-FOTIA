package kr.toxicity.hud.shader

data class SmoothProgressShader(val x: Int, val width: Int, val ticks: Int, val tint: Int) : Comparable<SmoothProgressShader> {
    companion object {
        val NONE = SmoothProgressShader(0, 0, 0, 0)
        private val order = compareBy<SmoothProgressShader>({ it.x }, { it.width }, { it.ticks }, { it.tint })
    }
    override fun compareTo(other: SmoothProgressShader) = order.compare(this, other)
}
