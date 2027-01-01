package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.performance.ShaderMobileTuner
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

    /**
     * Resolve the renderer used for both the launch arguments and native library paths.
     * Active shaders need a modern GL stack. The caller must pass a proven capability
     * decision (the production launch path uses the GPU probe); unknown capability must
     * be passed as false rather than assumed supported.
     */
    fun resolveShaderRenderer(
        requested: RendererBackend,
        instanceDir: File,
        shaderRendererSupported: Boolean = true,
        rendererAvailable: (RendererBackend) -> Boolean = { true }
    ): RendererBackend {
        val modern = requested == RendererBackend.MOBILE_GLUES ||
            requested == RendererBackend.NG_GL4ES ||
            requested == RendererBackend.ZINK
        return when {
            !shaderRendererSupported && modern -> RendererBackend.GL4ES
            shaderRendererSupported &&
                (requested == RendererBackend.GL4ES || requested == RendererBackend.NG_GL4ES) &&
                ShaderMobileTuner.hasActiveShaderPack(instanceDir) &&
                rendererAvailable(RendererBackend.MOBILE_GLUES) -> RendererBackend.MOBILE_GLUES
            else -> requested
        }
    }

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
        inProcessJli: Boolean = true,
        /** False when GPU capability is unknown or cannot host the modern shader renderer. */
        shaderRendererSupported: Boolean = true,
        /** Renderer packs installed on this device; used before selecting shader paths. */
        rendererAvailable: (RendererBackend) -> Boolean = { true }
    ): LaunchSpec {
        val requestedRenderer = if (instance.settings.renderer == RendererBackend.AUTO) {
            plan.recommendedRenderer
        } else {
            instance.settings.renderer
        }
        // Keep this decision in one pure helper. The caller uses the same resolved
        // backend to find the renderer library and build LD_LIBRARY_PATH; otherwise
        // an active pack could select MobileGlues while loading a GL4ES .so.
        val effectiveRenderer = resolveShaderRenderer(
            requestedRenderer,
            instanceDir,
            shaderRendererSupported,
            rendererAvailable
        )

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
            // MioLibPatcher ships BOTH a javaagent and helper classes that the
            // game-side classloader must be able to see. Field crash on MC 26.x
            // (Java 25, oshi 7.x FFM) was a NoClassDefFoundError for
            // com.mio.libpatcher.transformer.oshi.OshiLibcFunctionsStub thrown
            // from LinuxLibcFunctions.<clinit>: the agent had rewritten the class
            // to call its helper, but Fabric's Knot loader only defines classes
            // from the GAME classpath, so the helper was invisible and the whole
            // launch died at CrashReport.preload(). Keeping the agent jar out of
            // the classpath was the bug — it must be on both.
            mioPatcherJar?.let { add(it.absolutePath) }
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
            RendererBackend.NG_GL4ES -> rendererLibPath ?: "libng_gl4es.so"
            RendererBackend.GL4ES, RendererBackend.AUTO -> rendererLibPath ?: "libgl4es_114.so"
            RendererBackend.ZINK -> rendererLibPath ?: "libglxshim.so"
        }

        // Honor per-instance maxMemoryMb while enforcing 32-bit safety cap
        val hardHeapCeiling = if (!is64BitProcess) 700 else 4096
        val requestedHeapMb = instance.settings.maxMemoryMb.coerceIn(384, hardHeapCeiling)
        // A profile setting is not a promise to exceed the active tier/device budget. The plan
        // already includes the safe device ceiling; apply it to the actual launch args as well.
        val safePlanHeapMb = plan.recommendedMaxMemoryMb.coerceIn(384, hardHeapCeiling)
        // Version heap floor: modern Minecraft worlds (1.16+ chunk systems, 1.18+ worldgen
        // caches) need real headroom, so a tiny Potato/instance heap (512-768 MB) boots into
        // an OOM abort before the game shows anything. The floor only RAISES a heap below it,
        // never past the plan budget or the device ceiling — busy devices stay safe.
        val heapFloorMb = MinecraftVersion.parseOrNull(instance.minecraftVersion)?.recommendedHeapFloorMb ?: 0
        val effectiveHeapMb = minOf(
            maxOf(requestedHeapMb, minOf(heapFloorMb, safePlanHeapMb)),
            safePlanHeapMb,
            hardHeapCeiling
        )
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
        val jvmArgs = reconcileCdsWithAgents(buildList {
            add(if (jliNeedsExecutableArgv0) "$javaHomeDir/bin/java" else "java")
            addAll(effectiveJvmMemoryAndGcArgs)
            add("-XX:ErrorFile=$hsErrPath")

            // Field evidence for FPS dips: every pause lands in the instance's
            // gc.log (same root-level pattern as hs_err.log, so the existing
            // log-share flow can ship it). Java9+ uses -Xlog; Java8 (1.16.5-era)
            // uses -verbose:gc/-Xloggc. Unknown-to-old-JVM flags are harmless
            // anyway thanks to IgnoreUnrecognizedVMOptions in the base args.
            // GC file logging costs a flush per pause; on POTATO/LOW heaps
            // (512-1536 MB, GC every second or two while walking) that is a
            // steady stream of small writes to slow flash on the exact
            // devices that can least afford the hitch. Diagnostics keep GC
            // logging on BALANCED/HIGH only.
            if (plan.tier == PerformanceTier.BALANCED || plan.tier == PerformanceTier.HIGH) {
                val gcLogPath = File(instanceDir, "gc.log").absolutePath
                if (requiredJava >= 9) {
                    add("-Xlog:gc*:file=$gcLogPath:time,uptime")
                } else {
                    add("-verbose:gc")
                    add("-Xloggc:$gcLogPath")
                }
            }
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
                // Debug/DebugLoader were v0.6.5 spvc-crash diagnostics (fixed by
                // the pin above). Debug mode instruments the LWJGL native
                // bindings for diagnostics — per-call overhead on every GL entry
                // for zero production value; Zalith ships neither flag.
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
            // Pass every core (was capped at 6): the cap halved JIT/common-pool/
            // ergonomic parallelism on 8-core SoCs while Zalith and Mojo hand
            // HotSpot all cores — the same silicon the field FPS comparison runs
            // on. The "little-core jitter" rationale was never validated
            // (BENCHMARK_LOG has no rows); chunk meshing, Sodium workers and
            // ForkJoin commonPool all read this count.
            val procs = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            add("-XX:ActiveProcessorCount=$procs")

            // AppCDS (Java 17/21): map previously-loaded classes from a shared archive
            // instead of re-reading them from flash on every launch — the largest slice
            // of "Starting JVM" once JLI is alive. Dump run:
            // -XX:ArchiveClassesAtExit=<path> (ccstr path flag — NOT the boolean "+"
            // form, which aborts JVM startup); use run: -XX:SharedArchiveFile=<path>.
            // -Xshare:auto downgrades any stale/unusable archive (JRE update, changed
            // classpath) to a logged warning, so a bad archive can never block a launch.
            // Java 8 has no dynamic archiving (needs a separate dump run) — skipped.
            if (requiredJava >= 17 && !javaHomeDir.isNullOrBlank() && !cacheDirPath.isNullOrBlank()) {
                addAll(cdsArchiveArgs(requiredJava, javaHomeDir, File(cacheDirPath)))
            }

            if (account.useAuthlibInjector) {
                val target = when (account.authType) {
                    // Full injector API URL — the bare "ely.by" host made authlib-injector
                    // discover the API on the public site instead of authserver.ely.by,
                    // so logged-in accounts still failed to actually connect in-game.
                    AuthType.ELY_BY -> "https://authserver.ely.by/api/authlib-injector"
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
        }, requiredJava)
        // Wave 2: collapse duplicate keyed options (last wins, matching JVM
        // semantics) so the effective configuration is exactly what the log shows.
        val dedupedJvmArgs = JvmArgMerger.dedupe(jvmArgs)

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
                    // LIBGL_MIPMAP is deliberately NOT set: forcing the largest
                    // mip level (3) was a blur trick that traded image quality for
                    // GPU bandwidth (G4 — quality preservation). gl4es auto mips
                    // keep textures sharp; fill-rate wins come from render
                    // scale and the renderer matrix instead.
                    put("LIBGL_NOERROR", "1")
                    put("LIBGL_NOINTOVLHACK", "1")
                    put("LIBGL_NORMALIZE", "1")
                    put("LIBGL_NOBANNER", "1")
                    put("LIBGL_VSYNC", "0")
                    if (plan.tier == PerformanceTier.POTATO || plan.tier == PerformanceTier.LOW) {
                        put("LIBGL_SHRINK", "2")
                    }
                }
                RendererBackend.NG_GL4ES -> {
                    // NG-GL4ES contract, mirrored exactly from Zalith's NGGL4ESRenderer
                    // ("Krypton Wrapper"): GL 3.1 reported over the GPU's native GLES 3.1.
                    // libng_gl4es.so is dlopened via rendererLibPath and PojavRendererInit
                    // routes any libng_gl4es/libgl4es library through the gl4es internals.
                    // No LIBGL_MIPMAP — same G4 quality rule as the GL4ES arm.
                    put("POJAV_RENDERER", "opengles3")
                    put("LIBGL_ES", "3")
                    put("LIBGL_GL", "31")
                    put("LIBGL_USE_MC_COLOR", "1")
                    put("LIBGL_NORMALIZE", "1")
                    put("LIBGL_NOERROR", "1")
                    put("LIBGL_VSYNC", "0")
                }
                RendererBackend.MOBILE_GLUES -> {
                    put("POJAV_RENDERER", "opengles3_mobileglues")
                    put("LIBGL_ES", "3")
                    put("LIBGL_VSYNC", "0")
                    // SFPEW (SimpleFPEWrapper) sits in front of MobileGlues and
                    // traps the floating-point exceptions that crash <= 1.16.5
                    // on some GPUs. The wrapper loads libmobileglues.so itself;
                    // opt-in via the per-instance setting, off by default.
                    val eglLib = if (instance.settings.useSfpew) {
                        "libSimpleFPEWrapper.so"
                    } else {
                        "libmobileglues.so"
                    }
                    put("LIBGL_EGL", eglLib)
                    put("POJAVEXEC_EGL", eglLib)
                    val mgDir = mobileGluesDirPath ?: File(instanceDir, "mobileglues").absolutePath
                    put("MG_DIR_PATH", mgDir)
                }
                RendererBackend.ZINK -> {
                    // Kopper Zink contract (mirrors Zalith GameLauncher): GLX shim over
                    // the Mesa zink Gallium driver, exposing desktop GL 4.6 / GLSL 460.
                    put("POJAV_RENDERER", "opengles3_desktopgl_zink_kopper")
                    put("LIBGL_ES", "3")
                    put("POJAVEXEC_EGL", "libEGL_mesa.so")
                    // Same rule as the GL backends: let the game present as soon as it has a
                    // frame. Without these two, zink inherits the driver's vblank wait, so
                    // every frame costs a full refresh interval no matter how fast the GPU is
                    // — 60 FPS on a 120 Hz panel, 30 on a 60 Hz one.
                    put("vblank_mode", "0")
                    put("MESA_VK_WSI_PRESENT_MODE", "immediate")
                    engineDir?.takeIf { it.isNotBlank() }?.let { dir ->
                        val eglFile = File(dir, "libEGL_mesa.so")
                        if (eglFile.isFile) put("SDL_EGL_LIBRARY", eglFile.absolutePath)
                    }
                    put("LIB_MESA_NAME", "libglxshim.so")
                    put("MESA_LOADER_DRIVER_OVERRIDE", "zink")
                    put("MESA_GL_VERSION_OVERRIDE", "4.6")
                    put("MESA_GLSL_VERSION_OVERRIDE", "460")
                    put("force_glsl_extensions_warn", "true")
                    put("allow_higher_compat_version", "true")
                    put("allow_glsl_extension_directive_midshader", "true")
                    // Our engine libs live in files/native_engine (not the app's native
                    // dir like Zalith's) — point Mesa's DRI loader at them explicitly so
                    // libzink_dri.so resolves at runtime.
                    engineDir?.takeIf { it.isNotBlank() }?.let { put("LIBGL_DRIVERS_PATH", it) }
                    if (!cacheDirPath.isNullOrBlank()) put("MESA_GLSL_CACHE_DIR", cacheDirPath)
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
            // P1 Dynamic Resolution Scaling: tell the game process that the
            // launcher-side controller is live and where its floor is. The
            // stepping itself happens through the SurfaceView resize path —
            // KRYON_RESOLUTION_SCALE above is launch-time only and stays the
            // hard ceiling (the controller never renders above it).
            // v0.7.21: DRS runs on every tier (and during shader sessions) —
            // the setting alone is the gate; the controller never exceeds the
            // pinned scale either way.
            if (instance.settings.dynamicResolution) {
                put("KRYON_DYNAMIC_SCALE", "1")
                // Was hardcoded "50" — above the whole ceiling on a 40% POTATO
                // profile. The plan's SoC/tier floor wins; legacy rule otherwise.
                val minScale = plan.drsFloorPercent
                    ?: minOf(50, (instance.settings.resolutionScalePercent - 10).coerceAtLeast(25))
                put("KRYON_MIN_SCALE", minScale.coerceIn(25, instance.settings.resolutionScalePercent.coerceAtLeast(30)).toString())
            }
            // The launch config's DRS gate needs the tier outside this builder
            // (KryonViewModel builds PendingLaunchConfig after the spec exists).
            put("KRYON_TIER", plan.tier.name)
            // v0.7.23 peak-perf: the game-side bridge reads this natively right
            // before JLI_Launch to pin the future Minecraft main thread to the
            // big cluster (kryon_bridge.c). "0" opts out; "1" (default) = pin
            // when the SoC has a distinct big cluster.
            put("KRYON_BIGCORE", "1")
        }

        return LaunchSpec(
            instanceId = instance.id,
            workingDir = instanceDir,
            mainClass = mainClass,
            requiredJavaMajor = requiredJava,
            lwjglVersion = lwjglVersion,
            jvmArgs = dedupedJvmArgs,
            gameArgs = gameArgs,
            environment = env,
            activeRenderer = effectiveRenderer,
            accountId = account.id,
            needsSessionToken = needsSession,
            inProcessJli = inProcessJli
        )
    }

    private fun applyHeapOverride(planJvmArgs: List<String>, targetHeapMb: Int): List<String> {
        // Preserve the plan's Xms:Xmx relationship. PotatoOptimizer ships a
        // fixed heap (Xms == Xmx) to kill expand/shrink GC hitches — when the
        // launch-time clamp lowers Xmx, Xms must fall with it (never above it:
        // Xms > Xmx aborts JVM startup). Legacy plans with a small Xms floor
        // keep min(Xms, target) exactly as before.
        val planXmsMb = planJvmArgs.firstOrNull { it.startsWith("-Xms") }
            ?.drop(4)?.removeSuffix("M")?.removeSuffix("m")?.toIntOrNull()
        val xmsMb = minOf(planXmsMb ?: 256, targetHeapMb)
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

    /** Dynamic CDS archives above this size are discarded and re-dumped (flash guard). */
    private const val MAX_CDS_ARCHIVE_BYTES = 400L * 1024 * 1024

    /**
     * JVM flags for dynamic AppCDS on Java 17/21/25 — any major >= 17 (empty list on Java 8 or when the
     * JRE/cache locations are unknown).
     *
     * Official two-step dynamic-CDS flow (openjdk `cds_globals.hpp` declares
     * `ArchiveClassesAtExit` as a **ccstr path**, NOT a boolean — the `-XX:+` form
     * aborts JVM startup with "Unexpected +/- setting in VM option"):
     *   dump run: `-XX:ArchiveClassesAtExit=<path>`  (clean exit writes the archive)
     *   use run:  `-XX:SharedArchiveFile=<path>`     (maps it read-only)
     *
     * The archive name embeds the exact JRE version (from the JRE's `release`
     * file) and the java.home path, so a JRE upgrade or a second install naturally
     * switches to a fresh file; leftover `kryon-cds-*.jsa` files from older JREs are
     * swept to keep cache usage bounded. A missing / oversized / truncated archive
     * means this run dumps; a healthy one is only mapped, never rewritten.
     * `-Xshare:auto` keeps any stale or unusable archive a warning, never a crash.
     */
    internal fun cdsArchiveArgs(javaMajor: Int, javaHomeDir: String, cacheDir: File): List<String> {
        if (javaMajor < 17 || javaHomeDir.isBlank()) return emptyList()
        val versionTag = runCatching {
            File(javaHomeDir, "release").readLines()
                .firstOrNull { it.startsWith("JAVA_VERSION=") }
                ?.substringAfter('"')
                ?.substringBefore('"')
                ?.filter { it.isLetterOrDigit() || it == '.' }
                ?.take(16)
        }.getOrNull().orEmpty().ifBlank { "j$javaMajor" }
        val archive = File(cacheDir, "kryon-cds-$versionTag-${Integer.toHexString(javaHomeDir.hashCode())}.jsa")

        cacheDir.listFiles { f ->
            f.isFile && f.name.startsWith("kryon-cds-") && f.name != archive.name
        }?.forEach { stale -> runCatching { stale.delete() } }

        // Below MIN a "successful" dump is really a truncated/corrupt leftover — re-dump.
        val minHealthyBytes = 256L * 1024
        val needsDump = !archive.isFile ||
            archive.length() > MAX_CDS_ARCHIVE_BYTES ||
            archive.length() < minHealthyBytes
        if (needsDump) runCatching { archive.delete() }
        return buildList {
            add("-Xshare:auto")
            if (needsDump) {
                add("-XX:ArchiveClassesAtExit=${archive.absolutePath}")
            } else {
                add("-XX:SharedArchiveFile=${archive.absolutePath}")
            }
        }
    }

    /**
     * A dump run (`-XX:ArchiveClassesAtExit`) plus any `-javaagent` is fatal on
     * unpatched JDKs — the JVM aborts with "Must enable
     * AllowArchivingWithJavaAgent in order to run Java agent during CDS
     * dumping", which the player sees as "game stopped unexpectedly" right at
     * JLI_Launch (the launch never reaches the first frame). The agents are
     * real: authlib-injector (Ely.by), MioLibPatcher, cacio.
     *
     * JDK 20+ can dump with agents when the diagnostic opt-in is set;
     * JDK 17-19 cannot at all. A failed dump must never block a launch:
     * - Java ≥ 20 + agent → keep the dump and opt in.
     * - Java < 20 + agent  → drop the whole CDS set (no dump, no map).
     * - No agent / use run → untouched (mapping an archive with an agent is fine).
     *
     * Two pitfalls this function exists to avoid (both shipped at some point):
     * 1. POSITION: JLI stops parsing JVM options at the first non-option token
     *    (the main class). Appending the opt-in at the END of the list put it
     *    AFTER `mio.Wrapper`/`net.minecraft.client.main.Main`, so it became a
     *    program argument — the JVM never saw it, the flag stayed false, and
     *    every dump run died at init. The pair must be inserted BEFORE the
     *    main-class section ([jvmOptionsEnd]).
     * 2. LOCKED DIAGNOSTIC: `AllowArchivingWithJavaAgent` is KIND_DIAGNOSTIC
     *    and `UnlockDiagnosticVMOptions` defaults to false in product builds
     *    (`trueInDebug`), so passing the flag alone fails with "The unlock
     *    option must precede". Both tokens travel together, unlock first.
     */
    internal fun reconcileCdsWithAgents(args: List<String>, javaMajor: Int): List<String> {
        if (args.none { it.startsWith("-XX:ArchiveClassesAtExit=") }) return args
        if (args.none { it.startsWith("-javaagent") }) return args
        if (javaMajor >= 20) {
            val insertAt = jvmOptionsEnd(args)
            return args.subList(0, insertAt) +
                listOf("-XX:+UnlockDiagnosticVMOptions", "-XX:+AllowArchivingWithJavaAgent") +
                args.subList(insertAt, args.size)
        }
        return args.filterNot {
            it == "-Xshare:auto" ||
                it.startsWith("-XX:ArchiveClassesAtExit=") ||
                it.startsWith("-XX:SharedArchiveFile=")
        }
    }

    /**
     * Options in our argv that consume the NEXT token as their value. Used to
     * find where the JVM-option section ends: insert new `-XX:` flags after the
     * last option (and its separate value), i.e. immediately before the
     * main-class section — anywhere later is a program argument, not a JVM flag.
     */
    private val MULTI_TOKEN_JVM_OPTIONS = setOf(
        "-cp", "-classpath", "--add-exports", "--add-opens",
        "-jar", "-agentpath", "-agentlib"
    )

    internal fun jvmOptionsEnd(args: List<String>): Int {
        var lastOption = -1
        for (i in args.indices) {
            if (args[i].startsWith("-")) lastOption = i
        }
        if (lastOption < 0) return args.size
        val end = if (args[lastOption] in MULTI_TOKEN_JVM_OPTIONS) lastOption + 2 else lastOption + 1
        return end.coerceIn(0, args.size)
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
     * Freshly inspect free RAM and clamp the spec's `-Xmx`/`-Xms` so the heap survives
     * the launch moment even when the plan was computed minutes earlier (install →
     * launch flows can leave the device much busier than the plan assumed).
     *
     * Mirrors [com.kryon.launcher.core.performance.PotatoOptimizer.liveHeapBudgetMb]:
     * 80 % of free RAM minus 128 MB launcher/surface headroom, floored at 384 MB, and
     * never above 55 % of total RAM (4096 MB cap). Never raises the heap above what the
     * plan already chose.
     */
    fun clampJvmHeapToAvailableRam(
        jvmArgs: List<String>,
        totalRamMb: Int,
        availableRamMb: Int
    ): List<String> {
        if (totalRamMb <= 0 || availableRamMb <= 0) return jvmArgs
        val ceilingMb = minOf((totalRamMb * 55) / 100, 4096).coerceAtLeast(384)
        val budgetMb = (((availableRamMb * 0.80).toInt() - 128).coerceIn(384, 4096)).coerceAtMost(ceilingMb)
        var newMaxMb = -1
        var newMinMb = -1
        jvmArgs.forEach { arg ->
            if (arg.startsWith("-Xmx")) arg.drop(4).removeSuffix("M").removeSuffix("m").toIntOrNull()?.let { newMaxMb = it }
            if (arg.startsWith("-Xms")) arg.drop(4).removeSuffix("M").removeSuffix("m").toIntOrNull()?.let { newMinMb = it }
        }
        if (newMaxMb <= 0) return jvmArgs
        val clampedMax = minOf(newMaxMb, budgetMb)
        if (clampedMax >= newMaxMb) return jvmArgs
        val clampedMin = if (newMinMb > 0) minOf(newMinMb, clampedMax) else -1
        return jvmArgs.map { arg ->
            when {
                arg.startsWith("-Xmx") -> "-Xmx${clampedMax}M"
                arg.startsWith("-Xms") && clampedMin > 0 -> "-Xms${clampedMin}M"
                else -> arg
            }
        }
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
