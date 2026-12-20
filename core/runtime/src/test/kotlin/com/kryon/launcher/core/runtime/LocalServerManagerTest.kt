package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalServerManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val manager = LocalServerManager()

    @Test
    fun `weak tiers get the entry-phone server preset`() {
        val props = manager.serverProperties(PerformanceTier.POTATO, 99, "Kryon\r\nServer", "deadbeef")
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
        // RCON is the launcher's control channel now (no stdin — the JVM runs
        // in-process inside :server): enabled, loopback port, session password.
        assertTrue(props.contains("enable-rcon=true"))
        assertTrue(props.contains("rcon.port=25575"))
        assertTrue(props.contains("rcon.password=deadbeef"))
    }

    @Test
    fun `balanced tier opens the view distance for mid phones`() {
        val props = manager.serverProperties(PerformanceTier.BALANCED, 8, "My Server", "cafe")
        assertTrue(props.contains("view-distance=6"))
        assertTrue(props.contains("max-players=8"))
    }

    @Test
    fun `rcon password round-trips through the device-private file`() {
        val serverDir = tempFolder.newFolder("server")
        val password = manager.newRconPassword()
        assertEquals(32, password.length)
        assertTrue(password.all { it in "0123456789abcdef" })
        assertNull(manager.readRconPassword(serverDir))
        manager.writeRconPassword(serverDir, password)
        assertEquals(password, manager.readRconPassword(serverDir))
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

        // Play-while-host CPU budget (SERVER_ARCHITECTURE §2.2): pool sizing is
        // capped, and IgnoreUnrecognizedVMOptions comes FIRST so a pre-8u191
        // Java 8 ignores ActiveProcessorCount instead of refusing to boot.
        assertTrue(weak.contains("-XX:ActiveProcessorCount=2"))
        assertEquals("-XX:+IgnoreUnrecognizedVMOptions", weak.first())

        val strong = manager.serverJvmArgs(768, weakDevice = false)
        assertTrue(strong.contains("-Xmx768M"))
        assertTrue(strong.contains("-XX:+UseG1GC"))
        assertFalse(strong.contains("-XX:TieredStopAtLevel=1"))

        // (cores − 2) clamped to [2, 6]: the client always keeps two cores,
        // big phones never over-provision the server.
        assertTrue(manager.serverJvmArgs(512, weakDevice = false, cpuCores = 8)
            .contains("-XX:ActiveProcessorCount=6"))
        assertTrue(manager.serverJvmArgs(512, weakDevice = false, cpuCores = 4)
            .contains("-XX:ActiveProcessorCount=2"))
        assertTrue(manager.serverJvmArgs(512, weakDevice = false, cpuCores = 16)
            .contains("-XX:ActiveProcessorCount=6"))
        assertTrue(manager.serverJvmArgs(512, weakDevice = false, cpuCores = 2)
            .contains("-XX:ActiveProcessorCount=2"))
    }

    @Test
    fun `co-run heap steps down one bracket when the client is already running`() {
        assertEquals(512, manager.coRunHeapMb(768))
        assertEquals(384, manager.coRunHeapMb(512))
        assertEquals(256, manager.coRunHeapMb(384))
        // Already at the floor: never below 256 MB.
        assertEquals(256, manager.coRunHeapMb(256))
        // Bands, not exact brackets: anything in [450, 700) steps to 384…
        assertEquals(384, manager.coRunHeapMb(640))
        // …and below the floor band passes through untouched.
        assertEquals(200, manager.coRunHeapMb(200))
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

    // ----------------------- KRYONSYNC / snapshots ----------------------

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fakeWorld(serverDir: File) {
        val worldDir = File(serverDir, "world").apply { mkdirs() }
        File(worldDir, "level.dat").writeBytes(ByteArray(64) { it.toByte() })
        File(worldDir, "region").apply { mkdirs() }
        File(File(worldDir, "region"), "r.0.0.mca").writeBytes(ByteArray(2048) { (it % 251).toByte() })
        File(worldDir, "session.lock").writeText("locked")
    }

    @Test
    fun `snapshots rotate to the newest five with verified hashes and no session lock`() {
        val serverDir = tempFolder.newFolder("server")
        fakeWorld(serverDir)

        repeat(6) { manager.createSnapshot(serverDir, "MyWorld", "1.21.1") }

        val manifest = manager.readSnapshotManifest(serverDir)
        assertEquals(5, manifest.snapshots.size)
        assertEquals("MyWorld", manifest.worldName)
        assertEquals("1.21.1", manifest.mcVersion)

        val zips = File(serverDir, "snapshots").listFiles { f -> f.name.endsWith(".zip") } ?: emptyArray()
        assertEquals(5, zips.size) // oldest rotated away with its manifest entry

        manifest.snapshots.forEach { entry ->
            val zip = File(File(serverDir, "snapshots"), entry.name)
            assertTrue("missing ${entry.name}", zip.isFile)
            assertEquals(entry.sha256, sha256Hex(zip))
            assertEquals(zip.length(), entry.sizeBytes)
        }
        // Strictly increasing timestamps keep the NEWEST first after rotation.
        for (i in 0 until manifest.snapshots.size - 1) {
            assertTrue(manifest.snapshots[i].createdMs > manifest.snapshots[i + 1].createdMs)
        }

        java.util.zip.ZipFile(File(File(serverDir, "snapshots"), manifest.snapshots[0].name)).use { zip ->
            assertNull(zip.getEntry("session.lock"))
            assertNotNull(zip.getEntry("level.dat"))
            assertNotNull(zip.getEntry("region/r.0.0.mca"))
        }
    }

    @Test
    fun `KRYONSYNC roundtrip serves verified manifests and refuses bad tokens`() {
        val serverDir = tempFolder.newFolder("sync-server")
        fakeWorld(serverDir)
        manager.createSnapshot(serverDir, "SyncWorld", "1.21.1")

        val token = "0123456789abcdef0123456789abcdef"
        val server = SnapshotServer(manager, serverDir, token, port = 0)
        val port = server.start() ?: error("ephemeral bind failed")
        try {
            // Wrong token is refused before anything is exposed.
            val bad = runCatching {
                manager.fetchSyncManifest("127.0.0.1", port, "wrongwrongwrongwrong")
            }
            assertTrue(bad.isFailure)
            assertTrue(
                "unexpected error: ${bad.exceptionOrNull()?.message}",
                bad.exceptionOrNull()?.message?.contains("rejected") == true
            )

            val manifest = manager.fetchSyncManifest("127.0.0.1", port, token)
            assertEquals(1, manifest.snapshots.size)
            assertEquals("SyncWorld", manifest.worldName)
            val entry = manifest.snapshots[0]

            // Clean download: bytes match the manifest hash.
            val dest = File(tempFolder.newFolder("dl"), entry.name)
            manager.downloadSyncSnapshot("127.0.0.1", port, token, entry.name, entry.sha256, dest)
            assertEquals(entry.sha256, sha256Hex(dest))

            // Corrupt/unknown expected hash → refused, nothing left on disk.
            val dest2 = File(tempFolder.newFolder("dl2"), entry.name)
            val corrupt = runCatching {
                manager.downloadSyncSnapshot(
                    "127.0.0.1", port, token, entry.name, "0".repeat(64), dest2
                )
            }
            assertTrue(corrupt.isFailure)
            assertFalse(dest2.exists())

            // Name-shape and manifest-membership guards (server + client side).
            assertNull(manager.knownSnapshotFile(serverDir, "../manifest.json"))
            assertNull(manager.knownSnapshotFile(serverDir, "manifest.json"))
            assertNull(manager.knownSnapshotFile(serverDir, "not-in-manifest.zip"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun `sync target parsing accepts the share format and rejects junk`() {
        val (host, port, token) =
            manager.parseSyncTarget("192.168.1.7:25566/0123456789abcdef0123456789abcdef")
        assertEquals("192.168.1.7", host)
        assertEquals(25566, port)
        assertEquals("0123456789abcdef0123456789abcdef", token)

        assertTrue(runCatching { manager.parseSyncTarget("192.168.1.7") }.isFailure)
        assertTrue(runCatching { manager.parseSyncTarget("192.168.1.7:25566/short") }.isFailure)
        assertTrue(runCatching { manager.parseSyncTarget("nocolon/0123456789abcdef0123456789abcdef") }.isFailure)
        assertTrue(runCatching { manager.parseSyncTarget("host:99999/0123456789abcdef0123456789abcdef") }.isFailure)
    }

    @Test
    fun `restore refuses zip-slip entries and cleans up the partial directory`() {
        val evil = File(tempFolder.newFolder(), "evil.zip")
        ZipOutputStream(evil.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../escape.txt"))
            zip.write("pwned".toByteArray())
            zip.closeEntry()
        }
        val saves = tempFolder.newFolder("saves")
        val failed = runCatching { manager.restoreSnapshotZip(evil, saves, "World") }
        assertTrue(failed.isFailure)
        assertFalse("zip-slip wrote outside the restore dir", File(saves, "escape.txt").exists())
        assertEquals(0, saves.listFiles()?.size ?: 0)
    }

    @Test
    fun `restore unpacks a clean snapshot into saves as a fresh world dir`() {
        val zip = File(tempFolder.newFolder(), "good.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("level.dat"))
            out.write(ByteArray(32) { 1 })
            out.closeEntry()
            out.putNextEntry(ZipEntry("region/r.0.0.mca"))
            out.write(ByteArray(64) { 2 })
            out.closeEntry()
        }
        val saves = tempFolder.newFolder("saves-good")
        val dir = manager.restoreSnapshotZip(zip, saves, "My World!")
        assertTrue(dir.name.startsWith("My World-sync-"))
        assertTrue(File(dir, "level.dat").isFile)
        assertTrue(File(dir, "region/r.0.0.mca").isFile)
        // A second restore never clobbers the first.
        val dir2 = manager.restoreSnapshotZip(zip, saves, "My World!")
        assertTrue(dir2 != dir)
        assertTrue(File(dir2, "level.dat").isFile)
    }
}
