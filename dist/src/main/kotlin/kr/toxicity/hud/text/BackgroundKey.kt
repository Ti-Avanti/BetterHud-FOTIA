package kr.toxicity.hud.text

import kr.toxicity.hud.layout.BackgroundLayout
import net.kyori.adventure.key.Key
import kr.toxicity.hud.pack.optimization.SharedTextRendering

//TODO replace it to proper background in the future.
class BackgroundKey(
    val key: Key,
    val background: BackgroundLayout?,
    val sharedOffset: SharedTextRendering.Offset? = null,
    val textKey: Key = key
) {
    val ownedFonts: Set<Key> = setOf(key, textKey)
}
