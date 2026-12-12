package kr.toxicity.hud.pack

import kr.toxicity.hud.util.forEachAsync
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** 先写入同卷临时目录，再逐文件替换。共享输出目录中的无关文件遵循原清理选项。 */
internal class PackFolder(root: Path) {
    private val root = root.toAbsolutePath().normalize()

    private fun target(name: String): Path {
        val file = root.resolve(name).normalize()
        require(file.startsWith(root) && file != root) { "Invalid pack entry: $name" }
        var check = file
        while (check != root) {
            require(!Files.isSymbolicLink(check)) { "Symbolic link in pack path: $name" }
            check = check.parent
        }
        return file
    }

    private fun identical(file: Path, data: ByteArray) = Files.isRegularFile(file) &&
        Files.size(file) == data.size.toLong() && Files.readAllBytes(file).contentEquals(data)

    fun matches(entries: Map<String, ByteArray>) = entries.all { (name, bytes) -> identical(target(name), bytes) }

    fun publish(entries: Map<String, ByteArray>, clear: Boolean, namespace: String, force: Boolean) {
        Files.createDirectories(root)
        val targets = entries.mapKeys { target(it.key) }
        require(targets.size == entries.size) { "Duplicate pack paths" }
        val updates = targets.filter { (path, data) -> force || !identical(path, data) }
        val stale = if (clear) Files.walk(root).use { files ->
            files.filter { Files.isRegularFile(it) && !Files.isSymbolicLink(it) && it !in targets &&
                !it.startsWith(root.resolve("assets").resolve(namespace)) }.toList()
        } else emptyList()
        val staging = Files.createTempDirectory(root.parent, ".betterhud-build-")
        val pending = staging.resolve("new")
        val backup = staging.resolve("old")
        val applied = mutableListOf<Path>()
        var recoverable = true
        try {
            updates.entries.forEachAsync { (path, data) ->
                val staged = pending.resolve(root.relativize(path))
                Files.createDirectories(staged.parent)
                Files.write(staged, data)
            }
            for (file in updates.keys + stale) {
                val relative = root.relativize(file)
                Files.createDirectories(file.parent)
                if (Files.exists(file)) {
                    require(Files.isRegularFile(file)) { "Invalid file destination: $file" }
                    val old = backup.resolve(relative)
                    Files.createDirectories(old.parent)
                    Files.move(file, old)
                }
                applied.add(file)
                if (file in updates) Files.move(pending.resolve(relative), file)
            }
        } catch (failure: Throwable) {
            for (file in applied.asReversed()) {
                try {
                    val old = backup.resolve(root.relativize(file))
                    if (Files.exists(old)) Files.move(old, file, REPLACE_EXISTING)
                    else Files.deleteIfExists(file)
                } catch (restore: Exception) {
                    recoverable = false
                    failure.addSuppressed(restore)
                }
            }
            throw failure
        } finally {
            if (recoverable) staging.toFile().deleteRecursively()
        }
    }
}
