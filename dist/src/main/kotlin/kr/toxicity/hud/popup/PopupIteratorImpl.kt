package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.popup.Popup
import kr.toxicity.hud.api.popup.Popup.FrameType.*
import kr.toxicity.hud.api.popup.PopupIterator
import kr.toxicity.hud.api.popup.PopupSortType
import kr.toxicity.hud.api.update.PopupUpdateEvent
import kr.toxicity.hud.api.update.UpdateEvent
import kr.toxicity.hud.util.Runner
import kr.toxicity.hud.util.BOOTSTRAP
import kr.toxicity.hud.animation.smooth.SmoothMotionState
import kr.toxicity.hud.util.runByTick
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean

class PopupIteratorImpl(
    private val reason: UpdateEvent,
    private val player: HudPlayer,
    layouts: List<PopupLayout>,
    private val parent: Popup,
    private val unique: Boolean,
    private val maxIndex: Int,
    private val key: Any,
    private val sortType: PopupSortType,
    private val name: String,
    private val save: Boolean,
    private val push: Boolean,
    private val alwaysCheckCondition: Boolean,
    @Volatile private var value: Int,
    private val condition: () -> Boolean,
    private val removeTask: () -> Unit,
) : PopupIterator {
    private var tick = 0L
    @Volatile private var i = -1
    private val removal = AtomicBoolean(false)
    private val id = UUID.randomUUID()
    private val motion = SmoothMotionState()
    private val animationDuration = layouts.maxOfOrNull { it.animationDuration } ?: 1

    private val valueMap = run {
        val newReason = PopupUpdateEvent(reason, this)
        layouts.map {
            it.getComponent(newReason, motion) {
                tick
            }
        }
    }

    override fun parent(): Popup = parent

    override fun getMaxIndex(): Int = maxIndex
    override fun getUUID(): UUID = id

    override fun getSortType(): PopupSortType {
        return sortType
    }

    override fun isUnique(): Boolean = unique

    override fun push(): Boolean = push

    override fun canSave(): Boolean = save
    override fun alwaysCheckCondition(): Boolean = alwaysCheckCondition
    override fun getIndex(): Int = i
    override fun setIndex(index: Int) {
        i = index
    }
    override fun available() = condition()
    override fun getKey(): Any = key

    private var _i = -1
    private var _priority = Int.MIN_VALUE
    private var _mapper = emptyList<Runner<WidthComponent>>()
    override fun next(): List<WidthComponent> {
        if (_i != i || _priority != value) {
            _i = i
            _priority = value
            refreshMapper()
        }
        motion.update(BOOTSTRAP.shaderGameTime(player), if (_priority >= 0) _priority else _i, tick, animationDuration, parent.maxStack)
        val r = _mapper.map {
            it()
        }
        tick++
        return r
    }

    private val trackFrames = reason.tracksPopupFrames()

    internal fun confirmAfterFrame(group: PopupIteratorGroupImpl, rendered: List<WidthComponent>) {
        if (!trackFrames || rendered.none { it.component.content().isNotEmpty() || it.component.children().isNotEmpty() }) return
        kr.toxicity.hud.player.HudRenderFrame.onPresented {
            if (player.popupGroupIteratorMap[parent.groupName] === group && group.containsIterator(this)) {
                reason.onPopupRendered()
            }
        }
    }

    override fun markedAsRemoval(): Boolean = removal.get()
    override fun remove() {
        if (removal.compareAndSet(false, true)) removeTask()
    }

    override fun getPriority(): Int = value
    override fun setPriority(priority: Int) {
        value = priority
    }
    override fun name(): String = name
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as PopupIteratorImpl

        return id == other.id
    }

    override fun hashCode(): Int {
        return id.hashCode()
    }

    override fun compareTo(other: PopupIterator): Int {
        return i.compareTo(other.index)
    }

    private fun refreshMapper() {
        _mapper = valueMap.map {
            runByTick(parent.tick(), when (parent.frameType()) {
                GLOBAL -> { { player.tick } }
                LOCAL -> { { tick } }
            }, it(player, if (_priority >= 0) _priority else _i))
        }
    }
}
