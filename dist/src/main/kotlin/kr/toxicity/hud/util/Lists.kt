package kr.toxicity.hud.util

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

fun <T> List<T>.split(splitSize: Int): List<List<T>> {
    val result = ArrayList<List<T>>()
    var index = 0
    while (index < size) {
        val subList = subList(index, (index + splitSize).coerceAtMost(size))
        if (subList.isNotEmpty()) result += subList
        index += splitSize
    }
    return result
}

fun <T> Collection<T>.forEachAsync(block: (T) -> Unit) {
    toList().forEachAsync(block)
}

fun <T> MutableCollection<T>.removeIfSync(block: (T) -> Boolean) {
    synchronized(this) {
        val iterator = iterator()
        while (iterator.hasNext()) {
            if (block(iterator.next())) iterator.remove()
        }
    }
}


fun <T> List<T>.forEachAsync(block: (T) -> Unit) {
    forEachAsync({ it }, block)
}
fun <T> List<T>.forEachAsync(multiplier: (Int) -> Int, block: (T) -> Unit) {
    if (isEmpty()) return
    val workers = multiplier(HudWorkers.parallelism).coerceIn(1, minOf(size, HudWorkers.parallelism))
    if (workers == 1 || HudWorkers.inside.get() == true) {
        forEach(block)
        return
    }
    val stride = (size + workers - 1) / workers
    val tasks = indices.step(stride).map { start ->
        CompletableFuture.runAsync({
            HudWorkers.inside.set(true)
            try {
                for (index in start until minOf(start + stride, size)) block(this[index])
            } finally {
                HudWorkers.inside.remove()
            }
        }, HudWorkers.pool)
    }
    CompletableFuture.allOf(*tasks.toTypedArray()).join()
}

private object HudWorkers {
    val parallelism = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    val inside = ThreadLocal<Boolean>()
    private val next = AtomicInteger()
    val pool = (Executors.newFixedThreadPool(parallelism) { work ->
        Thread(work, "BetterHud-Worker-${next.incrementAndGet()}").apply { isDaemon = true }
    } as java.util.concurrent.ThreadPoolExecutor).apply {
        setKeepAliveTime(30, java.util.concurrent.TimeUnit.SECONDS)
        allowCoreThreadTimeOut(true)
    }
}

internal fun shutdownHudWorkers() {
    HudWorkers.pool.shutdown()
}
