package kr.toxicity.hud.pack

import kr.toxicity.hud.util.DATA_FOLDER
import kr.toxicity.hud.util.subFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat

/** Publish the hash only after the complete output is available to pack consumers. */
internal class PackBuildCache(target: File, files: Map<String, ByteArray>, option: Boolean) {
    private val destination = target.toPath().toAbsolutePath().normalize()
    private val marker = DATA_FOLDER.subFolder(".cache").toPath().resolve("pack-build-sha256.txt")
    private val hash: String

    init {
        val digest = MessageDigest.getInstance("SHA-256")
        val length = ByteBuffer.allocate(Int.SIZE_BYTES)
        fun field(bytes: ByteArray) {
            length.clear()
            length.putInt(bytes.size)
            digest.update(length.array())
            digest.update(bytes)
        }
        field(destination.toString().toByteArray())
        field(option.toString().toByteArray())
        for ((path, bytes) in files.toSortedMap()) {
            field(path.toByteArray())
            field(bytes)
        }
        hash = HexFormat.of().formatHex(digest.digest())
    }

    fun current() = Files.exists(destination) && Files.isRegularFile(marker) && Files.readString(marker) == hash

    fun matchesZip(previous: PackUUID?): Boolean {
        if (previous == null || !Files.isRegularFile(destination)) return false
        val digest = MessageDigest.getInstance("SHA-1")
        Files.newInputStream(destination).buffered().use { stream ->
            java.security.DigestInputStream(stream, digest).transferTo(java.io.OutputStream.nullOutputStream())
        }
        return digest.digest().contentEquals(previous.digest)
    }

    fun commit() = replace(marker) { Files.writeString(it, hash) }

    fun replaceAtomically(write: (Path) -> Unit) = replace(destination, write)

    private fun replace(path: Path, write: (Path) -> Unit) {
        Files.createDirectories(path.parent)
        val staging = Files.createTempFile(path.parent, ".betterhud-", ".tmp")
        try {
            write(staging)
            try {
                Files.move(staging, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(staging, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(staging)
        }
    }
}
