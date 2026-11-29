package kr.toxicity.hud.animation.smooth

import kr.toxicity.hud.animation.AnimationType
import kr.toxicity.hud.layout.LayoutGroup
import kr.toxicity.hud.location.LocationGroup
import kr.toxicity.hud.popup.PopupImpl
import kr.toxicity.hud.api.popup.Popup
import kr.toxicity.hud.layout.enums.LayoutAlign
import kr.toxicity.hud.layout.enums.LayoutOffset
import kotlin.math.abs

data class SmoothMotionProfile(val id: Int, val layout: LayoutGroup, val positions: List<LocationGroup>) {
    companion object {
        private val profiles = sortedMapOf<String, SmoothMotionProfile>()
        @Synchronized fun reset() = profiles.clear()
        @Synchronized fun all() = profiles.values.toList()

        @Synchronized fun create(parent: PopupImpl, layout: LayoutGroup): SmoothMotionProfile? {
            if (!SmoothAnimationSettings.includes(parent.name) || parent.move.locations.size > 256
                || parent.frameType() != Popup.FrameType.LOCAL
                || layout.align != LayoutAlign.LEFT || layout.offset != LayoutOffset.LEFT
                || layout.animation.location.size > 200 || layout.head.isNotEmpty()
                || (layout.animation.type != AnimationType.PLAY_ONCE && layout.animation.location.size > 1)) return null
            val elements = layout.image + layout.text
            if (elements.any { it.outline != 0 || it.property != 0 || abs(it.location.x) > 768
                    || it.renderScale.scale.x != 1.0 || it.renderScale.scale.y != 1.0
                    || it.renderScale.scale.staticScale }) return null
            if (parent.move.locations.any { it.pixel.opacity != 1.0 }) return null
            val key = "${parent.name}:${layout.id}"
            return profiles.getOrPut(key) {
                val id = (key.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)
                require(profiles.values.none { it.id == id }) { "Smooth animation profile ID collision: $key" }
                SmoothMotionProfile(id, layout, parent.move.locations)
            }
        }
    }
}
