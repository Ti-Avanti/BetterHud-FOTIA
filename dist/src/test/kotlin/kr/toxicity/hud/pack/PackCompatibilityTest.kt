package kr.toxicity.hud.pack

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kr.toxicity.hud.api.version.MinecraftVersion

class PackCompatibilityTest {
    @Test
    fun native263FormatRetainsItsMinorVersionAfterRoundTrip() {
        val version = PackMeta.VersionFormat(97, 1)
        val pack = PackMeta(PackMeta.Pack(97, "compatibility", PackMeta.VersionRange(9, 97),
            PackMeta.VersionFormat(9), version), PackMeta.Overlay(listOf(
            PackMeta.OverlayEntry(PackMeta.VersionRange(97, 97), "betterhud_26_3", version, version))))
        val encoded = pack.toByteArray()
        assertTrue(encoded.decodeToString().contains("[97,1]"))
        val decoded = PackMeta.from(encoded)
        assertEquals(version, decoded.pack.maxFormat)
        assertEquals(version, decoded.overlays!!.entries.single().minFormat)
    }

    @Test
    fun eachClientUsesItsNativeTextProgram() {
        val previous = mapOf(34 to PackOverlay.V1_21_2, 42 to PackOverlay.V1_21_2,
            46 to PackOverlay.V1_21_4, 55 to PackOverlay.V1_21_4,
            64 to PackOverlay.V1_21_6, 69 to PackOverlay.V1_21_6, 75 to PackOverlay.V1_21_6,
            84 to PackOverlay.V26_1, 87 to PackOverlay.V26_1, 88 to PackOverlay.V26_2, 97 to PackOverlay.V26_3)
        previous.forEach { (format, expected) ->
            assertEquals(listOf(expected), PackOverlay.entries.filter { format in it.minVersion..it.maxVersion })
        }
        assertFalse(97 in PackOverlay.V26_1.minVersion..PackOverlay.V26_1.maxVersion)
        assertEquals("rendertype_text", PackOverlay.V1_21_6.shaderCoreName)
        assertEquals("text", PackOverlay.V26_2.shaderCoreName)
        assertEquals(1, PackOverlay.V26_3.minMinorVersion)
    }

    @Test
    fun releaseVersionsRemainComparableAcrossNumberingChange() {
        assertTrue(MinecraftVersion.V1_21_11 < MinecraftVersion.V26_1)
        assertTrue(MinecraftVersion.V26_1_2 < MinecraftVersion.V26_2)
        assertTrue(MinecraftVersion.V26_2 < MinecraftVersion.V26_3)
        assertEquals(MinecraftVersion.V26_3, MinecraftVersion.of("26.3"))
    }

    @Test
    fun folderRestoresAllReplacedEntriesOnPublicationFailure() {
        val dir = Files.createTempDirectory("hud-publish")
        try {
            val pack = PackFolder(dir)
            val old = dir.resolve("pack.mcmeta")
            Files.writeString(old, "last good")
            Files.createDirectories(dir.resolve("blocked"))
            val updates = linkedMapOf(
                "pack.mcmeta" to "updated".toByteArray(),
                "new.dat" to "new".toByteArray(),
                "blocked" to "cannot replace directory".toByteArray()
            )
            assertFailsWith<IllegalArgumentException> { pack.publish(updates, false, "hud", false) }
            assertEquals("last good", Files.readString(old))
            assertFalse(Files.exists(dir.resolve("new.dat")))
            assertTrue(Files.isDirectory(dir.resolve("blocked")))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun folderChecksActualBytesAndPreservesSharedFiles() {
        val dir = Files.createTempDirectory("hud-shared")
        try {
            val pack = PackFolder(dir)
            val entries = mapOf("assets/hud/a.json" to "abc".toByteArray())
            val extra = dir.resolve("other.txt")
            Files.writeString(extra, "external")
            pack.publish(entries, false, "hud", false)
            assertTrue(pack.matches(entries))
            Files.writeString(dir.resolve("assets/hud/a.json"), "xyz")
            assertFalse(pack.matches(entries))
            pack.publish(entries, false, "hud", false)
            assertTrue(pack.matches(entries))
            assertEquals("external", Files.readString(extra))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
