package kr.toxicity.hud.pack

import kr.toxicity.hud.manager.ConfigManagerImpl
import kr.toxicity.hud.pack.optimization.PackOptimization
import kr.toxicity.hud.util.*
import kr.toxicity.hud.util.forEach
import java.io.File
import java.util.*
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

object PackGenerator {
    private val tasks = TreeMap<String, PackFile>()

    fun generate(): Map<String, ByteArray> {
        return try {
            var meta = PackMeta.default
            ConfigManagerImpl.mergeOtherFolders.forEach {
                val mergeTarget = File(DATA_FOLDER.parentFile, it)
                when {
                    mergeTarget.isDirectory -> mergeFolder(mergeTarget) { subMeta ->
                        meta += subMeta
                    }
                    mergeTarget.extension.equals("zip", ignoreCase = true) -> mergeZip(mergeTarget) { subMeta ->
                        meta += subMeta
                    }
                }
            }
            PackOverlay.entries.forEach {
                it.loadAssets()
            }
            addTask(listOf("pack.mcmeta")) {
                meta.toByteArray()
            }
            BOOTSTRAP.resource("icon.png")?.buffered()?.use {
                val read = it.readAllBytes()
                addTask(listOf("pack.png")) {
                    read
                }
            }
            TreeMap<String, ByteArray>().apply {
                tasks.values.forEachAsync {
                    val get = it()
                    synchronized(this) {
                        put(it.path, get)
                    }
                }
                PackOptimization.optimize(this, tasks.values.asSequence().filter { it.generatedFontPage }.map { it.path })
            }
        } finally {
            clear()
        }
    }

    fun clear() = synchronized(tasks) { tasks.clear() }

    private fun mergeFolder(mergeTarget: File, metaBlock: (PackMeta) -> Unit) {
        val mergeLength = mergeTarget.path.length + 1
        fun addFile(target: File) {
            if (target.isDirectory) target.forEach { t ->
                addFile(t)
            } else {
                addTask(target.path.substring(mergeLength).split(File.separatorChar)) {
                    target.inputStream().buffered().use { stream ->
                        stream.readAllBytes()
                    }
                }
            }
        }
        mergeTarget.forEach { target ->
            if (target.name == "pack.mcmeta") {
                metaBlock(target.toMcmeta())
            } else addFile(target)
        }
    }

    private fun mergeZip(mergeTarget: File, metaBlock: (PackMeta) -> Unit) {
        java.util.zip.ZipFile(mergeTarget).use { require(it.size() > 0) { "Empty pack: $mergeTarget" } }
        ZipInputStream(mergeTarget.inputStream().buffered()).use {
            var entry: ZipEntry?
            do {
                entry = it.nextEntry
                entry?.let { e ->
                    if (e.isDirectory) return@let
                    val read = it.readAllBytes()
                    if (e.name == "pack.mcmeta") {
                        metaBlock(read.toMcmeta())
                    } else {
                        addTask(e.name.split("[/,\\\\]".toRegex())) {
                            read
                        }
                    }
                    it.closeEntry()
                }
            } while (entry != null)
        }
    }

    fun addTask(dir: Iterable<String>, byteArray: () -> ByteArray) = register(dir, false, byteArray)

    internal fun addGlyphPage(dir: List<String>, page: kr.toxicity.hud.pack.optimization.FontPageCache.Page) {
        val meta = dir.joinToString("/") + ".mcmeta"
        addTask(dir) { page.encode(PackOptimization.compactPages && meta !in tasks) }
    }

    fun addFontPage(dir: Iterable<String>, byteArray: () -> ByteArray) = register(dir, true, byteArray)

    private fun register(dir: Iterable<String>, fontPage: Boolean, byteArray: () -> ByteArray) {
        val str = dir.joinToString("/")
        synchronized(tasks) {
            tasks.computeIfAbsent(str) {
                PackFile(str, byteArray, fontPage)
            }
        }
    }
}
