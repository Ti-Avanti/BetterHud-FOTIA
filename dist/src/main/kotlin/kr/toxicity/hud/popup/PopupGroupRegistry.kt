package kr.toxicity.hud.popup

import kr.toxicity.hud.api.component.WidthComponent
import kr.toxicity.hud.api.popup.PopupIterator
import kr.toxicity.hud.api.popup.PopupIteratorGroup

/** 按组名串行提交注册和清理，渲染计算不占用映射表的写锁。 */
internal object PopupGroupRegistry {
    fun attach(groups: MutableMap<String, PopupIteratorGroup>, name: String, iterator: PopupIterator): PopupIteratorGroup? {
        var attached: PopupIteratorGroup? = null
        groups.compute(name) { _, current ->
            val group = current ?: PopupIteratorGroupImpl()
            group.addIterator(iterator)
            if (contains(group, iterator)) attached = group
            if (group.index == 0) null else group
        }
        if (attached == null) iterator.remove()
        return attached
    }

    private fun contains(group: PopupIteratorGroup, iterator: PopupIterator): Boolean =
        !iterator.markedAsRemoval() && if (group is PopupIteratorGroupImpl) group.containsIterator(iterator)
        else group.contains(iterator.name())

    fun update(groups: MutableMap<String, PopupIteratorGroup>, name: String, expected: PopupIteratorGroup,
               iterator: PopupIterator, action: () -> Unit): Boolean {
        var active = false
        groups.computeIfPresent(name) { _, current ->
            if (current === expected && contains(current, iterator)) {
                action()
                active = true
            }
            current
        }
        return active
    }

    fun remove(groups: MutableMap<String, PopupIteratorGroup>, name: String, expected: PopupIteratorGroup, iterator: PopupIterator) {
        if (expected is PopupIteratorGroupImpl) expected.removeIterator(iterator) else iterator.remove()
        clean(groups, name, expected)
    }

    fun render(groups: MutableMap<String, PopupIteratorGroup>, name: String, expected: PopupIteratorGroup): List<WidthComponent> {
        if (groups[name] !== expected) return emptyList()
        val result = expected.next()
        val current = groups[name] === expected
        // 暂时没有组件不等于组已为空；排队的迭代器必须继续保留。
        if (expected.index == 0) clean(groups, name, expected)
        return if (current) result else emptyList()
    }

    private fun clean(groups: MutableMap<String, PopupIteratorGroup>, name: String, expected: PopupIteratorGroup) {
        groups.computeIfPresent(name) { _, current ->
            if (current === expected && current.index == 0) null else current
        }
    }
}
