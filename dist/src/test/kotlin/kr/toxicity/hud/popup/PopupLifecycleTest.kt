package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.configuration.HudObjectType
import kr.toxicity.hud.api.player.HudPlayer
import kr.toxicity.hud.api.popup.*
import kr.toxicity.hud.api.update.UpdateEvent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.*

class PopupLifecycleTest {
    private class Iterator(private val label: String = "xp", private val unique: Boolean = false,
                           private val beforeIndex: () -> Unit = {}) : PopupIterator {
        private var position = -1
        private var priorityValue = -1
        var removed = false
        var renders = 0
        private val id = UUID.randomUUID()
        private val popup = object : Popup {
            override fun getName() = label
            override fun getGroupName() = "xp"
            override fun getMaxStack() = 1
            override fun isDefault() = false
            override fun getType(): HudObjectType<*> = error("unused")
            override fun tick() = 1L
            override fun frameType() = Popup.FrameType.LOCAL
            override fun show(reason: UpdateEvent, player: HudPlayer): PopupUpdater? = null
        }
        override fun parent() = popup
        override fun isUnique() = unique
        override fun markedAsRemoval() = removed
        override fun push() = false
        override fun getIndex(): Int { beforeIndex(); return position }
        override fun setIndex(index: Int) { position = index }
        override fun getMaxIndex() = 0
        override fun available() = true
        override fun alwaysCheckCondition() = false
        override fun remove() { removed = true }
        override fun canSave() = true
        override fun getUUID() = id
        override fun getSortType() = PopupSortType.LAST
        override fun getKey() = id
        override fun next(): List<WidthComponent> { renders++; return emptyList() }
        override fun name() = label
        override fun getPriority() = priorityValue
        override fun setPriority(priority: Int) { priorityValue = priority }
        override fun compareTo(other: PopupIterator) = position.compareTo(other.index)
    }

    @Test fun registrationPublishesOnlyAnOccupiedGroup() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        val entering = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val iterator = Iterator(beforeIndex = { entering.countDown(); check(resume.await(5, TimeUnit.SECONDS)) })
        Executors.newSingleThreadExecutor().use { executor ->
            val task = executor.submit<PopupIteratorGroup?> { PopupGroupRegistry.attach(groups, "xp", iterator) }
            assertTrue(entering.await(5, TimeUnit.SECONDS))
            try { assertFalse(groups.containsKey("xp")) } finally { resume.countDown() }
            val attached = task.get(5, TimeUnit.SECONDS)
            assertSame(groups["xp"], attached)
            assertTrue(PopupGroupRegistry.update(groups,"xp",groups.getValue("xp"),iterator) {})
        }
    }

    @Test fun emptyRenderKeepsLivePopupAndQueuedReplacement() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        val iterator = Iterator()
        val group = assertNotNull(PopupGroupRegistry.attach(groups,"xp",iterator))
        assertTrue(PopupGroupRegistry.render(groups,"xp",group).isEmpty())
        assertSame(group,groups["xp"])
        assertEquals(1,iterator.renders)
    }

    @Test fun removedIteratorCannotBlockSameSlotReplacement() {
        val group = PopupIteratorGroupImpl()
        val first = Iterator(); group.addIterator(first); first.remove()
        val second = Iterator("pair"); second.index=0; group.addIterator(second)
        assertEquals(1,group.index)
        group.next()
        assertEquals(1,second.renders)
        assertFalse(group.containsIterator(first))
        assertTrue(group.containsIterator(second))
    }

    @Test fun removedQueuedIteratorIsNotKeptForever() {
        val group = PopupIteratorGroupImpl()
        val first = Iterator(); val queued = Iterator("pair")
        group.addIterator(first); group.addIterator(queued); queued.remove(); group.next()
        assertEquals(1,group.index)
    }

    @Test fun staleUpdaterCannotRemoveOrUpdateReplacementGroup() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        val first = Iterator(); val old = assertNotNull(PopupGroupRegistry.attach(groups,"xp",first))
        groups.remove("xp")
        val replacement = Iterator(); val current = assertNotNull(PopupGroupRegistry.attach(groups,"xp",replacement))
        assertFalse(PopupGroupRegistry.update(groups,"xp",old,first) { fail("Detached updater ran") })
        PopupGroupRegistry.remove(groups,"xp",old,first)
        assertSame(current,groups["xp"])
        assertTrue(PopupGroupRegistry.update(groups,"xp",current,replacement) {})
    }

    @Test fun uniqueRejectionDoesNotReturnAnAttachedIterator() {
        val groups = ConcurrentHashMap<String, PopupIteratorGroup>()
        assertNotNull(PopupGroupRegistry.attach(groups,"xp",Iterator(unique=true)))
        val rejected = Iterator(unique=true)
        assertNull(PopupGroupRegistry.attach(groups,"xp",rejected))
        assertTrue(rejected.removed)
        assertEquals(1,groups.getValue("xp").index)
    }
}
