package kr.toxicity.hud.animation.smooth

/** 图片渲染器共享当前行的状态；作用域结束即清除，线程池中的其他玩家不会继承。 */
object SmoothRenderContext {
    class Context(val frame: SmoothMotionState.Frame, val duration: Int) {
        var supported = true
        val progressReady get() = frame.entryAge >= duration + 2 && frame.move >= 240
    }
    private val current = ThreadLocal<Context>()
    fun current(): Context? = current.get()
    fun <T> withFrame(frame: SmoothMotionState.Frame, duration: Int, block: () -> T): T {
        val previous = current.get()
        current.set(Context(frame, duration))
        return try { block() } finally { if (previous == null) current.remove() else current.set(previous) }
    }
}
