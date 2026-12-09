package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import java.io.File
import java.util.TimeZone

data class LaunchSpec(
    val instanceId: String,
    val workingDir: File,
    val mainClass: String,
    val requiredJavaMajor: Int,
    val lwjglVersion: String,
    val jvmArgs: List<String>,
    /** true when JLI should run fully in-process (no argv[0] executable path / execve re-exec). */
    val inProcessJli: Boolean = false,
    val gameArgs: List<String>,
    val environment: Map<String, String>,
    val activeRenderer: RendererBackend,
    /** Full JRE-inclusive linker path for ZLBridge.setLdLibraryPath; never export it to JLI. */
    val runtimeLibraryPath: String = "",
    /** Account selected for this launch, so its token can be read in memory instead of on disk. */
    val accountId: String = "",
    /** True when `--accessToken` holds a placeholder that must be replaced before JLI starts. */
    val needsSessionToken: Boolean = false
)

object LaunchArgsBuilder {

    fun build(
        instance: MinecraftInstance,
        instanceDir: File,
        account: Account,
        plan: OptimizationPlan,
        authlibInjectorJarPath: String,
        preparedGameFiles: PreparedGameFiles? = null,
        lwjglOverrideJars: List<String> = emptyList(),
        lwjglNativesDir: String? = null,
        rendererLibPath: String? = null,
        ldLibraryPath: String? = null,
        javaHomeDir: String? = null,
        nativeEngineDir: String? = null,
        cacheDirPath: String? = null,
        cacioDirPath: String? = null,
        launcherComponentsDir: File? = null,
        jnaBootLibDir: String? = null,
        resolvConfPath: String? = null,
        mobileGluesDirPath: String? = null,
        is64BitProcess: Boolean = true,
        surfaceWidth: Int = 1280,
        surfaceHeight: Int = 720,
        inProcessJli: Boolean = true
    ): LaunchSpec {
        val effectiveRenderer = if (instance.settings.renderer == RendererBackend.AUTO) {
            plan.recommendedRenderer
        } else {
            instance.settings.renderer
        }

        val parsedMc = MinecraftVersion.parseOrNull(instance.minecraftVersion)
        val requiredJava = preparedGameFiles?.requiredJavaMajor
            ?: parsedMc?.requiredJavaMajor
            ?: 21
        val lwjglVersion = parsedMc?.lwjglComponentVersion ?: "3.3.3"
        val mainClass = preparedGameFiles?.mainClass ?: "net.minecraft.client.main.Main"

        val mioWrapperJar = launcherComponentsDir
            ?.let { File(it, "MioLaunchWrapper.jar") }
            ?.takeIf { it.isFile }
        val mioPatcherJar = launcherComponentsDir
            ?.let { File(it, "MioLibPatcher.jar") }
            ?.takeIf { it.isFile }

        val combinedClasspath = buildList {
            addAll(lwjglOverrideJars)
            mioWrapperJar?.let { add(it.absolutePath) }
            if (preparedGameFiles != null) {
                val filtered = if (lwjglOverrideJars.isNotEmpty()) {
                    preparedGameFiles.classpathJars.filterNot { path ->
                        val norm = path.replace('\\', '/')
                        "/org/lwjgl/" in norm || "/org/lwjgl/lwjgl/" in norm
                    }
                } else {
                    preparedGameFiles.classpathJars
                }
                addAll(filtered)
            }
        }.distinct()

        val engineDir = nativeEngineDir ?: rendererLibPath?.let { File(it).parentFile?.absolutePath }
        val libPathValue = ldLibraryPath ?: listOfNotNull(lwjglNativesDir, engineDir, "${instanceDir.absolutePath}/natives").joinToString(File.pathSeparator)
        val openAlPath = engineDir?.let { File(it, "libopenal.so").takeIf(File::exists)?.absolutePath }
        val freetypePath = lwjglNativesDir?.let { File(it, "libfreetype.so").takeIf(File::exists)?.absolutePath }
            ?: engineDir?.let { File(it, "libfreetype.so").takeIf(File::exists)?.absolutePath }
        // Minecraft 26.x uses LWJGL 3.4.1's SDL3 binding. Point it at Zalith's
        // extracted Android SDL3 library directly instead of relying on library-path
        // discovery across the Fabric/Knot classloader boundary.
        val sdlPath = engineDir?.let { dir ->
            if (dir.startsWith("/")) "${dir.trimEnd('/')}/libSDL3.so"
            else File(dir, "libSDL3.so").absolutePath
        }
        val spvcLibName = listOfNotNull(lwjglNativesDir, engineDir)
            .asSequence()
            .flatMap { dir -> sequenceOf(File(dir, "libspirv-cross-c-shared.so"), File(dir, "libspvc.so")) }
            .firstOrNull(File::exists)
            ?.absolutePath
            ?: "spirv-cross-c-shared"
        // HotSpot writes the full command line into this file ("Command Line:" and
        // "java_command:"), which would persist the session token on disk. The path is still
        // emitted for local diagnosis, but anything that copies/shares it must go through
        // redactCrashReport() first.
        val hsErrPath = File(instanceDir, "hs_err.log").absolutePath

        val rendererLibNameOrPath = when (effectiveRenderer) {
            RendererBackend.MOBILE_GLUES -> rendererLibPath ?: "libmobileglues.so"
            RendererBackend.GL4ES, RendererBackend.AUTO -> rendererLibPath ?: "libgl4es_114.so"
        }

        // Honor per-instance maxMemoryMb while enforcing 32-bit safety cap
        val hardHeapCeiling = if (!is64BitProcess) 700 else 4096
        val requestedHeapMb = instance.settings.maxMemoryMb.coerceIn(384, hardHeapCeiling)
        // A profile setting is not a promise to exceed the active tier/device budget. The plan
        // already includes the safe device ceiling; apply it to the actual launch args as well.
        val safePlanHeapMb = plan.recommendedMaxMemoryMb.coerceIn(384, hardHeapCeiling)
        val effectiveHeapMb = minOf(requestedHeapMb, safePlanHeapMb)
        val effectiveJvmMemoryAndGcArgs = applyHeapOverride(plan.jvmArgs, effectiveHeapMb)

        val cacioDir = cacioDirPath?.let(::File)?.takeIf { it.isDirectory }
        val cacioJars = cacioDir?.listFiles { f -> f.isFile && f.name.endsWith(".jar") }?.sortedBy { it.name }.orEmpty()
        val isJava8 = requiredJava <= 8

        // OpenJDK 21 CreateExecutionEnvironment calls execve(execname, argv, envp) when
        // RequiresSetenv() is TRUE, and on Linux execname comes from /proc/self/exe rather than
        // argv[0]. The load-bearing part of the fix is therefore keeping JRE lib/server (and any
        // other libjvm.so holder) out of the *process* LD_LIBRARY_PATH; ZLBridge.setLdLibraryPath
        // still receives the full JRE path for dlopen(). In the in-process (Android) form argv[0]
        // is only a label, so a bare "java" is used; the non-in-process form keeps the on-disk
        // launcher path, matching how a normal `bin/java` invocation names itself.
        val jliNeedsExecutableArgv0 = !inProcessJli && !javaHomeDir.isNullOrBlank()
        val jvmArgs = buildList {
            add(if (jliNeedsExecutableArgv0) "$javaHomeDir/bin/java" else "java")
            addAll(effectiveJvmMemoryAndGcArgs)
            add("-XX:ErrorFile=$hsErrPath")
            if (!javaHomeDir.isNullOrBlank()) {
                add("-Djava.home=$javaHomeDir")
            }
            if (!cacheDirPath.isNullOrBlank()) {
                add("-Djava.io.tmpdir=$cacheDirPath")
            }
            add("-Duser.home=${instanceDir.absolutePath}")
            add("-Duser.timezone=${TimeZone.getDefault().id}")
            add("-Dos.name=Linux")
            add("-Dos.version=Android-Kryon")
            if (!jnaBootLibDir.isNullOrBlank()) {
                add("-Djna.boot.library.path=$jnaBootLibDir")
            }
            if (!resolvConfPath.isNullOrBlank()) {
                add("-Dext.net.resolvPath=$resolvConfPath")
            }

            if (cacioJars.isNotEmpty()) {
                add("-Djava.awt.headless=false")
                add("-Dcacio.managed.screensize=${surfaceWidth}x${surfaceHeight}")
                add("-Dcacio.font.fontmanager=sun.awt.X11FontManager")
                add("-Dcacio.font.fontscaler=sun.font.FreetypeFontScaler")
                add("-Dswing.defaultlaf=javax.swing.plaf.nimbus.NimbusLookAndFeel")
                if (isJava8) {
                    add("-Dawt.toolkit=net.java.openjdk.cacio.ctc.CTCToolkit")
                    add("-Djava.awt.graphicsenv=net.java.openjdk.cacio.ctc.CTCGraphicsEnvironment")
                } else {
                    add("-Dawt.toolkit=com.github.caciocavallosilano.cacio.ctc.CTCToolkit")
                    add("-Djava.awt.graphicsenv=com.github.caciocavallosilano.cacio.ctc.CTCGraphicsEnvironment")
                    val cacioAgent = File(cacioDir, "cacio-agent.jar")
                    if (cacioAgent.isFile) {
                        add("-javaagent:${cacioAgent.absolutePath}")
                    }
                    addAll(JAVA9_PLUS_OPENS)
                }
                val prefix = if (isJava8) "-Xbootclasspath/p:" else "-Xbootclasspath/a:"
                add(prefix + cacioJars.joinToString(":") { it.absolutePath })
            } else {
                add("-Djava.awt.headless=true")
                if (!isJava8) {
                    add("--add-opens=java.base/java.net=ALL-UNNAMED")
                }
            }

            if (!isJava8 && '.' in mainClass) {
                val pkg = mainClass.substringBeforeLast('.')
                add("--add-exports")
                add("$pkg/$pkg=ALL-UNNAMED")
            }

            add("-Djava.library.path=$libPathValue")
            add("-Dorg.lwjgl.librarypath=${lwjglNativesDir ?: engineDir ?: libPathValue}")
            add("-Dorg.lwjgl.opengl.libname=$rendererLibNameOrPath")
            if (openAlPath != null) add("-Dorg.lwjgl.openal.libname=$openAlPath")
            if (freetypePath != null) add("-Dorg.lwjgl.freetype.libname=$freetypePath")
            if (lwjglVersion == "3.4.1") {
                if (sdlPath != null) add("-Dorg.lwjgl.sdl.libname=$sdlPath")
                add("-Dorg.lwjgl.spvc.libname=$spvcLibName")
            }
            add("-Djava.security.egd=file:/dev/urandom")
            add("-Dorg.lwjgl.vulkan.libname=libvulkan.so")
            add("-Dorg.lwjgl.system.allocator=system")
            add("-Dglfwstub.windowWidth=$surfaceWidth")
            add("-Dglfwstub.windowHeight=$surfaceHeight")
            add("-Dglfwstub.initEgl=false")
            add("-Dfml.earlyprogresswindow=false")
            add("-Dloader.disable_forked_guis=true")
            add("-Dsodium.checks.issue2561=false")
            add("-Dlog4j2.formatMsgNoLookups=true")
            add("-Djava.rmi.server.useCodebaseOnly=true")
            add("-Dcom.sun.jndi.rmi.object.trustURLCodebase=false")
            add("-Dcom.sun.jndi.cosnaming.object.trustURLCodebase=false")
            add("-Dfile.encoding=UTF-8")
            add("-Dminecraft.launcher.brand=KryonLauncher")
            // Cap ActiveProcessorCount to avoid scheduling JVM/MC worker threads across slow
            // little-core clusters on 8+ core big.LITTLE SoCs, which increases startup & frame jitter.
            val procs = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            val tunedProcs = if (procs > 6) 6 else procs
            add("-XX:ActiveProcessorCount=$tunedProcs")

            // Launch-cache recording: the NEXT real launch writes the classes the game
            // actually loads. A headless run of the main class cannot work (it needs the
            // full LWJGL/EGL environment), so the dump happens offline after exit.
            if (instance.settings.recordClassList) {
                val cdsDir = File(instanceDir, "cds")
                add("-Xshare:off")
                add("-XX:DumpLoadedClassList=${File(cdsDir, "classes.lst").absolutePath}")
            }

            if (account.useAuthlibInjector) {
                val target = when (account.authType) {
                    AuthType.ELY_BY -> "ely.by"
                    AuthType.CUSTOM_AUTHLIB -> account.authServerUrl.orEmpty()
                    else -> ""
                }
                if (target.isNotBlank()) {
                    add("-javaagent:$authlibInjectorJarPath=$target")
                    add("-Dauthlibinjector.side=client")
                }
            }

            if (mioPatcherJar != null) {
                add("-javaagent:${mioPatcherJar.absolutePath}")
            }

            if (instance.settings.customJvmArgs.isNotBlank()) {
                addAll(safeCustomJvmArgs(splitPreservingQuotes(instance.settings.customJvmArgs)))
            }

            if (combinedClasspath.isNotEmpty()) {
                add("-cp")
                add(combinedClasspath.joinToString(File.pathSeparator))
            }

            if (mioWrapperJar != null) {
                add("mio.Wrapper")
            }
            add(mainClass)
        }

        val needsSession = account.authType == AuthType.MICROSOFT ||
            account.authType == AuthType.ELY_BY ||
            account.authType == AuthType.CUSTOM_AUTHLIB
        val gameArgs = buildList {
            add("--username"); add(account.username)
            add("--uuid"); add(account.uuid.replace("-", ""))
            add("--version"); add(instance.minecraftVersion)
            add("--gameDir"); add(instanceDir.absolutePath)
            add("--assetsDir"); add(preparedGameFiles?.assetsDirPath ?: File(instanceDir, "assets").absolutePath)
            add("--assetIndex"); add(preparedGameFiles?.assetIndexId ?: instance.minecraftVersion)
            add("--userType"); add(if (account.authType == AuthType.MICROSOFT) "msa" else "mojang")
            // The real token is injected by GameActivity in memory; the persisted launch spec only
            // ever carries a placeholder so no credential is written to disk or diagnostics.
            add("--accessToken"); add(if (needsSession) TOKEN_PLACEHOLDER else "0")
            add("--versionType"); add("KryonLauncher")
        }

        val env = buildMap {
            put("HOME", instanceDir.absolutePath)
            if (!javaHomeDir.isNullOrBlank()) put("JAVA_HOME", javaHomeDir)
            if (!cacheDirPath.isNullOrBlank()) put("TMPDIR", cacheDirPath)

            // Exact Zalith/Pojav native bridge renderer contract
            when (effectiveRenderer) {
                RendererBackend.GL4ES, RendererBackend.AUTO -> {
                    put("POJAV_RENDERER", "opengles2")
                    put("LIBGL_ES", "2")
                    // gl4es MIPMAP semantics (USAGE.md): 0 default / 1 AutoMipMap forced /
                    // 2 guess / 3 mipmap creation and use fully disabled / 5 build all
                    // sub-mipmaps once. POTATO disables mipmaps (bandwidth win on 1-2 GB
                    // GPUs). Other tiers use 0 (default) instead of 1: "1" FORCES mipmap
                    // generation even though options.txt sets mipmapLevels:0, wasting
                    // memory and upload time for a feature the game disabled.
                    put("LIBGL_MIPMAP", if (plan.tier == PerformanceTier.POTATO) "3" else "0")
                    put("LIBGL_NOERROR", "1")
                    put("LIBGL_NOINTOVLHACK", "1")
                    put("LIBGL_NORMALIZE", "1")
                    put("LIBGL_NOBANNER", "1")
                    // Suppresses per-call STUB/not-found logging, which is pure overhead.
                    put("LIBGL_SILENTSTUB", "1")
                    // Swap interval is controlled by the engine's eglSwapInterval and the
                    // game's enableVsync option; gl4es documents LIBGL_VSYNC=0 as "default,
                    // nothing special", so setting it was a no-op and is not done here.
                    if (plan.tier == PerformanceTier.POTATO || plan.tier == PerformanceTier.LOW) {
                        // 2 and 7 both halve every texture with a side > 512 px; 7 also skips
                        // empty textures. Minecraft's block atlas is a single >= 1024 px
                        // texture, so this DOES halve vanilla block textures (they look
                        // softer) - never claim otherwise.
                        put("LIBGL_SHRINK", "7")
                    }
                }
                RendererBackend.MOBILE_GLUES -> {
                    put("POJAV_RENDERER", "opengles3_mobileglues")
                    put("LIBGL_ES", "3")
                    put("LIBGL_EGL", "libmobileglues.so")
                    put("POJAVEXEC_EGL", "libmobileglues.so")
                    val mgDir = mobileGluesDirPath ?: File(instanceDir, "mobileglues").absolutePath
                    put("MG_DIR_PATH", mgDir)
                }
            }

            // Allow OpenAL-Soft to probe Oboe (AAudio/OpenSL) first, then OpenSL, then default fallback.
            // Hardcoding "opensl" alone fails on many Android 10+ and vendor audio HALs.
            put("ALSOFT_DRIVERS", "oboe,opensl,")
            put("ALSOFT_LOGLEVEL", "1")
            if (!engineDir.isNullOrBlank()) {
                put("POJAV_NATIVEDIR", engineDir)
            }
            if (!rendererLibPath.isNullOrBlank()) {
                put("KRYON_EGL_LIBRARY", rendererLibPath)
            }
            if (!ldLibraryPath.isNullOrBlank()) {
                put("LD_LIBRARY_PATH", ldLibraryPath)
            }
            put("KRYON_RESOLUTION_SCALE", instance.settings.resolutionScalePercent.toString())
        }

        return LaunchSpec(
            instanceId = instance.id,
            workingDir = instanceDir,
            mainClass = mainClass,
            requiredJavaMajor = requiredJava,
            lwjglVersion = lwjglVersion,
            jvmArgs = jvmArgs,
            gameArgs = gameArgs,
            environment = env,
            activeRenderer = effectiveRenderer,
            accountId = account.id,
            needsSessionToken = needsSession,
            inProcessJli = inProcessJli
        )
    }

    private fun applyHeapOverride(planJvmArgs: List<String>, targetHeapMb: Int): List<String> {
        val xmsMb = minOf(256, targetHeapMb)
        var replacedXms = false
        var replacedXmx = false
        val mapped = planJvmArgs.map { arg ->
            when {
                arg.startsWith("-Xms") -> {
                    replacedXms = true
                    "-Xms${xmsMb}M"
                }
                arg.startsWith("-Xmx") -> {
                    replacedXmx = true
                    "-Xmx${targetHeapMb}M"
                }
                else -> arg
            }
        }.toMutableList()
        if (!replacedXms) mapped.add(0, "-Xms${xmsMb}M")
        if (!replacedXmx) mapped.add(1, "-Xmx${targetHeapMb}M")
        return mapped
    }

    /**
     * OpenJDK 21 `RequiresSetenv()` becomes TRUE only when LD_LIBRARY_PATH names a `lib/client` or
     * `lib/server` directory that actually contains libjvm.so (and is not already the prefix of
     * dirname(jvmpath)). Returns those entries so the launcher can report the exact trigger instead
     * of blaming Android for every "Permission denied".
     */
    fun jliReexecTriggers(ldLibraryPath: String?): List<String> {
        if (ldLibraryPath.isNullOrBlank()) return emptyList()
        return ldLibraryPath.split(File.pathSeparator)
            .filter { it.isNotBlank() }
            .filter { entry -> File(entry, "libjvm.so").isFile || File(entry, "server/libjvm.so").isFile }
    }

    internal fun safeCustomJvmArgs(args: List<String>): List<String> = args.filterNot { arg ->
        val option = arg.substringBefore('=')
        option.startsWith("-Xms") || option.startsWith("-Xmx") ||
            option == "-XX:InitialHeapSize" || option == "-XX:MaxHeapSize" ||
            option == "-XX:MaxRAM" || option == "-XX:MaxRAMPercentage" ||
            option == "-XX:MinRAMPercentage" ||
            Regex("^-XX:[+-]Use[A-Za-z0-9]*GC$").matches(arg)
    }

    internal fun splitPreservingQuotes(input: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var quoteChar = '"'
        for (ch in input.trim()) {
            when {
                inQuotes && ch == quoteChar -> inQuotes = false
                !inQuotes && (ch == '"' || ch == '\'') -> {
                    inQuotes = true
                    quoteChar = ch
                }
                !inQuotes && ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    private val SENSITIVE_ARG_NAMES = setOf("--accessToken", "--session", "--clientToken", "--authToken")

    /**
     * Removes session material from JVM crash logs (hs_err*.log) and launcher crash reports.
     *
     * HotSpot records the whole command line verbatim in `hs_err` files, e.g.
     * `java_command: net.minecraft.client.main.Main --accessToken eyJhb... --uuid ...`.
     * Those files are archived and offered to the user through a Share action, so they must be
     * scrubbed before they are displayed, copied or shared. This covers:
     *  - `--accessToken <v>` / `--accessToken=<v>` and the other sensitive CLI names,
     *  - any remaining JWT-shaped token (three dot-separated base64url segments),
     *  - `-D<name>=<value>` for obviously secret system properties.
     */
    fun redactCrashReport(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        // CLI forms, both "name value" and "name=value", anywhere in a line.
        for (name in SENSITIVE_ARG_NAMES) {
            val sep = Regex.escape(name)
            out = out.replace(Regex("($sep)([ \\t]+)(\\S+)"), "$1$2$REDACTED")
            out = out.replace(Regex("($sep)=(\\S+)"), "$1=$REDACTED")
        }
        // JWT-shaped leftovers (header.payload.signature), even without a known flag in front.
        out = out.replace(
            Regex("(?<![A-Za-z0-9_-])[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}(?![A-Za-z0-9_-])"),
            REDACTED
        )
        // Secret-bearing system properties.
        out = out.replace(
            Regex("(-D(?:[A-Za-z0-9_.]*)(?:token|secret|password|session)[A-Za-z0-9_.]*=)(\\S+)", RegexOption.IGNORE_CASE),
            "$1$REDACTED"
        )
        return out
    }

    /**
     * Removes session/access tokens from anything that may be logged, copied or shared.
     * Covers the separate form (`--accessToken <value>`) and the inline form
     * (`--accessToken=<value>`), which JOptSimple-style parsers such as Minecraft's also accept.
     */
    fun redactSensitiveArgs(args: List<String>): List<String> {
        val redacted = ArrayList<String>(args.size)
        var hideNext = false
        for (arg in args) {
            if (hideNext) {
                redacted.add(REDACTED)
                hideNext = false
                continue
            }
            val name = arg.substringBefore('=')
            when {
                name !in SENSITIVE_ARG_NAMES -> redacted.add(arg)
                arg.contains('=') -> redacted.add("$name=$REDACTED")
                else -> {
                    redacted.add(arg)
                    hideNext = true
                }
            }
        }
        return redacted
    }

    /** True when [text] still contains a token-shaped value for a credential argument, or a known token. */
    fun containsSensitiveToken(text: String, knownTokens: Collection<String> = emptyList()): Boolean {
        val tokenArg = Regex("""--(?:accessToken|session|clientToken|authToken)[= ]([^\s"']+)""")
        val allowed = setOf(REDACTED, TOKEN_PLACEHOLDER, "0")
        if (tokenArg.findAll(text).any { it.groupValues[1].isNotBlank() && it.groupValues[1] !in allowed }) {
            return true
        }
        return knownTokens.any { token -> token.length >= 8 && text.contains(token) }
    }

    const val REDACTED = "***"

    /** Written into the on-disk launch config in place of the real session token. */
    const val TOKEN_PLACEHOLDER = "__KRYON_SESSION_TOKEN__"

    private val JAVA9_PLUS_OPENS = listOf(
        "--add-exports=java.desktop/java.awt=ALL-UNNAMED",
        "--add-exports=java.desktop/java.awt.peer=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.awt.image=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.java2d=ALL-UNNAMED",
        "--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.awt=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.awt.event=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.awt.datatransfer=ALL-UNNAMED",
        "--add-exports=java.desktop/sun.font=ALL-UNNAMED",
        "--add-exports=java.base/sun.security.action=ALL-UNNAMED",
        "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
        "--add-opens=java.desktop/sun.font=ALL-UNNAMED",
        "--add-opens=java.desktop/sun.java2d=ALL-UNNAMED",
        "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens=java.base/java.net=ALL-UNNAMED"
    )
}
