package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.MinecraftInstance
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Portable, user-initiated backups of a complete Kryon profile.
 *
 * The archive deliberately uses the existing on-disk files instead of introducing a
 * second profile schema. `kryon.json` supplies the Minecraft version/loader/settings;
 * restore creates a fresh id and writes a fresh metadata file. Account tokens, shared
 * Minecraft libraries, JREs, renderer packs and logs are never part of this backup.
 *
 * Export writes and verifies a temporary ZIP before moving it to the destination. Restore
 * only ever writes into a newly-created profile; an existing profile is never a target.
 */
class InstanceBackupManager(private val instancesRootDir: File) {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val META_FILE = "kryon.json"
        private const val MAX_RESTORE_ENTRIES = 20_000
        private const val MAX_RESTORE_BYTES = 8L * 1024L * 1024L * 1024L

        private val PORTABLE_DIRECTORIES = setOf(
            "saves",
            "mods",
            "config",
            "resourcepacks",
            "shaderpacks",
            "modpacks"
        )
        private val PORTABLE_FILES = setOf(
            "options.txt",
            "tracked_resources.json",
            "servers.dat"
        )
    }

    /** Write a verified ZIP containing the portable files of [instance]. */
    fun exportInstance(instance: MinecraftInstance, destination: File) {
        val source = instanceDir(instance.id)
        require(source.isDirectory) { "Profile directory does not exist" }
        require(File(source, META_FILE).isFile) { "Profile metadata is missing" }
        require(!destination.exists()) { "Refusing to overwrite an existing backup: ${destination.name}" }
        destination.absoluteFile.parentFile?.mkdirs()

        val temp = File(
            destination.absoluteFile.parentFile,
            ".${destination.name}.${System.nanoTime()}.tmp"
        )
        try {
            val files = portableFiles(source)
            require(files.any { it.name == META_FILE }) { "Profile metadata is missing" }
            require(files.size > 1) { "There is no profile data to back up" }
            ZipOutputStream(temp.outputStream().buffered()).use { zip ->
                files.forEach { file ->
                    val entryName = file.relativeTo(source).path.replace(File.separatorChar, '/')
                    zip.putNextEntry(ZipEntry(entryName))
                    file.inputStream().buffered().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            verifyArchive(temp)
            // No REPLACE_EXISTING: a chosen existing file must never be silently replaced.
            Files.move(temp.toPath(), destination.absoluteFile.toPath())
        } catch (error: Throwable) {
            runCatching { temp.delete() }
            throw error
        }
    }

    /**
     * Restore [archive] as a new profile and return its newly-created metadata.
     * Existing profiles, including worlds with the same name, are left untouched.
     */
    fun restoreInstance(archive: File): MinecraftInstance {
        require(archive.isFile) { "Backup file does not exist" }
        val original = readMetadata(archive)
        val manager = InstanceManager(instancesRootDir)
        val created = manager.createInstance(
            name = original.name.trim().ifEmpty { "Restored ${original.minecraftVersion}" },
            minecraftVersion = original.minecraftVersion,
            modLoader = original.modLoader,
            loaderVersion = original.loaderVersion,
            settings = original.settings
        )
        val restored = created.copy(lastPlayedEpochMs = original.lastPlayedEpochMs)
        try {
            extractPortableFiles(archive, manager.instanceDir(created.id))
            manager.saveInstance(restored)
            return restored
        } catch (error: Throwable) {
            // The target did not exist before this call. Removing only that new directory
            // is safe and prevents a failed restore from looking like a usable profile.
            runCatching { manager.deleteInstance(created.id) }
            throw error
        }
    }

    private fun instanceDir(id: String): File {
        require(id.isNotBlank() && id == File(id).name && id != "." && id != "..") {
            "Invalid profile id"
        }
        return File(instancesRootDir, id)
    }

    private fun portableFiles(source: File): List<File> {
        val files = mutableListOf<File>()
        source.listFiles().orEmpty().forEach { child ->
            when {
                child.name == META_FILE && child.isFile -> files += child
                child.isFile && child.name in PORTABLE_FILES -> files += child
                child.isDirectory && child.name in PORTABLE_DIRECTORIES -> {
                    child.walkTopDown()
                        .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                        .forEach { files += it }
                }
            }
        }
        return files.sortedBy { it.relativeTo(source).path }
    }

    private fun readMetadata(archive: File): MinecraftInstance {
        try {
            ZipFile(archive).use { zip ->
                val entry = zip.getEntry(META_FILE)
                    ?: throw IOException("This is not a Kryon profile backup")
                val text = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                return json.decodeFromString<MinecraftInstance>(text)
            }
        } catch (error: IOException) {
            throw error
        } catch (error: Exception) {
            throw IOException("Backup metadata is invalid: ${error.message}", error)
        }
    }

    private fun verifyArchive(archive: File) {
        ZipFile(archive).use { zip ->
            require(zip.getEntry(META_FILE) != null) { "Backup metadata is missing" }
            val buffer = ByteArray(64 * 1024)
            val entries = zip.entries()
            var count = 0
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                count++
                zip.getInputStream(entry).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                    }
                }
            }
            require(count > 1) { "Backup contains no profile data" }
        }
    }

    private fun extractPortableFiles(archive: File, target: File) {
        val targetPath = target.canonicalFile.toPath()
        val seen = mutableSetOf<String>()
        var totalBytes = 0L
        var entryCount = 0
        var fileEntries = 0
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                entryCount++
                require(entryCount <= MAX_RESTORE_ENTRIES) { "Backup has too many entries" }
                if (entry.name == META_FILE) continue
                val entryName = if (entry.isDirectory) entry.name.trimEnd('/') else entry.name
                require(isPortableEntry(entryName, entry.isDirectory)) {
                    "Backup contains a non-profile path: ${entry.name}"
                }
                require(!seen.contains(entryName)) { "Backup contains duplicate entries" }
                seen += entryName

                val destination = File(target, entryName).canonicalFile
                require(destination.toPath().startsWith(targetPath)) {
                    "Backup entry escapes the restore directory"
                }
                if (entry.isDirectory) {
                    destination.mkdirs()
                    continue
                }
                destination.parentFile?.mkdirs()
                fileEntries++
                val copied = zip.getInputStream(entry).use { input ->
                    destination.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copiedHere = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            copiedHere += read
                            require(copiedHere <= MAX_RESTORE_BYTES - totalBytes) {
                                "Backup is too large to restore safely"
                            }
                            output.write(buffer, 0, read)
                        }
                        copiedHere
                    }
                }
                totalBytes += copied
                require(totalBytes <= MAX_RESTORE_BYTES) { "Backup is too large to restore safely" }
            }
        }
        require(fileEntries > 0) { "Backup contains no profile data" }
    }

    private fun isPortableEntry(name: String, isDirectory: Boolean): Boolean {
        if (name.isBlank() || name.startsWith('/') || name.contains('\\')) return false
        val parts = name.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return false
        return when (parts.first()) {
            in PORTABLE_DIRECTORIES -> if (isDirectory) parts.size >= 1 else parts.size > 1
            else -> !isDirectory && parts.size == 1 && parts.first() in PORTABLE_FILES
        }
    }
}
