package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.KryonVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class RendererPackStatus(
    val backend: RendererBackend,
    val libraryFile: File?,
    val isInstalled: Boolean
)

data class EngineDiagnostic(
    val isReady: Boolean,
    val missingItems: List<String>
)

@Serializable
private data class ZalithManifest(
    val algorithm: String = "SHA-1",
    val files: List<ZalithManifestEntry> = emptyList()
)

@Serializable
private data class ZalithManifestEntry(
    val path: String,
    val size: Long = -1L,
    val sha1: String = ""
)

class RendererPackManager(
    private val runtimesRootDir: File,
    private val httpClient: OkHttpClient = defaultClient(),
    private val activeAbiProvider: () -> String = { AbiUtils.activeProcessAbi() }
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activeCall: Call? = null

    /** Aborts the in-flight HTTP request so Cancel takes effect without waiting for a read timeout. */
    fun cancelActiveDownload() {
        activeCall?.cancel()
    }

    private val renderersDir: File get() = File(runtimesRootDir, "renderers")
    val lwjglRootDir: File get() = File(runtimesRootDir, "lwjgl")
    val nativeEngineDir: File get() = File(runtimesRootDir, "native_engine")
    val cacio8Dir: File get() = File(runtimesRootDir, "cacio8")
    val cacio17Dir: File get() = File(runtimesRootDir, "cacio17")
    val launcherComponentsDir: File get() = File(runtimesRootDir, "launcher_components")
    val jnaRootDir: File get() = File(runtimesRootDir, "jna")

    @Volatile
    private var cachedDiagnostic: EngineDiagnostic? = null

    fun invalidateCache() {
        cachedDiagnostic = null
    }

    fun diagnoseEngine(): EngineDiagnostic {
        cachedDiagnostic?.let { return it }
        val missing = mutableListOf<String>()
        val abi = activeAbiProvider()

        REQUIRED_ENGINE_LIBS.forEach { libName ->
            val file = File(nativeEngineDir, libName)
            if (!file.isFile || file.length() == 0L) {
                missing.add("native_engine/$libName")
            } else {
                val elfAbi = AbiUtils.readElfAbi(file)
                if (elfAbi != null && elfAbi != abi) {
                    missing.add("native_engine/$libName (ABI mismatch: $elfAbi != $abi)")
                }
            }
        }

        val hasGl = findRendererLib(RendererBackend.GL4ES) != null ||
            findRendererLib(RendererBackend.MOBILE_GLUES) != null ||
            findRendererLib(RendererBackend.NG_GL4ES) != null
        if (!hasGl) {
            missing.add("renderer (libgl4es_114.so, libmobileglues.so or libng_gl4es.so)")
        }

        if (!isLwjglBundleValid("3.3.3", abi)) {
            missing.add("lwjgl/3.3.3")
        }

        if (!File(cacio17Dir, "cacio-agent.jar").isFile) {
            missing.add("cacio17/cacio-agent.jar")
        }

        if (!File(launcherComponentsDir, "MioLibPatcher.jar").isFile ||
            !File(launcherComponentsDir, "MioLaunchWrapper.jar").isFile
        ) {
            missing.add("launcher_components/MioLibPatcher.jar")
        }

        return EngineDiagnostic(
            isReady = missing.isEmpty(),
            missingItems = missing
        ).also { cachedDiagnostic = it }
    }

    fun isEngineReady(): Boolean = diagnoseEngine().isReady

    /**
     * True when the cacio8 AWT bridge (Java 8's `java.awt` implementation) is present.
     * It ships inside the same engine pack as cacio17, but packs from before the Java 8
     * bridge existed can be missing it while [diagnoseEngine] still reports ready — the
     * launch path must detect that separately for required-Java-8 versions.
     */
    fun hasCacio8Bridge(): Boolean =
        cacio8Dir.listFiles { f -> f.isFile && f.name.endsWith(".jar") }?.isNotEmpty() == true

    fun isLwjglVersionReady(lwjglVersion: String): Boolean =
        isLwjglBundleValid(lwjglVersion, activeAbiProvider())

    private fun isLwjglBundleValid(lwjglVersion: String, abi: String): Boolean {
        val dir = lwjglVersionDir(lwjglVersion)
        val nativesDir = lwjglNativesDir(lwjglVersion)
        if (!File(dir, "lwjgl.jar").isFile) return false
        if (!File(dir, "lwjgl-$lwjglVersion-merged-modules.jar").isFile) return false
        val requiredNatives = listOf("liblwjgl.so", "liblwjgl_opengl.so", "libfreetype.so")
        return requiredNatives.all { name ->
            val f = File(nativesDir, name)
            f.isFile && f.length() > 0L && (AbiUtils.readElfAbi(f)?.let { it == abi } ?: true)
        }
    }

    fun lwjglVersionDir(lwjglVersion: String): File = File(lwjglRootDir, lwjglVersion)

    fun lwjglNativesDir(lwjglVersion: String): File = File(lwjglVersionDir(lwjglVersion), "natives")

    fun listRendererStatuses(): List<RendererPackStatus> {
        return listOf(
            RendererBackend.GL4ES,
            RendererBackend.MOBILE_GLUES,
            RendererBackend.NG_GL4ES,
            RendererBackend.ZINK
        ).map { backend ->
            val file = findRendererLib(backend)
            RendererPackStatus(backend, file, file != null)
        }
    }

    fun findRendererLib(backend: RendererBackend): File? {
        val customDir = File(renderersDir, backend.id)
        if (customDir.exists()) {
            customDir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".so") }?.let { return it }
        }
        if (nativeEngineDir.exists()) {
            val targetNames = when (backend) {
                RendererBackend.GL4ES, RendererBackend.AUTO -> listOf("libgl4es_114.so", "libgl4es.so")
                RendererBackend.MOBILE_GLUES -> listOf("libmobileglues.so", "libMG.so")
                // Ships inside the Zalith runtime pack via Zalith's NG-GL4ES-release.aar;
                // the renderer contract (name + env) mirrors Zalith's NGGL4ESRenderer.
                RendererBackend.NG_GL4ES -> listOf("libng_gl4es.so")
                RendererBackend.ZINK -> listOf("libglxshim.so")
            }
            // Zink is a two-library stack (GLX shim + Mesa EGL): both must exist or the
            // backend falls back via the generic missing-pack path.
            if (backend == RendererBackend.ZINK) {
                val egl = File(nativeEngineDir, "libEGL_mesa.so")
                if (!(egl.isFile && egl.length() > 0L)) return null
            }
            nativeEngineDir.listFiles()?.firstOrNull { it.isFile && it.name in targetNames }?.let { return it }
        }
        return null
    }

    fun findOptionalEngineLib(name: String): File? =
        File(nativeEngineDir, name).takeIf { it.isFile && it.length() > 0L }

    fun findLwjglOverrideJars(
        lwjglVersion: String = "3.3.3",
        includeLwjglx: Boolean = false
    ): List<String> {
        val versionDir = lwjglVersionDir(lwjglVersion)
        val candidates = if (versionDir.isDirectory) versionDir else lwjglRootDir
        if (!candidates.exists()) return emptyList()

        return candidates.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".jar") }
            ?.filter { includeLwjglx || it.name != "lwjgl-lwjglx.jar" }
            ?.sortedBy { file ->
                when (file.name) {
                    "lwjgl.jar" -> 0
                    "lwjgl-$lwjglVersion-merged-modules.jar" -> 1
                    "lwjgl-lwjglx.jar" -> 3
                    else -> 2
                }
            }
            ?.map { it.absolutePath }
            .orEmpty()
    }

    fun findJnaNativesDir(jnaVersion: String? = null): File? {
        if (jnaVersion != null) {
            val specific = File(jnaRootDir, jnaVersion)
            if (File(specific, "libjnidispatch.so").isFile) return specific
        }
        // Fallback: highest numeric JNA version (so 5.13.0 beats 5.9.0) or nativeEngineDir's libjnidispatch.so
        val latest = jnaRootDir.listFiles()
            ?.filter { it.isDirectory && File(it, "libjnidispatch.so").isFile }
            ?.maxWithOrNull(compareBy<File> { dir ->
                val parts = dir.name.split('.').map { it.toIntOrNull() ?: 0 }
                (parts.getOrElse(0) { 0 } * 1_000_000L) +
                    (parts.getOrElse(1) { 0 } * 1_000L) +
                    parts.getOrElse(2) { 0 }
            }.thenBy { it.name })
        return latest ?: nativeEngineDir.takeIf { File(it, "libjnidispatch.so").isFile }
    }

    /**
     * Builds LD_LIBRARY_PATH for the embedded Java process. Keep JRE lib/server out of this
     * environment: OpenJDK's JLI re-execs argv[0] when it finds libjvm.so there, and Android
     * denies execve() from app-private files for apps targeting API 29+.
     */
    fun buildProcessLibraryPath(
        nativeLibDir: String,
        backend: RendererBackend,
        lwjglVersion: String = "3.3.3",
        jnaVersion: String? = null
    ): String = buildLibraryPath(
        nativeLibDir = nativeLibDir,
        backend = backend,
        jreRootDir = null,
        lwjglVersion = lwjglVersion,
        jnaVersion = jnaVersion
    )

    /** Full linker search path used only by ZLBridge.setLdLibraryPath / dlopen. */
    fun buildNativeLibraryPath(
        nativeLibDir: String,
        backend: RendererBackend,
        jreRootDir: File?,
        lwjglVersion: String = "3.3.3",
        jnaVersion: String? = null
    ): String = buildLibraryPath(nativeLibDir, backend, jreRootDir, lwjglVersion, jnaVersion)

    private fun buildLibraryPath(
        nativeLibDir: String,
        backend: RendererBackend,
        jreRootDir: File?,
        lwjglVersion: String,
        jnaVersion: String?
    ): String {
        val activeAbi = AbiUtils.normalizeAbi(activeAbiProvider())
        val paths = mutableListOf<String>()

        val lwjglNatives = lwjglNativesDir(lwjglVersion)
        if (lwjglNatives.isDirectory) paths.add(lwjglNatives.absolutePath)
        findJnaNativesDir(jnaVersion)?.let { paths.add(it.absolutePath) }

        val androidLibDir = if (activeAbi == "arm64-v8a" || activeAbi == "x86_64") "lib64" else "lib"
        paths.add("/system/$androidLibDir")
        paths.add("/vendor/$androidLibDir")
        paths.add("/vendor/$androidLibDir/hw")
        paths.add("/system_ext/$androidLibDir")

        if (nativeEngineDir.isDirectory) paths.add(nativeEngineDir.absolutePath)
        File(renderersDir, backend.id).takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
        if (nativeLibDir.isNotBlank()) paths.add(nativeLibDir)

        if (jreRootDir != null && jreRootDir.isDirectory) {
            val archSubdirs = AbiUtils.jreArchSubdirs(activeAbi)
            val bases = listOf(jreRootDir, File(jreRootDir, "jre")).filter { it.isDirectory }
            bases.forEach { base ->
                val lib = File(base, "lib")
                if (lib.isDirectory) {
                    paths.add(lib.absolutePath)
                    File(lib, "jli").takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
                    File(lib, "server").takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
                    File(lib, "client").takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
                    archSubdirs.forEach { arch ->
                        val archDir = File(lib, arch)
                        if (archDir.isDirectory) {
                            paths.add(archDir.absolutePath)
                            File(archDir, "jli").takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
                            File(archDir, "server").takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
                            File(archDir, "client").takeIf { it.isDirectory }?.let { paths.add(it.absolutePath) }
                        }
                    }
                }
            }
        }
        return paths.distinct().joinToString(File.pathSeparator)
    }

    /**
     * Downloads the pinned ZalithLauncher 2.9.2 ABI-specific APK and extracts ONLY the required
     * native engine, LWJGL 3.3.3 & 3.4.1, Caciocavallo, JNA, and patcher components,
     * verifying manifests, SHA-1 hashes, and ELF ABI compatibility.
     */
    suspend fun downloadCompleteEnginePack(
        onStatus: (String) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            DownloadCancellation.check(isCancelled)
            val abi = activeAbiProvider()
            runtimesRootDir.mkdirs()
            ArchiveSecurity.ensureFreeSpace(runtimesRootDir, 380L * 1024L * 1024L)

            val apkUrl = "https://github.com/ZalithLauncher/ZalithLauncher2/releases/download/$ZALITH_VERSION/ZalithLauncher-$ZALITH_VERSION-$abi.apk"
            val tempApk = File(runtimesRootDir, "engine-$abi.apk.tmp")
            val stagingRoot = File(runtimesRootDir, "engine-staging-${System.currentTimeMillis()}")
            stagingRoot.mkdirs()

            val stagedEngine = File(stagingRoot, "native_engine").apply { mkdirs() }
            val stagedLwjgl333 = File(stagingRoot, "lwjgl/3.3.3").apply { mkdirs() }
            val stagedLwjgl341 = File(stagingRoot, "lwjgl/3.4.1").apply { mkdirs() }
            val stagedCacio8 = File(stagingRoot, "cacio8").apply { mkdirs() }
            val stagedCacio17 = File(stagingRoot, "cacio17").apply { mkdirs() }
            val stagedLauncher = File(stagingRoot, "launcher_components").apply { mkdirs() }
            val stagedJna = File(stagingRoot, "jna").apply { mkdirs() }

            try {
                onStatus("Downloading engine ($abi)...")
                downloadFile(apkUrl, tempApk, isCancelled = isCancelled) { downloaded, total ->
                    val mbDone = "%.1f".format(downloaded / (1024.0 * 1024.0))
                    if (total > 0L) {
                        val mbTotal = "%.1f".format(total / (1024.0 * 1024.0))
                        val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        onStatus("Downloading engine ($abi): $mbDone / $mbTotal MB ($pct%)")
                    } else {
                        onStatus("Downloading engine ($abi): $mbDone MB")
                    }
                }

                val expectedSha256 = ENGINE_APK_SHA256[abi]
                    ?: error("No pinned SHA-256 for engine ABI '$abi'; refusing to run an unverified engine.")
                val actualSha256 = ArchiveSecurity.sha256Hex(tempApk)
                if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                    tempApk.delete()
                    error(
                        "Engine APK integrity check failed for $abi: expected $expectedSha256, " +
                            "got $actualSha256. Refusing to extract and execute it."
                    )
                }

                DownloadCancellation.check(isCancelled)
                onStatus("Extracting & verifying native libraries, LWJGL & bridges...")
                val libPrefix = "lib/$abi/"
                val lwjgl333Prefix = "assets/app_runtime/lwjgl/3.3.3/"
                val lwjgl333NativesPrefix = "assets/app_runtime/lwjgl/3.3.3/natives/$abi/"
                val lwjgl341Prefix = "assets/app_runtime/lwjgl/3.4.1/"
                val lwjgl341NativesPrefix = "assets/app_runtime/lwjgl/3.4.1/natives/$abi/"
                val cacio8Prefix = "assets/components/caciocavallo/"
                val cacio17Prefix = "assets/components/caciocavallo17/"
                val launcherPrefix = "assets/components/launcher/"
                val jnaPrefix = "assets/runtimes/jna/"

                val manifests = mutableMapOf<File, ZalithManifest>()
                var totalExtractedBytes = 0L

                tempApk.inputStream().buffered().use { fis ->
                    ZipInputStream(fis).use { zipIn ->
                        var entry = zipIn.nextEntry
                        while (entry != null) {
                            DownloadCancellation.check(isCancelled)
                            val name = entry.name
                            if (!entry.isDirectory) {
                                val target: File? = when {
                                    name.startsWith(libPrefix) -> {
                                        val libName = name.removePrefix(libPrefix)
                                        if (libName in ALLOWED_ENGINE_LIBS) {
                                            ArchiveSecurity.resolveSafeEntry(stagedEngine, libName)
                                        } else null
                                    }
                                    name.startsWith(lwjgl333NativesPrefix) && name.endsWith(".so") -> {
                                        val rel = name.removePrefix(lwjgl333NativesPrefix)
                                        ArchiveSecurity.resolveSafeEntry(File(stagedLwjgl333, "natives"), rel)
                                    }
                                    name.startsWith(lwjgl333Prefix) && (name.endsWith(".jar") || name.endsWith("manifest.json")) -> {
                                        val rel = name.removePrefix(lwjgl333Prefix)
                                        if (!rel.contains("/")) ArchiveSecurity.resolveSafeEntry(stagedLwjgl333, rel) else null
                                    }
                                    name.startsWith(lwjgl341NativesPrefix) && name.endsWith(".so") -> {
                                        val rel = name.removePrefix(lwjgl341NativesPrefix)
                                        ArchiveSecurity.resolveSafeEntry(File(stagedLwjgl341, "natives"), rel)
                                    }
                                    name.startsWith(lwjgl341Prefix) && (name.endsWith(".jar") || name.endsWith("manifest.json")) -> {
                                        val rel = name.removePrefix(lwjgl341Prefix)
                                        if (!rel.contains("/")) ArchiveSecurity.resolveSafeEntry(stagedLwjgl341, rel) else null
                                    }
                                    name.startsWith(cacio8Prefix) && (name.endsWith(".jar") || name.endsWith("manifest.json")) -> {
                                        ArchiveSecurity.resolveSafeEntry(stagedCacio8, name.removePrefix(cacio8Prefix))
                                    }
                                    name.startsWith(cacio17Prefix) && (name.endsWith(".jar") || name.endsWith("manifest.json")) -> {
                                        ArchiveSecurity.resolveSafeEntry(stagedCacio17, name.removePrefix(cacio17Prefix))
                                    }
                                    name.startsWith(launcherPrefix) && (name.endsWith(".jar") || name.endsWith("manifest.json")) -> {
                                        ArchiveSecurity.resolveSafeEntry(stagedLauncher, name.removePrefix(launcherPrefix))
                                    }
                                    name == "assets/components/log4j-1.12.xml" -> {
                                        ArchiveSecurity.resolveSafeEntry(stagedLauncher, "log4j-1.12.xml")
                                    }
                                    name == "assets/components/log4j-1.7.xml" -> {
                                        ArchiveSecurity.resolveSafeEntry(stagedLauncher, "log4j-1.7.xml")
                                    }
                                    name.startsWith(jnaPrefix) && (name.endsWith("/natives/$abi/libjnidispatch.so") || name == "${jnaPrefix}manifest.json") -> {
                                        val rel = name.removePrefix(jnaPrefix).replace("/natives/$abi/", "/")
                                        ArchiveSecurity.resolveSafeEntry(stagedJna, rel)
                                    }
                                    else -> null
                                }

                                if (target != null) {
                                    target.parentFile?.mkdirs()
                                    val written = ArchiveSecurity.copyBounded(
                                        input = zipIn,
                                        outFile = target,
                                        maxEntryBytes = ArchiveSecurity.DEFAULT_MAX_ENTRY_BYTES,
                                        remainingBudget = ArchiveSecurity.DEFAULT_MAX_TOTAL_BYTES - totalExtractedBytes
                                    )
                                    totalExtractedBytes += written
                                    if (target.name.endsWith(".so")) {
                                        target.setExecutable(true, false)
                                    }
                                    if (target.name == "manifest.json") {
                                        val parent = target.parentFile
                                        if (parent == null) {
                                            // Cannot happen for a resolved, safe entry; if it
                                            // ever does, the checksum pass must see a missing
                                            // manifest rather than a crash mid-extraction.
                                            error("manifest.json was extracted without a parent directory")
                                        }
                                        val parsed = json.decodeFromString<ZalithManifest>(target.readText())
                                        manifests[parent] = parsed
                                    }
                                }
                            }
                            zipIn.closeEntry()
                            entry = zipIn.nextEntry
                        }
                    }
                }

                // Verify extracted files against manifest.json SHA-1 & size
                DownloadCancellation.check(isCancelled)
                onStatus("Verifying extracted component checksums...")
                verifyExtractedManifests(manifests, abi)

                // Verify all required native engine libraries exist and match active ABI
                REQUIRED_ENGINE_LIBS.forEach { libName ->
                    val f = File(stagedEngine, libName)
                    if (!f.isFile || f.length() == 0L) {
                        error("Extracted engine archive is missing required library: $libName")
                    }
                    val elfAbi = AbiUtils.readElfAbi(f)
                    if (elfAbi != null && elfAbi != abi) {
                        error("ABI mismatch in $libName: expected $abi, got $elfAbi")
                    }
                }
                if (!File(stagedEngine, "libgl4es_114.so").isFile && !File(stagedEngine, "libmobileglues.so").isFile) {
                    error("Extracted engine archive did not contain GL4ES or MobileGlues renderer library.")
                }

                // Atomic swap of each staged component
                ArchiveSecurity.swapDirectoryAtomically(stagedEngine, nativeEngineDir)
                ArchiveSecurity.swapDirectoryAtomically(File(stagingRoot, "lwjgl"), lwjglRootDir)
                ArchiveSecurity.swapDirectoryAtomically(stagedCacio8, cacio8Dir)
                ArchiveSecurity.swapDirectoryAtomically(stagedCacio17, cacio17Dir)
                ArchiveSecurity.swapDirectoryAtomically(stagedLauncher, launcherComponentsDir)
                ArchiveSecurity.swapDirectoryAtomically(stagedJna, jnaRootDir)

                invalidateCache()
                val diag = diagnoseEngine()
                if (!diag.isReady) {
                    error("Engine verification failed after extraction: missing ${diag.missingItems.joinToString()}")
                }
            } finally {
                if (tempApk.exists()) tempApk.delete()
                if (stagingRoot.exists()) stagingRoot.deleteRecursively()
            }
        }
    }

    private fun verifyExtractedManifests(manifests: Map<File, ZalithManifest>, abi: String) {
        manifests.forEach { (baseDir, manifest) ->
            val isLwjgl = baseDir.name == "3.3.3" || baseDir.name == "3.4.1"
            val isJna = baseDir.name == "jna"
            manifest.files.forEach { entry ->
                val relPath = when {
                    isLwjgl && entry.path.startsWith("natives/$abi/") ->
                        "natives/${entry.path.removePrefix("natives/$abi/")}"
                    isLwjgl && entry.path.startsWith("natives/") ->
                        return@forEach // Other ABI
                    isJna && entry.path.contains("/natives/$abi/") ->
                        entry.path.replace("/natives/$abi/", "/")
                    isJna && entry.path.contains("/natives/") ->
                        return@forEach // Other ABI
                    else -> entry.path
                }
                val target = File(baseDir, relPath)
                if (!target.isFile) {
                    error("Missing manifest file: ${baseDir.name}/$relPath")
                }
                if (entry.size > 0L && target.length() != entry.size) {
                    error("Size mismatch for ${baseDir.name}/$relPath (expected ${entry.size}, got ${target.length()})")
                }
                if (entry.sha1.isNotBlank() && manifest.algorithm.equals("SHA-1", ignoreCase = true)) {
                    val actual = ArchiveSecurity.sha1Hex(target)
                    if (!actual.equals(entry.sha1, ignoreCase = true)) {
                        error("SHA-1 mismatch for ${baseDir.name}/$relPath")
                    }
                }
            }
        }
    }

    fun importRendererZip(backend: RendererBackend, stream: InputStream): Result<File> = runCatching {
        val activeAbi = activeAbiProvider()
        renderersDir.mkdirs()
        val staging = File(renderersDir, "${backend.id}.staging")
        if (staging.exists()) staging.deleteRecursively()
        try {
            stream.use { input ->
                ArchiveSecurity.extractZipSafe(input, staging)
            }
            val soFiles = staging.walkTopDown().filter { it.isFile && it.name.endsWith(".so") }.toList()
            val candidate = soFiles.firstOrNull() ?: error("No .so renderer library found in archive.")
            soFiles.forEach { so ->
                val elfAbi = AbiUtils.readElfAbi(so)
                if (elfAbi != null && elfAbi != activeAbi) {
                    error("Renderer ${so.name} is for $elfAbi, but device process requires $activeAbi.")
                }
                so.setExecutable(true, false)
            }
            val target = File(renderersDir, backend.id)
            ArchiveSecurity.swapDirectoryAtomically(staging, target)
            invalidateCache()
            File(target, candidate.relativeTo(staging).path)
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    fun importLwjglZip(stream: InputStream): Result<Int> = runCatching {
        val staging = File(runtimesRootDir, "lwjgl-import-${System.currentTimeMillis()}.staging")
        try {
            stream.use { input ->
                ArchiveSecurity.extractZipSafe(input, staging)
            }
            val jarCount = staging.walkTopDown().count { it.isFile && it.name.endsWith(".jar") }
            if (jarCount == 0) error("Archive did not contain any LWJGL JAR files.")
            val target = File(lwjglRootDir, "3.3.3")
            target.parentFile?.mkdirs()
            ArchiveSecurity.swapDirectoryAtomically(staging, target)
            invalidateCache()
            jarCount
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun downloadFile(
        url: String,
        target: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ) {
        target.parentFile?.mkdirs()
        // The engine APK is a single ~380 MB blob; one dropped connection used to abort
        // the whole engine install ("failed to connect ... after 15000ms"). Retry the
        // whole fetch with backoff; progress restarts from zero on each attempt.
        com.kryon.launcher.core.model.NetworkRetry.retrying { attempt ->
            DownloadCancellation.check(isCancelled)
            val temp = File(target.parentFile, "${target.name}.dl")
            try {
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                val call = httpClient.newCall(request)
                activeCall = call
                try {
                    DownloadCancellation.check(isCancelled)
                    call.execute().use { response ->
                        if (!response.isSuccessful) {
                            // 429/5xx are transient and retried; 404 fails fast.
                            throw if (response.code == 429 || response.code in 500..599) {
                                java.io.IOException("HTTP ${response.code} downloading ${target.name} (attempt $attempt)")
                            } else {
                                IllegalStateException("HTTP ${response.code} downloading ${target.name}")
                            }
                        }
                        val body = response.body ?: throw java.io.IOException("Empty response for ${target.name}")
                        val totalBytes = body.contentLength()
                        val buf = ByteArray(65536)
                        var downloaded = 0L
                        var lastReportMs = 0L
                        body.byteStream().use { input ->
                            temp.outputStream().buffered(65536).use { out ->
                                while (true) {
                                    DownloadCancellation.check(isCancelled)
                                    val read = input.read(buf)
                                    if (read < 0) break
                                    out.write(buf, 0, read)
                                    downloaded += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastReportMs >= 400L) {
                                        lastReportMs = now
                                        onProgress(downloaded, totalBytes)
                                    }
                                }
                            }
                        }
                        onProgress(downloaded, totalBytes)
                    }
                } finally {
                    activeCall = null
                }
                DownloadCancellation.check(isCancelled)
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                }
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    companion object {
        const val ZALITH_VERSION = "2.9.2"
        private const val USER_AGENT = KryonVersion.USER_AGENT

        /**
         * SHA-256 of the upstream ZalithLauncher 2.9.2 ABI APKs, taken from the GitHub
         * release digests. The engine's native code is extracted and executed in-process,
         * so the download must be pinned: a moved tag or a compromised upstream account
         * must not be able to inject a different engine.
         */
        private val ENGINE_APK_SHA256 = mapOf(
            "arm64-v8a" to "2fc5f60690fe85e29d979df5ea7ccda5e58c83e2e0a5010191f01a54e1ec37c4",
            "armeabi-v7a" to "4b213861c0028eef3bf0d22841ca5ef78b419f82ebe8e890b6d3aaaf5e4cacd9",
            "x86_64" to "076e1908be47bbf33c135309747eaf64752bb575e12170fda6a24e26e378d39f"
        )

        val REQUIRED_ENGINE_LIBS = setOf(
            "libbytehook.so",
            "libdriver_helper.so",
            "libpojavexec.so",
            "libexithook.so",
            "libpojavexec_awt.so",
            "libopenal.so",
            "libawt_xawt.so",
            "libjsound.so",
            // Required by LWJGL 3.4.x (Minecraft 26.x) SDL bindings. Treat these as
            // engine requirements so older cached 2.9 packs are automatically refreshed.
            "libSDL3.so",
            "libSDL2.so"
        )

        val ALLOWED_ENGINE_LIBS = REQUIRED_ENGINE_LIBS + setOf(
            "libgl4es_114.so",
            "libmobileglues.so",
            // NG-GL4ES ("Krypton Wrapper" upstream): the modern GL 3.1 fork used for
            // the Mali / modern-Minecraft path. Ships inside the Zalith runtime pack
            // via Zalith's NG-GL4ES-release.aar and is covered by the pack's per-ABI
            // SHA-256 pin. Optional — packs from before it existed keep diagnosing
            // ready (REQUIRED_ENGINE_LIBS deliberately does not list it).
            "libng_gl4es.so",
            "libSimpleFPEWrapper.so",
            "libshaderconv.so",
            "libspirv-cross-c-shared.so",
            "libspvc.so",
            "libshaderc_shared.so",
            "libc++_shared.so",
            "liblinkerhook.so",
            "libjnidispatch.so",
            "libunpack200.so",
            // Kopper Zink (GL over Vulkan) stack from Zalith's kopper-zink AAR:
            // glxshim translates GLX→EGL, EGL_mesa is the Mesa EGL entry, zink_dri is the
            // Gallium Vulkan driver, glapi/cutils are Mesa runtime deps.
            "libglxshim.so",
            "libEGL_mesa.so",
            "libzink_dri.so",
            "libglapi.so",
            "libcutils.so"
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
