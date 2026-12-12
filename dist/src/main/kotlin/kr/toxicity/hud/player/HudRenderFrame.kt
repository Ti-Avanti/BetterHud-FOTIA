package kr.toxicity.hud.player

import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.util.handle

/** 数据只在本玩家的一次合成期间有效，跨线程、跟随其他玩家时直接取值。 */
class HudRenderFrame private constructor(private val player: HudPlayer) {
    private val stable = (player as? HudPlayerImpl)?.stablePlaceholders
    private val values = HashMap<String, String>()
    private val pending = ArrayList<() -> Unit>()

    companion object {
        private val current = ThreadLocal<HudRenderFrame>()

        internal fun stableValues(player: HudPlayer): Map<String, String>? =
            current.get()?.takeIf { it.player === player }?.stable

        fun placeholder(player: HudPlayer, key: String, resolve: () -> String): String {
            val frame = current.get()
            if (frame != null && frame.player === player)
                return frame.stable?.get(key) ?: frame.values.getOrPut(key, resolve)
            return (player as? HudPlayerImpl)?.stablePlaceholders?.get(key) ?: resolve()
        }

        internal fun onPresented(confirm: () -> Unit) {
            current.get()?.pending?.add(confirm)
        }

        internal fun render(player: HudPlayer, draw: () -> Unit) {
            val previous = current.get()
            val frame = HudRenderFrame(player)
            current.set(frame)
            try {
                draw()
            } finally {
                if (previous == null) current.remove() else current.set(previous)
            }
            frame.pending.forEach { confirm ->
                runCatching(confirm).onFailure { it.handle("Popup render callback failed.") }
            }
        }
    }
}
