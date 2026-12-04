package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ResourceKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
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
        settings: InstanceSettings = InstanceSettings()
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
            settings = settings
        )
        saveInstance(instance)
        return instance
    }

    fun saveInstance(instance: MinecraftInstance) {
        val dir = instanceDir(instance.id)
        dir.mkdirs()
        val target = File(dir, META_FILE)
        val tmp = File(dir, "$META_FILE.tmp")
        try {
            tmp.writeText(json.encodeToString(instance))
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    fun deleteInstance(instanceId: String): Boolean {
        return instanceDir(instanceId).deleteRecursively()
    }

    fun instanceDir(instanceId: String): File = File(instancesRootDir, instanceId)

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

    /**
     * Enables or disables a mod/resource pack by renaming it to/from `*.disabled`.
     *
     * The rename target must not already exist. `File.renameTo` on Android/Linux silently
     * replaces the destination, so toggling `sodium.jar` back on while a stale
     * `sodium.jar.disabled` was present would overwrite and destroy one of the two files.
     * Returns false instead of losing data, and the caller reports the conflict.
     */
    fun toggleResource(instanceId: String, kind: ResourceKind, fileName: String): Boolean {
        val dir = resourceDir(instanceId, kind)
        val file = File(dir, fileName)
        if (!file.isFile) return false
        val targetName = if (fileName.endsWith(DISABLED_SUFFIX)) {
            fileName.removeSuffix(DISABLED_SUFFIX)
        } else {
            fileName + DISABLED_SUFFIX
        }
        if (targetName.isBlank()) return false
        val target = File(dir, targetName)
        if (target.exists()) return false

        return runCatching {
            Files.move(file.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            target.isFile && !file.exists()
        }.recoverCatching {
            // Some external-storage mounts reject ATOMIC_MOVE; a plain move still must not clobber.
            Files.move(file.toPath(), target.toPath())
            target.isFile && !file.exists()
        }.getOrDefault(false)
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
        val tmp = File(dir, "$TRACKED_FILE.tmp")
        try {
            tmp.writeText(json.encodeToString(existing + record))
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    companion object {
        private const val META_FILE = "kryon.json"
        private const val TRACKED_FILE = "tracked_resources.json"
        private const val DISABLED_SUFFIX = ".disabled"
    }
}
