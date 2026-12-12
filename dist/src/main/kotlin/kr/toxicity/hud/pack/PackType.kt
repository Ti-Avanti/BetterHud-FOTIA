package kr.toxicity.hud.pack

import kr.toxicity.hud.manager.ConfigManagerImpl
import kr.toxicity.hud.util.DATA_FOLDER
import kr.toxicity.hud.util.info
import java.io.File
import java.math.BigDecimal
import java.math.BigInteger
import java.nio.file.Files
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.text.DecimalFormat
import java.time.LocalDateTime
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class PackType {
    FOLDER {
        override fun generate(byteMap: Map<String, ByteArray>, force: Boolean): File {
            require(byteMap["pack.mcmeta"]?.isNotEmpty() == true) { "Missing pack.mcmeta" }
            val file = File(DATA_FOLDER.parentFile, ConfigManagerImpl.buildFolderLocation)
            val cache = PackBuildCache(file, byteMap, ConfigManagerImpl.clearBuildFolder)
            val folder = PackFolder(file.toPath())
            if (ConfigManagerImpl.clearBuildFolder) {
                val root = file.toPath().toAbsolutePath().normalize()
                require(!DATA_FOLDER.toPath().toAbsolutePath().normalize().startsWith(root)) {
                    "The build folder cannot contain BetterHud's configuration."
                }
            }
            if (force || !cache.current() || !folder.matches(byteMap)) {
                folder.publish(byteMap, ConfigManagerImpl.clearBuildFolder, ConfigManagerImpl.namespace, force)
                cache.commit()
                info("File packed: ${byteMap.values.sumOf { it.size.toLong() }.mbFormat()}")
            }
            if (PackUploader.stop()) info("Resource pack host is stopped.")
            return file
        }
    },
    ZIP {
        override fun generate(byteMap: Map<String, ByteArray>, force: Boolean): File {
            val file = File(DATA_FOLDER.parentFile, "${ConfigManagerImpl.buildFolderLocation}.zip")
            val cache = PackBuildCache(file, byteMap, ConfigManagerImpl.enableProtection)
            require(byteMap["pack.mcmeta"]?.isNotEmpty() == true) { "Missing pack.mcmeta" }
            if (force || !cache.current() || !cache.matchesZip(PackUUID.previous)) {
                val digest = MessageDigest.getInstance("SHA-1")
                cache.replaceAtomically { staging ->
                    Files.newOutputStream(staging).buffered()
                        .let { DigestOutputStream(it, digest) }
                        .let { ZipOutputStream(it) }
                        .use { zip ->
                            zip.setComment("BetterHud's resource pack.")
                            zip.setLevel(Deflater.BEST_COMPRESSION)
                            byteMap.forEach {
                                val entry = ZipEntry(it.key).apply { setTimeLocal(ZIP_TIMESTAMP) }
                                zip.putNextEntry(entry)
                                zip.write(it.value)
                                zip.closeEntry()
                                if (ConfigManagerImpl.enableProtection) {
                                    entry.crc = it.value.size.toLong()
                                    entry.size = BigInteger(1, it.value).mod(BigInteger.valueOf(Long.MAX_VALUE)).toLong()
                                }
                            }
                        }
                    java.util.zip.ZipFile(staging.toFile()).use { zip ->
                        check(zip.size() == byteMap.size && zip.getEntry("pack.mcmeta") != null) { "Incomplete ZIP" }
                    }
                }
                info("Zip packed: ${file.length().mbFormat()}")
                PackUUID.from(digest).apply {
                    save()
                    cache.commit()
                }
            } else {
                PackUUID.previous
            }?.let { uuid ->
                if (ConfigManagerImpl.enableSelfHost) {
                    PackUploader.upload(uuid, file.inputStream().buffered().use {
                        it.readAllBytes()
                    })
                } else if (PackUploader.stop()) info("Resource pack host is stopped.")
            }
            return file
        }
    },
    NONE {
        override fun generate(byteMap: Map<String, ByteArray>, force: Boolean): File? {
            if (PackUploader.stop()) info("Resource pack host is stopped.")
            return null
        }
    },
    ;
    companion object {
        private val decimal = DecimalFormat("#,###.###")

        private fun Long.mbFormat(): String {
            return "${decimal.format(BigDecimal("$this.000") / BigDecimal("1048576.000"))}MB"
        }

        private val ZIP_TIMESTAMP = LocalDateTime.of(1980, 1, 2, 0, 0)

    }

    fun generate(byteMap: Map<String, ByteArray>) = generate(byteMap, false)
    abstract fun generate(byteMap: Map<String, ByteArray>, force: Boolean): File?
}