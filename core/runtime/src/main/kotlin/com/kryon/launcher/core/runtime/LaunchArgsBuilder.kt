package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.OptimizationPlan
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
        /**
         * Android's JLI build (Pojav/Zalith contract) is entered in-process through
         * dlopen("libjli.so") + JLI_Launch(), so no new process image is loaded and argv[0] is
         * only a label. Default to that form on Android.
         *
         * Why re-exec must still be prevented (OpenJDK 21 java_md.c, verified against source and
         * reproduced with a real launcher):
         *  - `RequiresSetenv()` returns TRUE when LD_LIBRARY_PATH (a) is non-null, (b) is not
         *    already prefixed by dirname(jvmpath), and (c) contains a "lib/client" or "lib/server"
         *    entry that really holds libjvm.so. SETENV_REQUIRED is defined unconditionally in
         *    java_md.c, so this applies to any Unix build, Android included.
         *  - On TRUE, JLI `putenv()`s a new LD_LIBRARY_PATH and calls `execve(execname, argv, envp)`.
         *  - `execname` is NOT argv[0]: `SetExecname()` reads `/proc/self/exe` on Linux (argv[0] is
         *    only a FindExecName fallback). Inside an Android app process that resolves to the
         *    app_process zygote binary at `/system/bin/app_process64`, so a re-exec would restart
         *    the app process rather than run bin/java.
         * So the protection is "never let RequiresSetenv() become TRUE", not "keep argv[0] short".
         */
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

            // Deliberately no --add-exports for the main class.
            //
            // The previous code derived "module" and "package" from the same dotted string and
            // emitted `--add-exports <pkg>/<pkg>=ALL-UNNAMED`. That is never a valid option:
            //   * Minecraft and Fabric/Forge launch from the class path, i.e. from the unnamed
            //     module. They are not JPMS modules at all, and nothing outside the JDK needs an
            //     export.
            //   * even for a real module the option means <module>/<package>, and a module name is
            //     not a package name.
            // The launcher therefore handed Java `net.minecraft.client.main/net.minecraft.client.main`
            // for 1.21.1, and Java answered:
            //   WARNING: Unknown module: net.minecraft.client.main specified to --add-exports
            // That warning is cosmetic. Verified against OpenJDK's libjli ParseArguments (java.c):
            // a long module option is forwarded to the VM with AddLongFormOption() regardless of
            // whether the module exists, and StartupErrors/WARNING output does not set *pret, so the
            // launcher keeps going and the VM starts. The same warning shows up in Cassandra,
            // Quarkus/JBang and Forge logs. It is still noise that points a user at a module system
            // the launch never uses, and it appeared on every single launch.
            //
            // Nothing is lost by dropping it: --add-exports only opens JDK-internal packages to the
            // unnamed module, and this launcher never needed the JDK-internal packages of the game's
            // own package. The JDK exports that *are* required (java.desktop/java.awt, sun.awt.*,
            // java.base/sun.security.action, ...) are still emitted explicitly below.


            add("-Djava.library.path=$libPathValue")
            add("-Dorg.lwjgl.librarypath=${lwjglNativesDir ?: engineDir ?: libPathValue}")
            add("-Dorg.lwjgl.opengl.libname=$rendererLibNameOrPath")
            if (openAlPath != null) add("-Dorg.lwjgl.openal.libname=$openAlPath")
            if (freetypePath != null) add("-Dorg.lwjgl.freetype.libname=$freetypePath")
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
            add("-XX:ActiveProcessorCount=${Runtime.getRuntime().availableProcessors().coerceAtLeast(1)}")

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
                    put("LIBGL_MIPMAP", "3")
                    put("LIBGL_NOERROR", "1")
                    put("LIBGL_NOINTOVLHACK", "1")
                    put("LIBGL_NORMALIZE", "1")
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

            put("ALSOFT_DRIVERS", "opensl")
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

    /**
     * Arguments whose values identify a person or grant access, and must never leave the device in
     * a log or a diagnostics archive.
     *
     * `--username` and `--uuid` are included because they are personal identifiers: a support
     * report does not need them to be useful, and the user is being asked to share it publicly.
     * They are still passed to the game untouched - only their rendering in logs/reports is affected.
     */
    private val SENSITIVE_ARG_NAMES = setOf(
        "--accessToken", "--session", "--clientToken", "--authToken",
        "--username", "--uuid"
    )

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
     * Splits a combined JVM+game argv into the two halves the diagnostics report shows separately.
     *
     * This used to be done in the app layer as `dropWhile { !it.contains('.') }.drop(1)`, which is
     * wrong for every real launch: the first argument is already `-javaagent:<path>/MioLibPatcher.jar`
     * or `-Djava.library.path=/data/...`, both of which contain a dot, so the "split" fired on
     * argument 0 and the report printed the entire JVM argv - classpath included - under
     * "Game arguments". The main-class token is the only honest delimiter, and the arguments after
     * it are exactly the ones Minecraft's own option parser sees.
     *
     * @param combined argv as handed to JLI (`LaunchSpec.jvmArgs + LaunchSpec.gameArgs`).
     */
    fun splitCombinedArgv(combined: List<String>): Pair<List<String>, List<String>> {
        if (combined.isEmpty()) return emptyList<String>() to emptyList()

        // The main class is the first bare token that is not the *value* of a preceding flag.
        // `-cp`/`-classpath`/`--class-path` take a value, and that value is itself a bare token
        // (e.g. "/a.jar:/b.jar") - so a naive "first token without a leading dash" search splits at
        // the classpath instead of at the main class.
        val valueTakingFlags = setOf("-cp", "-classpath", "--class-path")
        var index = 0
        while (index < combined.size) {
            val token = combined[index]
            if (token.startsWith("-")) {
                index += if (token in valueTakingFlags) 2 else 1
                continue
            }
            return combined.take(index) to combined.drop(index + 1)
        }
        // No main class at all (flags only, or a trailing flag value): everything is JVM argv and
        // no game arguments are invented.
        return combined to emptyList()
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
