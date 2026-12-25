package com.kryon.launcher.core.modplatform

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.zip.ZipFile

/**
 * What a Fabric mod jar says about itself.
 *
 * `fabric.mod.json` is the only trustworthy source of a mod's real id and its
 * hard dependencies — Modrinth's API metadata routinely marks a dependency as
 * optional that the jar itself declares as required, which is exactly how an
 * instance ends up with MoreCulling installed and cloth-config missing, and
 * the game dies with "Incompatible mods found!" instead of starting.
 */
data class FabricModMetadata(
    val id: String,
    val version: String,
    /** modId -> version predicate, straight from the jar. */
    val depends: Map<String, String>,
    /** Modules this jar also satisfies (fabric-api provides dozens). */
    val provides: Set<String>
) {
    companion object {
        const val ENTRY_NAME = "fabric.mod.json"
    }
}

object FabricModMetadataReader {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Read the metadata from a jar. Returns null for anything that is not a
     * readable Fabric mod (Forge jars, broken downloads, plain libraries) —
     * callers treat null as "unknown", never as "missing dependency".
     */
    fun read(jar: File): FabricModMetadata? {
        if (!jar.isFile) return null
        val text = runCatching {
            ZipFile(jar).use { zip ->
                val entry = zip.getEntry(FabricModMetadata.ENTRY_NAME) ?: return null
                zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        }.getOrNull() ?: return null
        return parse(text)
    }

    fun parse(text: String): FabricModMetadata? {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val id = root.string("id").trim()
        if (id.isEmpty()) return null
        return FabricModMetadata(
            id = id,
            version = root.string("version"),
            depends = readDependencies(root["depends"] as? JsonObject),
            provides = readProvides(root["provides"])
        )
    }

    /** Every readable mod in a folder, for a dependency sweep. */
    fun readDirectory(modsDir: File): List<FabricModMetadata> {
        val jars = modsDir.listFiles()?.filter {
            it.isFile && it.name.endsWith(".jar", ignoreCase = true)
        }.orEmpty()
        return jars.mapNotNull { read(it) }
    }

    private fun readDependencies(depends: JsonObject?): Map<String, String> {
        if (depends == null) return emptyMap()
        return depends.entries.mapNotNull { (key, value) ->
            val predicate = when (value) {
                is JsonPrimitive -> value.contentOrNull.orEmpty()
                is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .joinToString(",")
                else -> ""
            }
            key.trim().takeIf { it.isNotEmpty() }?.let { it to predicate }
        }.toMap()
    }

    private fun readProvides(provides: kotlinx.serialization.json.JsonElement?): Set<String> = when (provides) {
        is JsonArray -> provides.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
        is JsonPrimitive -> provides.contentOrNull?.let { setOf(it) }.orEmpty()
        else -> emptySet()
    }

    private fun JsonObject.string(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
}
