package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalServerManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val manager = LocalServerManager()

    @Test
    fun `weak tiers get the entry-phone server preset`() {
        val props = manager.serverProperties(PerformanceTier.POTATO, 99, "Kryon\r\nServer")
        assertTrue(props.contains("view-distance=4"))
        assertTrue(props.contains("simulation-distance=5"))
        assertTrue(props.contains("sync-chunk-writes=false"))
        assertTrue(props.contains("online-mode=false"))
        assertTrue(props.contains("server-port=25565"))
        // Max players is clamped to a sane range, not the caller's raw number.
        assertTrue(props.contains("max-players=20"))
        // Motd is sanitized: CR/LF injection into properties is blocked.
        assertFalse(props.contains("\r"))
        assertFalse(props.contains("Kryon\n"))
        assertTrue(props.contains("motd=Kryon Server"))
    }

    @Test
    fun `balanced tier opens the view distance for mid phones`() {
        val props = manager.serverProperties(PerformanceTier.BALANCED, 8, "My Server")
        assertTrue(props.contains("view-distance=6"))
        assertTrue(props.contains("max-players=8"))
    }

    @Test
    fun `server heap scales with RAM and the modern worldgen floor`() {
        // "Modern" = MC 1.18+, whose worldgen is markedly hungrier.
        assertEquals(256, manager.serverHeapMb(2000, "1.16.5"))
        assertEquals(384, manager.serverHeapMb(2000, "1.21.1"))
        assertEquals(384, manager.serverHeapMb(4000, "1.16.5"))
        assertEquals(512, manager.serverHeapMb(4000, "1.21.1"))
        assertEquals(768, manager.serverHeapMb(6000, "1.21.1"))
    }

    @Test
    fun `weak devices get SerialGC C1-only server args, stronger devices G1`() {
        val weak = manager.serverJvmArgs(384, weakDevice = true)
        assertTrue(weak.contains("-Xmx384M"))
        assertTrue(weak.contains("-XX:+UseSerialGC"))
        assertTrue(weak.contains("-XX:TieredStopAtLevel=1"))
        assertTrue(weak.contains("-Djava.awt.headless=true"))

        val strong = manager.serverJvmArgs(768, weakDevice = false)
        assertTrue(strong.contains("-Xmx768M"))
        assertTrue(strong.contains("-XX:+UseG1GC"))
        assertFalse(strong.contains("-XX:TieredStopAtLevel=1"))
    }

    @Test
    fun `sha1 matches the known digest for a simple file`() {
        val file = tempFolder.newFile("sha1-vector.txt")
        file.writeText("abc")
        // Well-known SHA-1 of "abc".
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", manager.sha1Of(file))
    }

    @Test
    fun `world copy never clobbers an existing server world`() {
        val instanceDir = tempFolder.newFolder("instance")
        val saves = File(instanceDir, "saves").apply { mkdirs() }
        val world = File(saves, "MyWorld").apply { mkdirs() }
        File(world, "level.dat").writeBytes(byteArrayOf(1, 2, 3))

        val serverDir = tempFolder.newFolder("server")
        assertEquals("MyWorld", manager.copyLatestWorld(instanceDir, serverDir))
        assertTrue(File(serverDir, "world/level.dat").isFile)

        // Second copy is a no-op: the server world already exists.
        assertEquals(null, manager.copyLatestWorld(instanceDir, serverDir))
    }

    @Test
    fun `eula writer emits the accepted flag`() {
        val serverDir = tempFolder.newFolder("eula-server")
        manager.writeEula(serverDir)
        assertTrue(File(serverDir, "eula.txt").readText().contains("eula=true"))
    }
}
