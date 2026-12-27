package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ResourceKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class TrackedModRecord(
    val projectId: String,
    val slug: String,
    val fileName: String,
    val title: String,
    val versionNumber: String = "",
    val kind: ResourceKind = ResourceKind.MOD
)

class InstanceManager(private val instancesRootDir: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun listInstances(): List<MinecraftInstance> {
        if (!instancesRootDir.exists()) return emptyList()
        return instancesRootDir.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir ->
                val meta = File(dir, META_FILE)
                if (!meta.exists()) return@mapNotNull null
                runCatching { json.decodeFromString<MinecraftInstance>(meta.readText()) }.getOrNull()
            }
            ?.sortedByDescending { it.lastPlayedEpochMs }
            .orEmpty()
    }

    fun createInstance(
        name: String,
        minecraftVersion: String,
        modLoader: ModLoader,
        settings: InstanceSettings = InstanceSettings(),
        /** Loader version to record (a pack's pin); the launch path resolves its own today. */
        loaderVersion: String = ""
    ): MinecraftInstance {
        instancesRootDir.mkdirs()
        val safeSlug = name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "instance" }
        val id = "$safeSlug-${UUID.randomUUID().toString().take(6)}"
        val instanceDir = File(instancesRootDir, id)
        instanceDir.mkdirs()

        ResourceKind.entries.forEach { kind ->
            File(instanceDir, kind.folderName).mkdirs()
        }

        val instance = MinecraftInstance(
            id = id,
            name = name.trim().ifEmpty { "Minecraft $minecraftVersion" },
            minecraftVersion = minecraftVersion,
            modLoader = modLoader,
            loaderVersion = loaderVersion.trim(),
            settings = settings
        )
        saveInstance(instance)
        return instance
    }

    fun saveInstance(instance: MinecraftInstance) {
        val dir = instanceDir(instance.id)
        dir.mkdirs()
        val target = File(dir, META_FILE)
        AtomicFileWriter.writeText(
            target,
            json.encodeToString(instance.copy(settings = instance.settings.sanitized())),
            fsync = true
        )
    }

    /** Recursive on-disk size of an instance directory in bytes (0 if missing). */
    fun storageUsage(instanceId: String): Long {
        val dir = runCatching { instanceDir(instanceId) }.getOrNull() ?: return 0L
        return directorySize(dir)
    }

    /** (instanceId, bytes) for every instance, largest first — for storage UI. */
    fun allStorageUsage(): List<Pair<String, Long>> =
        listInstances()
            .map { it.id to storageUsage(it.id) }
            .sortedByDescending { it.second }

    private fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { directorySize(it) } ?: 0L
    }

    fun deleteInstance(instanceId: String): Boolean {
        if (!isValidInstanceId(instanceId)) return false
        return File(instancesRootDir, instanceId).deleteRecursively()
    }

    /**
     * Instance ids come from kryon.json on disk, so never trust them for path building:
     * a corrupted/tampered id like "../.." would otherwise escape the instances root.
     */
    private fun isValidInstanceId(id: String): Boolean =
        id.isNotBlank() && id == File(id).name && id != "." && id != ".."

    fun instanceDir(instanceId: String): File {
        require(isValidInstanceId(instanceId)) { "Invalid instance id: '$instanceId'" }
        return File(instancesRootDir, instanceId)
    }

    fun resourceDir(instanceId: String, kind: ResourceKind): File {
        val dir = File(instanceDir(instanceId), kind.folderName)
        dir.mkdirs()
        return dir
    }

    fun listResources(instanceId: String, kind: ResourceKind): List<InstalledResource> {
        val dir = resourceDir(instanceId, kind)
        val trackedByFile = loadTrackedRecords(instanceId).associateBy { it.fileName }
        return dir.listFiles()
            ?.filter { it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".tmp") }
            ?.sortedBy { it.name.lowercase() }
            ?.map { file ->
                val isDisabled = file.name.endsWith(DISABLED_SUFFIX)
                val cleanName = if (isDisabled) file.name.removeSuffix(DISABLED_SUFFIX) else file.name
                val tracked = trackedByFile[cleanName]
                InstalledResource(
                    fileName = file.name,
                    title = tracked?.title ?: cleanName.substringBeforeLast('.'),
                    kind = kind,
                    version = tracked?.versionNumber.orEmpty(),
                    modrinthProjectId = tracked?.projectId,
                    enabled = !isDisabled
                )
            }
            .orEmpty()
    }

    fun toggleResource(instanceId: String, kind: ResourceKind, fileName: String): Boolean {
        val dir = resourceDir(instanceId, kind)
        val file = File(dir, fileName)
        if (!file.exists()) return false
        val targetName = if (fileName.endsWith(DISABLED_SUFFIX)) {
            fileName.removeSuffix(DISABLED_SUFFIX)
        } else {
            fileName + DISABLED_SUFFIX
        }
        return file.renameTo(File(dir, targetName))
    }

    fun loadTrackedRecords(instanceId: String): List<TrackedModRecord> {
        val file = File(instanceDir(instanceId), TRACKED_FILE)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<TrackedModRecord>>(file.readText())
        }.getOrDefault(emptyList())
    }

    fun saveTrackedRecord(instanceId: String, record: TrackedModRecord) {
        val dir = instanceDir(instanceId).apply { mkdirs() }
        val existing = loadTrackedRecords(instanceId)
            .filterNot {
                (it.projectId == record.projectId && record.projectId.isNotBlank()) ||
                    (it.slug == record.slug && record.slug.isNotBlank()) ||
                    it.fileName == record.fileName
            }
        val target = File(dir, TRACKED_FILE)
        AtomicFileWriter.writeText(target, json.encodeToString(existing + record), fsync = true)
    }

    companion object {
        private const val META_FILE = "kryon.json"
        private const val TRACKED_FILE = "tracked_resources.json"
        private const val DISABLED_SUFFIX = ".disabled"
    }
}
