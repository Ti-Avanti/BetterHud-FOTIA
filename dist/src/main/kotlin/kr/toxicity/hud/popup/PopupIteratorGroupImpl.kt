package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.popup.PopupIterator
import kr.toxicity.hud.api.popup.PopupIteratorGroup
import kr.toxicity.hud.api.popup.PopupSortType

class PopupIteratorGroupImpl : PopupIteratorGroup {
    // 索引会随推入和清理变化，不能用它作为 TreeSet 的元素身份。
    private val source = ArrayList<PopupIterator>()
    private val members = java.util.IdentityHashMap<PopupIterator, Boolean>()
    private var snapshot: List<PopupIterator>? = null

    override fun addIterator(iterator: PopupIterator) {
        synchronized(source) {
            source.toList().filter { it.markedAsRemoval() }.forEach(::removeLocked)
            if (iterator.markedAsRemoval() || members.containsKey(iterator)) return
            if (iterator.isUnique && source.any { it.name() == iterator.name() }) {
                iterator.remove()
                return
            }
            val indices = source.mapTo(HashSet()) { it.index }
            val index = if (iterator.index >= 0) iterator.index else when (iterator.sortType) {
                PopupSortType.FIRST -> 0
                PopupSortType.LAST -> generateSequence(0) { it + 1 }.first { it !in indices }
            }
            iterator.index = index
            if (index in indices) source.filter { it.index >= index }.forEach { it.index++ }
            if (iterator.index >= iterator.parent().maxStack && iterator.push()) {
                val shift = iterator.index - iterator.parent().maxStack + 1
                source.filter { it.priority < 0 }.forEach { it.index -= shift }
                val displaced = source.filter { it.index < 0 }
                displaced.forEach { members.remove(it) }
                source.removeIf { !members.containsKey(it) }
                snapshot = null
                displaced.forEach { it.remove() }
                iterator.index -= shift
            }
            members[iterator] = true
            snapshot = null
            source.add(iterator)
            source.sortBy { it.index }
        }
    }

    fun containsIterator(iterator: PopupIterator): Boolean = synchronized(source) {
        !iterator.markedAsRemoval() && members.containsKey(iterator)
    }

    fun removeIterator(iterator: PopupIterator) {
        synchronized(source) { removeLocked(iterator) }
    }

    private fun removeLocked(iterator: PopupIterator) {
        val position = source.indexOfFirst { it === iterator }
        if (position >= 0) {
            source.removeAt(position)
            members.remove(iterator)
            snapshot = null
            for (i in position until source.size) source[i].index--
        }
        iterator.remove()
    }

    override fun clear() {
        synchronized(source) {
            val removed = source.toList()
            source.clear()
            members.clear()
            snapshot = null
            removed.forEach { it.remove() }
        }
    }

    override fun next(): List<WidthComponent> {
        val result = ArrayList<WidthComponent>()
        val current = synchronized(source) { snapshot ?: source.toList().also { snapshot = it } }
        current.forEach { iterator ->
            if (!containsIterator(iterator)) {
                removeIterator(iterator)
                return@forEach
            }
            // 条件和占位符可能回调弹窗 API，不在集合锁内执行外部代码。
            val remove = when {
                iterator.markedAsRemoval() || iterator.index < 0 -> true
                iterator.index > iterator.maxIndex -> !iterator.canSave() || (iterator.alwaysCheckCondition() && !iterator.available())
                !iterator.available() -> true
                else -> {
                    val rendered = iterator.next()
                    if (containsIterator(iterator)) {
                        result.addAll(rendered)
                        if (iterator is PopupIteratorImpl) iterator.confirmAfterFrame(this, rendered)
                    }
                    false
                }
            }
            if (remove) removeIterator(iterator)
        }
        return result
    }

    override fun contains(name: String): Boolean = synchronized(source) {
        source.any { !it.markedAsRemoval() && it.name() == name }
    }

    override fun getIndex(): Int = synchronized(source) { source.size }
}
