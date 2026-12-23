package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class LaunchArgsBuilderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `active shaderpack upgrades GL4ES to MobileGlues so Iris can run`() {
        // Batch8 open item: non-BSL shaderpacks fail on the potato stack — the
        // potato stack is GL4ES, and Iris needs a modern GL. With an active pack
        // the launch must route through MobileGlues even when GL4ES is pinned.
        val account = Account(
            id = "acc-2",
            username = "KryonDev",
            uuid = "00000000-0000-0000-0000-000000000002",
            authType = AuthType.ELY_BY,
            accessToken = "token",
            useAuthlibInjector = false
        )
        val plan = OptimizationPlan(
            tier = PerformanceTier.POTATO,
            suggestedMcVersion = "1.21.1",
            recommendedMaxMemoryMb = 768,
            recommendedRenderer = RendererBackend.GL4ES,
            resolutionScalePercent = 50,
            targetFpsCap = 30,
            enableReducedLauncherAnimations = true,
            jvmArgs = listOf("-Xms256M", "-Xmx768M"),
            tips = emptyList()
        )
        val prepared = PreparedGameFiles(
            minecraftVersion = "1.21.1",
            mainClass = "net.minecraft.client.main.Main",
            requiredJavaMajor = 21,
            assetIndexId = "17",
            assetsDirPath = "/data/assets",
            clientJarPath = "/data/1.21.1.jar",
            classpathJars = listOf("/data/1.21.1.jar")
        )
        val gl4esInstance = MinecraftInstance(
            id = "shader-test",
            name = "Shaders",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.VANILLA,
            settings = com.kryon.launcher.core.model.InstanceSettings(
                renderer = RendererBackend.GL4ES
            )
        )
        val instanceDir = Files.createTempDirectory("kryon-shader-renderer").toFile()
        try {
            File(File(instanceDir, "config").apply { mkdirs() }, "iris.properties")
                .writeText("enableShaders=true\nshaderPack=bsl.zip\n")

            val spec = LaunchArgsBuilder.build(
                instance = gl4esInstance,
                instanceDir = instanceDir,
                account = account,
                plan = plan,
                authlibInjectorJarPath = "/data/authlib-injector.jar",
                preparedGameFiles = prepared
            )

            assertEquals("GL4ES must be upgraded to MobileGlues with an active shaderpack",
                RendererBackend.MOBILE_GLUES, spec.activeRenderer)
            assertEquals("opengles3_mobileglues", spec.environment["POJAV_RENDERER"])
            assertEquals("3", spec.environment["LIBGL_ES"])
        } finally {
            instanceDir.deleteRecursively()
        }
    }

    @Test
    fun `maps GL4ES and MobileGlues to exact Zalith POJAV_RENDERER environment contract`() {
        val account = Account(
            id = "acc-1",
            username = "KryonDev",
            uuid = "00000000-0000-0000-0000-000000000001",
            authType = AuthType.ELY_BY,
            accessToken = "super-secret-token",
            useAuthlibInjector = true
        )
        val plan = OptimizationPlan(
            tier = PerformanceTier.POTATO,
            suggestedMcVersion = "1.16.5",
            recommendedMaxMemoryMb = 768,
            recommendedRenderer = RendererBackend.GL4ES,
            resolutionScalePercent = 50,
            targetFpsCap = 30,
            enableReducedLauncherAnimations = true,
            jvmArgs = listOf("-Xms256M", "-Xmx768M", "-XX:+UseSerialGC"),
            tips = emptyList()
        )
        val prepared = PreparedGameFiles(
            minecraftVersion = "1.21.1",
            mainClass = "net.fabricmc.loader.impl.launch.knot.KnotClient",
            requiredJavaMajor = 21,
            assetIndexId = "17",
            assetsDirPath = "/data/assets",
            clientJarPath = "/data/1.21.1.jar",
            classpathJars = listOf("/data/fabric.jar", "/data/1.21.1.jar")
        )

        val gl4esInstance = MinecraftInstance(
            id = "survival-1",
            name = "Survival",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            settings = com.kryon.launcher.core.model.InstanceSettings(
                maxMemoryMb = 2048,
                customJvmArgs = "-Xms2G -Xmx4096M -XX:+UseParallelGC -Dcustom.option=kept"
            )
        )
        val gl4esSpec = LaunchArgsBuilder.build(
            instance = gl4esInstance,
            instanceDir = File("/data/instances/survival-1"),
            account = account,
            plan = plan,
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = prepared,
            lwjglOverrideJars = listOf("/data/lwjgl.jar"),
            rendererLibPath = "/data/native_engine/libgl4es_114.so",
            ldLibraryPath = "/data/native_engine:/data/jre/lib"
        )
        assertEquals("opengles2", gl4esSpec.environment["POJAV_RENDERER"])
        assertEquals("2", gl4esSpec.environment["LIBGL_ES"])
        assertEquals("1", gl4esSpec.environment["LIBGL_NOERROR"])
        // Potato tier restores Zalith's opengles2 mipmap contract: LIBGL_MIPMAP=3 is
        // a deliberate quality-for-FPS trade (mip level 3 halves texture bandwidth on
        // distant surfaces; potato GPUs are fill-rate/bandwidth bound, so this is a
        // net FPS win exactly where a little blur is acceptable).
        assertEquals("3", gl4esSpec.environment["LIBGL_MIPMAP"])
        // Potato-tier GL4ES gets the verified texture-shrinking knob (gl4es USAGE.md:
        // "2: only textures which one size > 512 are / 2").
        assertEquals("2", gl4esSpec.environment["LIBGL_SHRINK"])
        // P1 DRS env contract: Potato tier + default-on setting tells the game
        // process that dynamic resolution is live, its50% floor, and the tier
        // (KryonViewModel's launch-config DRS gate reads KRYON_TIER).
        assertEquals("1", gl4esSpec.environment["KRYON_DYNAMIC_SCALE"])
        assertEquals("50", gl4esSpec.environment["KRYON_MIN_SCALE"])
        assertEquals("POTATO", gl4esSpec.environment["KRYON_TIER"])
        // v0.7.23: the game-side bridge reads this natively before JLI_Launch
        // to pin the future Minecraft main thread to the big cluster.
        assertEquals("1", gl4esSpec.environment["KRYON_BIGCORE"])
        assertTrue(gl4esSpec.jvmArgs.contains(
            "-javaagent:/data/authlib-injector.jar=https://authserver.ely.by/api/authlib-injector"
        ))
        assertTrue(gl4esSpec.jvmArgs.contains("-Dorg.lwjgl.opengl.libname=/data/native_engine/libgl4es_114.so"))
        assertTrue(gl4esSpec.jvmArgs.contains("-Xmx768M"))
        assertFalse(gl4esSpec.jvmArgs.contains("-Xmx4096M"))
        assertFalse(gl4esSpec.jvmArgs.contains("-XX:+UseParallelGC"))
        assertTrue(gl4esSpec.jvmArgs.contains("-Dcustom.option=kept"))
        // Field diagnostics: every launch streams GC pauses to the instance's
        // gc.log (Java 9+ form; Java 8 instances get -verbose:gc instead).
        assertTrue(gl4esSpec.jvmArgs.any { it.startsWith("-Xlog:gc*:file=") })
        assertTrue(gl4esSpec.jvmArgs.any { it.startsWith("-Xlog:gc*:file=") && it.endsWith("gc.log:time,uptime") })

        val mgInstance = gl4esInstance.copy(
            settings = gl4esInstance.settings.copy(renderer = RendererBackend.MOBILE_GLUES, maxMemoryMb = 2048)
        )
        val mgSpec = LaunchArgsBuilder.build(
            instance = mgInstance,
            instanceDir = File("/data/instances/survival-1"),
            account = account,
            plan = plan,
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = prepared,
            rendererLibPath = "/data/native_engine/libmobileglues.so",
            mobileGluesDirPath = "/data/mobileglues"
        )
        assertEquals("opengles3_mobileglues", mgSpec.environment["POJAV_RENDERER"])
        assertEquals("3", mgSpec.environment["LIBGL_ES"])
        assertEquals("libmobileglues.so", mgSpec.environment["POJAVEXEC_EGL"])
        assertEquals("libmobileglues.so", mgSpec.environment["LIBGL_EGL"])
        assertEquals("/data/mobileglues", mgSpec.environment["MG_DIR_PATH"])
        // gl4es knobs must never leak into the MobileGlues environment contract —
        // the mipmap trick belongs to the opengles2/gl4es path only (Zalith's
        // setRendererEnv), never to the modern renderer.
        assertFalse(mgSpec.environment.containsKey("LIBGL_SHRINK"))
        assertFalse(mgSpec.environment.containsKey("LIBGL_MIPMAP"))
        // The instance request cannot exceed the active plan's safe heap budget.
        assertTrue(mgSpec.jvmArgs.contains("-Xmx768M"))

        // Redact sensitive token from logged args
        val redacted = LaunchArgsBuilder.redactSensitiveArgs(mgSpec.jvmArgs + mgSpec.gameArgs)
        assertFalse(redacted.contains("super-secret-token"))
        assertTrue(redacted.contains("***"))
    }

    @Test
    fun `ng gl4es renderer emits the Zalith Krypton Wrapper contract`() {
        // P0-A: NG-GL4ES mirrors Zalith's NGGL4ESRenderer exactly — GL 3.1 reported
        // over the GPU's native GLES 3.1 — and carries the same tier-gated mipmap
        // trade-off as the GL4ES arm on Potato/Low (it is the same gl4es translator
        // under the hood, so LIBGL_MIPMAP=3 buys the same fill-rate headroom).
        val account = Account(
            id = "acc-1",
            username = "KryonDev",
            uuid = "00000000-0000-0000-0000-000000000001",
            authType = AuthType.ELY_BY,
            accessToken = "token",
            useAuthlibInjector = false
        )
        val plan = OptimizationPlan(
            tier = PerformanceTier.POTATO,
            suggestedMcVersion = "1.21.1",
            recommendedMaxMemoryMb = 768,
            recommendedRenderer = RendererBackend.NG_GL4ES,
            resolutionScalePercent = 75,
            targetFpsCap = 260,
            enableReducedLauncherAnimations = true,
            jvmArgs = listOf("-Xms256M", "-Xmx768M"),
            tips = emptyList()
        )
        val prepared = PreparedGameFiles(
            minecraftVersion = "1.21.1",
            mainClass = "net.minecraft.client.main.Main",
            requiredJavaMajor = 21,
            assetIndexId = "17",
            assetsDirPath = "/data/assets",
            clientJarPath = "/data/1.21.1.jar",
            classpathJars = listOf("/data/1.21.1.jar")
        )
        val instance = MinecraftInstance(
            id = "mali-1",
            name = "Mali",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.VANILLA,
            settings = com.kryon.launcher.core.model.InstanceSettings(renderer = RendererBackend.NG_GL4ES)
        )
        val spec = LaunchArgsBuilder.build(
            instance = instance,
            instanceDir = File("/data/instances/mali-1"),
            account = account,
            plan = plan,
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = prepared,
            rendererLibPath = "/data/native_engine/libng_gl4es.so"
        )
        assertEquals(RendererBackend.NG_GL4ES, spec.activeRenderer)
        assertEquals("opengles3", spec.environment["POJAV_RENDERER"])
        assertEquals("3", spec.environment["LIBGL_ES"])
        assertEquals("31", spec.environment["LIBGL_GL"])
        assertEquals("1", spec.environment["LIBGL_USE_MC_COLOR"])
        // NG's own env stays exactly Zalith's NGGL4ESRenderer contract.
        assertEquals("1", spec.environment["LIBGL_NORMALIZE"])
        assertEquals("1", spec.environment["LIBGL_NOERROR"])
        assertEquals("3", spec.environment["LIBGL_MIPMAP"])
        // Zalith's NG contract has no shrink knob either — mirror it exactly.
        assertFalse(spec.environment.containsKey("LIBGL_SHRINK"))
        assertTrue(spec.jvmArgs.contains("-Dorg.lwjgl.opengl.libname=/data/native_engine/libng_gl4es.so"))
    }

    @Test
    fun `zink renderer emits the Kopper Zink Mesa-over-Vulkan contract`() {
        val account = Account(
            id = "acc-1",
            username = "KryonDev",
            uuid = "00000000-0000-0000-0000-000000000001",
            authType = AuthType.ELY_BY,
            accessToken = "super-secret-token",
            useAuthlibInjector = true
        )
        val plan = OptimizationPlan(
            tier = PerformanceTier.HIGH,
            suggestedMcVersion = "1.21.1",
            recommendedMaxMemoryMb = 4096,
            recommendedRenderer = RendererBackend.GL4ES,
            resolutionScalePercent = 100,
            targetFpsCap = 120,
            enableReducedLauncherAnimations = false,
            jvmArgs = listOf("-Xms1G", "-Xmx4096M"),
            tips = emptyList()
        )
        val prepared = PreparedGameFiles(
            minecraftVersion = "1.21.1",
            mainClass = "net.fabricmc.loader.impl.launch.knot.KnotClient",
            requiredJavaMajor = 21,
            assetIndexId = "17",
            assetsDirPath = "/data/assets",
            clientJarPath = "/data/1.21.1.jar",
            classpathJars = listOf("/data/fabric.jar", "/data/1.21.1.jar")
        )
        // The EGL guard checks for a real file — stage one so SDL_EGL_LIBRARY is emitted.
        val engineDir = java.nio.file.Files.createTempDirectory("kryon-zink-engine").toFile()
        try {
            File(engineDir, "libEGL_mesa.so").writeBytes(byteArrayOf(0x7f, 0x45, 0x4c, 0x46))
            val zinkInstance = MinecraftInstance(
                id = "vulkan-1",
                name = "Vulkan",
                minecraftVersion = "1.21.1",
                modLoader = ModLoader.FABRIC,
                settings = com.kryon.launcher.core.model.InstanceSettings(
                    renderer = RendererBackend.ZINK
                )
            )
            val spec = LaunchArgsBuilder.build(
                instance = zinkInstance,
                instanceDir = File("/data/instances/vulkan-1"),
                account = account,
                plan = plan,
                authlibInjectorJarPath = "/data/authlib-injector.jar",
                preparedGameFiles = prepared,
                rendererLibPath = File(engineDir, "libglxshim.so").absolutePath,
                nativeEngineDir = engineDir.absolutePath,
                cacheDirPath = "/data/cache",
                ldLibraryPath = engineDir.absolutePath
            )
            // Exact Kopper Zink renderer id consumed by the Zalith native bridge.
            assertEquals("opengles3_desktopgl_zink_kopper", spec.environment["POJAV_RENDERER"])
            assertEquals("3", spec.environment["LIBGL_ES"])
            assertEquals("libEGL_mesa.so", spec.environment["POJAVEXEC_EGL"])
            assertEquals(File(engineDir, "libEGL_mesa.so").absolutePath, spec.environment["SDL_EGL_LIBRARY"])
            assertEquals("libglxshim.so", spec.environment["LIB_MESA_NAME"])
            // Mesa zink driver override + desktop GL 4.6 / GLSL 460 exposure — parity
            // with Zalith's GameLauncher needsZinkDriverOverride block.
            assertEquals("zink", spec.environment["MESA_LOADER_DRIVER_OVERRIDE"])
            assertEquals("4.6", spec.environment["MESA_GL_VERSION_OVERRIDE"])
            assertEquals("460", spec.environment["MESA_GLSL_VERSION_OVERRIDE"])
            assertEquals("true", spec.environment["force_glsl_extensions_warn"])
            assertEquals("true", spec.environment["allow_higher_compat_version"])
            assertEquals("true", spec.environment["allow_glsl_extension_directive_midshader"])
            // Engine libs live in files/native_engine (unlike Zalith's app native dir) —
            // Mesa's DRI loader must be pointed there so libzink_dri.so resolves.
            assertEquals(engineDir.absolutePath, spec.environment["LIBGL_DRIVERS_PATH"])
            assertEquals("/data/cache", spec.environment["MESA_GLSL_CACHE_DIR"])
            assertTrue(spec.jvmArgs.contains("-Dorg.lwjgl.opengl.libname=${File(engineDir, "libglxshim.so").absolutePath}"))
            // gl4es / MobileGlues knobs must never leak into the Zink contract.
            assertFalse(spec.environment.containsKey("LIBGL_SHRINK"))
            assertFalse(spec.environment.containsKey("LIBGL_MIPMAP"))
            assertFalse(spec.environment.containsKey("MG_DIR_PATH"))
        } finally {
            engineDir.deleteRecursively()
        }
    }

    @Test
    fun `gl4es potato knobs stay off for non-potato tiers`() {
        val balancedPlan = OptimizationPlan(
            tier = PerformanceTier.BALANCED,
            suggestedMcVersion = "1.21.1",
            recommendedMaxMemoryMb = 2048,
            recommendedRenderer = RendererBackend.GL4ES,
            resolutionScalePercent = 75,
            targetFpsCap = 60,
            enableReducedLauncherAnimations = false,
            jvmArgs = listOf("-Xms256M", "-Xmx2048M", "-XX:+UseG1GC"),
            tips = emptyList()
        )
        val spec = LaunchArgsBuilder.build(
            instance = MinecraftInstance(
                id = "balanced-1",
                name = "Balanced",
                minecraftVersion = "1.21.1",
                modLoader = ModLoader.VANILLA,
                settings = com.kryon.launcher.core.model.InstanceSettings(renderer = RendererBackend.GL4ES)
            ),
            instanceDir = File("/data/instances/balanced-1"),
            account = Account("1", "Player", "00000000-0000-0000-0000-000000000002", AuthType.OFFLINE),
            plan = balancedPlan,
            authlibInjectorJarPath = ""
        )
        assertEquals("opengles2", spec.environment["POJAV_RENDERER"])
        // Texture shrinking is a Minimal-tier trade-off only; Balanced keeps full textures.
        assertFalse(spec.environment.containsKey("LIBGL_SHRINK"))
        // The mipmap trade-off is tier-gated to Potato/Low: Balanced/High keep gl4es
        // auto-mips and the sharp image those tiers exist for.
        assertFalse(spec.environment.containsKey("LIBGL_MIPMAP"))
    }

    @Test
    fun `clamps 32-bit heap safely regardless of instance setting`() {
        val instance = MinecraftInstance(
            id = "arm32",
            name = "32-bit",
            minecraftVersion = "1.16.5",
            modLoader = ModLoader.VANILLA
        ).let { it.copy(settings = it.settings.copy(maxMemoryMb = 2048)) }

        val plan = OptimizationPlan(
            tier = PerformanceTier.POTATO,
            suggestedMcVersion = "1.16.5",
            recommendedMaxMemoryMb = 640,
            recommendedRenderer = RendererBackend.GL4ES,
            resolutionScalePercent = 50,
            targetFpsCap = 30,
            enableReducedLauncherAnimations = true,
            jvmArgs = listOf("-Xms256M", "-Xmx640M"),
            tips = emptyList()
        )
        val spec = LaunchArgsBuilder.build(
            instance = instance,
            instanceDir = File("/data/instances/arm32"),
            account = Account("1", "Player", "00000000-0000-0000-0000-000000000003", AuthType.OFFLINE),
            plan = plan,
            authlibInjectorJarPath = "",
            is64BitProcess = false
        )
        assertTrue(spec.jvmArgs.contains("-Xmx640M"))
    }

    @Test
    fun `session token is never emitted verbatim and is redacted in both argument forms`() {
        val account = Account(
            id = "acc-1",
            username = "KryonDev",
            uuid = "00000000-0000-0000-0000-000000000001",
            authType = AuthType.MICROSOFT,
            accessToken = "secret-session-token-value"
        )
        val spec = LaunchArgsBuilder.build(
            instance = MinecraftInstance(id = "i1", name = "Test", minecraftVersion = "1.21.1", modLoader = ModLoader.VANILLA),
            instanceDir = File("/tmp/kryon-instance"),
            account = account,
            plan = basePlan(),
            authlibInjectorJarPath = "/tmp/authlib.jar"
        )

        assertFalse(spec.gameArgs.contains("secret-session-token-value"))
        assertTrue(spec.gameArgs.contains(LaunchArgsBuilder.TOKEN_PLACEHOLDER))
        assertTrue(spec.needsSessionToken)
        assertEquals("acc-1", spec.accountId)

        assertEquals(
            listOf("--username", "Dev", "--accessToken", LaunchArgsBuilder.REDACTED),
            LaunchArgsBuilder.redactSensitiveArgs(listOf("--username", "Dev", "--accessToken", "abc"))
        )
        assertEquals(
            listOf("--accessToken=${LaunchArgsBuilder.REDACTED}"),
            LaunchArgsBuilder.redactSensitiveArgs(listOf("--accessToken=abc"))
        )
        assertEquals(
            listOf("--session=${LaunchArgsBuilder.REDACTED}", "--version", "1.21.1"),
            LaunchArgsBuilder.redactSensitiveArgs(listOf("--session=abc", "--version", "1.21.1"))
        )
        assertTrue(LaunchArgsBuilder.containsSensitiveToken("--accessToken abc"))
        assertTrue(LaunchArgsBuilder.containsSensitiveToken("--accessToken=abc"))
        assertFalse(LaunchArgsBuilder.containsSensitiveToken("--accessToken ${LaunchArgsBuilder.REDACTED}"))
        assertFalse(LaunchArgsBuilder.containsSensitiveToken("--accessToken ${LaunchArgsBuilder.TOKEN_PLACEHOLDER}"))
    }

    @Test
    fun `android launch uses a bare argv0 label and keeps JRE lib dirs out of the process environment`() {
        val safeProcessPath = listOf(
            "/data/app/com.kryon.launcher-1/lib/arm64",
            "/data/user/0/com.kryon.launcher/files/native-engine"
        ).joinToString(File.pathSeparator)
        val spec = LaunchArgsBuilder.build(
            instance = MinecraftInstance(id = "i1", name = "Test", minecraftVersion = "1.21.1", modLoader = ModLoader.VANILLA),
            instanceDir = File("/tmp/kryon-instance"),
            account = Account(id = "a", username = "P", uuid = "0", authType = AuthType.OFFLINE, accessToken = "t"),
            plan = basePlan(),
            authlibInjectorJarPath = "/tmp/authlib.jar",
            javaHomeDir = "/data/user/0/com.kryon.launcher/files/runtimes/jre-21",
            ldLibraryPath = safeProcessPath
        )
        assertTrue(spec.inProcessJli)
        assertEquals("java", spec.jvmArgs.first())
        assertFalse(spec.jvmArgs.any { it.endsWith("/bin/java") })

        val desktopStyle = LaunchArgsBuilder.build(
            instance = MinecraftInstance(id = "i1", name = "Test", minecraftVersion = "1.21.1", modLoader = ModLoader.VANILLA),
            instanceDir = File("/tmp/kryon-instance"),
            account = Account(id = "a", username = "P", uuid = "0", authType = AuthType.OFFLINE, accessToken = "t"),
            plan = basePlan(),
            authlibInjectorJarPath = "/tmp/authlib.jar",
            javaHomeDir = "/opt/jdk-21",
            inProcessJli = false
        )
        assertEquals("/opt/jdk-21/bin/java", desktopStyle.jvmArgs.first())

        // The load-bearing invariant for OpenJDK 21: execname is /proc/self/exe, so a short argv[0]
        // is NOT what stops a re-exec. What stops it is RequiresSetenv() staying FALSE, which needs
        // the *process* environment to be free of any lib/server (or lib/client) dir holding
        // libjvm.so. Assert that the emitted environment really excludes the JRE lib dirs while the
        // dlopen-only path still has them.
        val jreLibDirs = listOf(
            "/data/user/0/com.kryon.launcher/files/runtimes/jre-21/lib",
            "/data/user/0/com.kryon.launcher/files/runtimes/jre-21/lib/server",
            "/data/user/0/com.kryon.launcher/files/runtimes/jre-21/lib/aarch64",
            "/data/user/0/com.kryon.launcher/files/runtimes/jre-21/lib/aarch64/server"
        )
        assertEquals(safeProcessPath, spec.environment["LD_LIBRARY_PATH"])
        val processLibPath = spec.environment["LD_LIBRARY_PATH"].orEmpty()
        jreLibDirs.forEach { dir ->
            assertFalse(
                "process LD_LIBRARY_PATH must not contain the JRE lib dir $dir",
                processLibPath.split(File.pathSeparator).any { it.trimEnd('/') == dir }
            )
        }
        // The dlopen-only path is populated by KryonViewModel from RendererPackManager, not by
        // build(), so assert the contract on the real producer instead of a value build() never sets.
        assertTrue(spec.runtimeLibraryPath.isEmpty())
    }

    @Test
    fun `Minecraft 26 uses explicit SDL3 library path with LWJGL loader diagnostics`() {
        val engineDir = "/data/user/0/com.kryon.launcher/files/runtimes/native_engine"
        val spec = LaunchArgsBuilder.build(
            instance = MinecraftInstance(
                id = "mc-26",
                name = "Minecraft 26",
                minecraftVersion = "26.3",
                modLoader = ModLoader.FABRIC
            ),
            instanceDir = File("/data/user/0/com.kryon.launcher/files/instances/mc-26"),
            account = Account(
                id = "offline",
                username = "Player",
                uuid = "00000000000000000000000000000001",
                authType = AuthType.OFFLINE
            ),
            plan = basePlan(),
            authlibInjectorJarPath = "",
            lwjglNativesDir = "/data/user/0/com.kryon.launcher/files/runtimes/lwjgl/3.4.1/natives",
            rendererLibPath = "$engineDir/libmobileglues.so",
            nativeEngineDir = engineDir
        )

        assertEquals("3.4.1", spec.lwjglVersion)
        assertTrue(spec.jvmArgs.contains("-Dorg.lwjgl.sdl.libname=$engineDir/libSDL3.so"))
        assertTrue(spec.jvmArgs.contains("-Dorg.lwjgl.spvc.libname=spirv-cross-c-shared"))
        // v0.7.23: the v0.6.5 spvc-crash diagnostics were removed — Debug mode
        // instruments every LWJGL binding call for zero production value.
        assertFalse(spec.jvmArgs.contains("-Dorg.lwjgl.util.Debug=true"))
        assertFalse(spec.jvmArgs.contains("-Dorg.lwjgl.util.DebugLoader=true"))
    }

    @Test
    fun `crash report redaction removes tokens that HotSpot writes into hs_err`() {
        // Real shape captured from a HotSpot hs_err log: the whole command line is recorded.
        val hsErr = """
            Command Line: -Xmx16M CrashMeKt --accessToken SECRET_TOKEN_ABC123 --session SECRET_SESSION_XYZ
            java_command: CrashMeKt --accessToken SECRET_TOKEN_ABC123 --session SECRET_SESSION_XYZ
            SerializeSCC: false
        """.trimIndent()
        val scrubbed = LaunchArgsBuilder.redactCrashReport(hsErr)
        assertFalse("raw token must not survive", scrubbed.contains("SECRET_TOKEN_ABC123"))
        assertFalse("raw session must not survive", scrubbed.contains("SECRET_SESSION_XYZ"))
        // Non-secret diagnostics have to stay readable, otherwise the report is useless.
        assertTrue(scrubbed.contains("java_command:"))
        assertTrue(scrubbed.contains("SerializeSCC: false"))
        assertTrue(scrubbed.contains("-Xmx16M"))

        // Inline form, bare JWT with no known flag, and secret-bearing system properties.
        assertEquals("x --accessToken=*** y", LaunchArgsBuilder.redactCrashReport("x --accessToken=abc123 y"))
        val jwt = "eyJhbGciOiJFUzI1NiJ9.eyJ4IjoxMjM0NTY3ODkwfQ.c2lnbmF0dXJlX2hlcmVfYWJj"
        val jwtScrubbed = LaunchArgsBuilder.redactCrashReport("stray $jwt here")
        assertFalse(jwtScrubbed.contains(jwt))
        assertTrue(LaunchArgsBuilder.redactCrashReport("stray $jwt here").contains("stray"))
        assertEquals("-Dsession.token=*** -Dfoo=bar", LaunchArgsBuilder.redactCrashReport("-Dsession.token=zzz9 -Dfoo=bar"))
        // Empty input must not blow up inside a crash handler.
        assertEquals("", LaunchArgsBuilder.redactCrashReport(""))
    }

    @Test
    fun `jli re-exec triggers are reported only for paths that actually contain libjvm`() {
        val root = File(System.getProperty("java.io.tmpdir"), "kryon-jli-${System.nanoTime()}")
        val emptyDir = File(root, "unrelated").apply { mkdirs() }
        val jvmDir = File(root, "lib/server").apply { mkdirs() }
        File(jvmDir, "libjvm.so").writeText("stub")
        try {
            assertEquals(
                listOf(jvmDir.absolutePath),
                LaunchArgsBuilder.jliReexecTriggers(listOf(emptyDir, jvmDir, File(root, "missing")).joinToString(File.pathSeparator))
            )
            assertTrue(LaunchArgsBuilder.jliReexecTriggers(emptyDir.absolutePath).isEmpty())
            assertTrue(LaunchArgsBuilder.jliReexecTriggers(null).isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `version heap floor raises tiny instance heaps but never exceeds the plan budget`() {
        val account = Account("1", "Player", "00000000-0000-0000-0000-000000000004", AuthType.OFFLINE)

        // Modern MC (1.21.1 floor = 1400) with a stale 400 MB instance setting: the floor
        // wins because the plan can afford it — this is the "Potato OOM at boot" fix.
        val modernTiny = MinecraftInstance(
            id = "floor-1", name = "Tiny", minecraftVersion = "1.21.1", modLoader = ModLoader.FABRIC,
            settings = com.kryon.launcher.core.model.InstanceSettings(maxMemoryMb = 400)
        )
        val modernSpec = LaunchArgsBuilder.build(
            instance = modernTiny,
            instanceDir = File("/data/instances/floor-1"),
            account = account,
            plan = basePlan(),
            authlibInjectorJarPath = ""
        )
        assertTrue(modernSpec.jvmArgs.contains("-Xmx1400M"))

        // The floor never exceeds the plan budget: a 768 MB plan stays at 768.
        val smallPlan = basePlan().copy(recommendedMaxMemoryMb = 768, jvmArgs = listOf("-Xms256M", "-Xmx768M"))
        val cappedSpec = LaunchArgsBuilder.build(
            instance = modernTiny,
            instanceDir = File("/data/instances/floor-1"),
            account = account,
            plan = smallPlan,
            authlibInjectorJarPath = ""
        )
        assertTrue(cappedSpec.jvmArgs.contains("-Xmx768M"))

        // Old MC (1.16.5 floor = 640) keeps a modest floor for 1 GB-class devices.
        val oldTiny = modernTiny.copy(
            minecraftVersion = "1.16.5",
            settings = com.kryon.launcher.core.model.InstanceSettings(maxMemoryMb = 400)
        )
        val oldPlan = basePlan().copy(recommendedMaxMemoryMb = 640, jvmArgs = listOf("-Xms256M", "-Xmx640M"))
        val oldSpec = LaunchArgsBuilder.build(
            instance = oldTiny,
            instanceDir = File("/data/instances/floor-1"),
            account = account,
            plan = oldPlan,
            authlibInjectorJarPath = ""
        )
        assertTrue(oldSpec.jvmArgs.contains("-Xmx640M"))
    }

    @Test
    fun `fixed-heap plans keep Xms equal to Xmx through the launch-time heap override`() {
        val account = Account("1", "Player", "00000000-0000-0000-0000-000000000004", AuthType.OFFLINE)
        // PotatoOptimizer ships Xms == Xmx (fixed heap = no SerialGC expand/shrink
        // hitch). When the launch-time override lowers the heap — stale instance
        // setting + version floor math here (400 MB → floor 1400, plan 1536) —
        // Xms must fall with Xmx: above it aborts JVM startup, back to a small
        // floor reintroduces the hitch.
        val fixedPlan = basePlan().copy(
            recommendedMaxMemoryMb = 1536,
            jvmArgs = listOf("-Xms1536M", "-Xmx1536M", "-XX:+UseSerialGC")
        )
        val instance = MinecraftInstance(
            id = "fixed-heap",
            name = "Fixed",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            settings = com.kryon.launcher.core.model.InstanceSettings(maxMemoryMb = 400)
        )
        val spec = LaunchArgsBuilder.build(
            instance = instance,
            instanceDir = File("/data/instances/fixed-heap"),
            account = account,
            plan = fixedPlan,
            authlibInjectorJarPath = ""
        )
        assertTrue(spec.jvmArgs.contains("-Xmx1400M"))
        val xms = spec.jvmArgs.first { it.startsWith("-Xms") }
        val xmx = spec.jvmArgs.first { it.startsWith("-Xmx") }
        assertEquals(xmx.replace("-Xmx", "-Xms"), xms)
    }

    @Test
    fun `clampJvmHeapToAvailableRam shrinks the heap to the live budget and never raises it`() {
        val args = listOf("-Xms512M", "-Xmx1536M", "-XX:+UseG1GC")

        // 1200 MB free → budget = 80% × 1200 − 128 = 832 MB: -Xmx must shrink to 832,
        // and -Xms must never end up above the new -Xmx.
        val clamped = LaunchArgsBuilder.clampJvmHeapToAvailableRam(args, totalRamMb = 4096, availableRamMb = 1200)
        assertTrue(clamped.contains("-Xmx832M"))
        assertTrue(clamped.contains("-Xms512M"))
        assertTrue(clamped.contains("-XX:+UseG1GC"))

        // Plenty of free RAM → the original list is returned untouched (never raises a
        // deliberately small heap, never rewrites args for no reason).
        val roomy = LaunchArgsBuilder.clampJvmHeapToAvailableRam(args, totalRamMb = 8192, availableRamMb = 5000)
        assertEquals(args, roomy)

        // Unknown profiling (0 values) → no-op.
        assertEquals(args, LaunchArgsBuilder.clampJvmHeapToAvailableRam(args, 0, 0))
    }

    @Test
    fun `dump run with a java agent opts in on Java21 and drops CDS on Java17`() {
        // Regression: agent + ArchiveClassesAtExit aborted EVERY launch at
        // JLI_Launch with "Must enable AllowArchivingWithJavaAgent…" — the
        // player saw "game stopped unexpectedly" before the first frame.
        //
        // The full realistic argv: JVM options, -cp + value, then the main
        // class. v0.7.11 appended the opt-in at the END (after the main class),
        // where JLI treats it as a program argument — the JVM never parsed it.
        val dumpRun = listOf(
            "java",
            "-Xshare:auto",
            "-XX:ArchiveClassesAtExit=/cache/kryon-cds-x.jsa",
            "-XX:+IgnoreUnrecognizedVMOptions",
            "-javaagent:/data/MioLibPatcher.jar",
            "-cp",
            "/data/lwjgl.jar:/data/game.jar",
            "mio.Wrapper",
            "net.minecraft.client.main.Main"
        )

        // Java 21 (user's crash): keep the dump, opt in to agent archiving.
        val fixed21 = LaunchArgsBuilder.reconcileCdsWithAgents(dumpRun, 21)
        assertTrue(fixed21.any { it.startsWith("-XX:ArchiveClassesAtExit=") })
        assertTrue("Java20+ dump with an agent must pass the opt-in flag",
            fixed21.contains("-XX:+AllowArchivingWithJavaAgent"))
        // Both tokens must land BEFORE the main class (JLI stops option parsing
        // at the first non-option token), and the unlock must precede the flag
        // (it is a locked diagnostic option in product builds).
        val mainIdx = fixed21.indexOf("mio.Wrapper")
        assertTrue("main class present in fixture", mainIdx > 0)
        val flagIdx = fixed21.indexOf("-XX:+AllowArchivingWithJavaAgent")
        val unlockIdx = fixed21.indexOf("-XX:+UnlockDiagnosticVMOptions")
        assertTrue("opt-in flag must precede the main class", flagIdx in 1 until mainIdx)
        assertTrue("unlock must be present", unlockIdx >= 1)
        assertTrue("unlock must precede the diagnostic flag", unlockIdx < flagIdx)
        // Nothing may be inserted between -cp and its value.
        val cpIdx = fixed21.indexOf("-cp")
        assertTrue("-cp keeps its value adjacent",
            fixed21[cpIdx + 1] == "/data/lwjgl.jar:/data/game.jar")

        // Java 17-19 cannot dump with an agent at all — drop the CDS set
        // instead of crashing; the next no-agent launch can still build it.
        val fixed17 = LaunchArgsBuilder.reconcileCdsWithAgents(dumpRun, 17)
        assertFalse(fixed17.any { it.startsWith("-XX:ArchiveClassesAtExit=") })
        assertFalse(fixed17.contains("-Xshare:auto"))
        assertFalse(fixed17.contains("-XX:+AllowArchivingWithJavaAgent"))

        // No agent → dump args untouched.
        val noAgent = listOf("-Xshare:auto", "-XX:ArchiveClassesAtExit=/cache/a.jsa")
        assertEquals(noAgent, LaunchArgsBuilder.reconcileCdsWithAgents(noAgent, 21))

        // Use run (mapped archive) + agent → untouched; mapping needs no opt-in.
        val useRun = listOf(
            "-Xshare:auto",
            "-XX:SharedArchiveFile=/cache/a.jsa",
            "-javaagent:/data/MioLibPatcher.jar"
        )
        assertEquals(useRun, LaunchArgsBuilder.reconcileCdsWithAgents(useRun, 21))
    }

    @Test
    fun `cds archive args dump on first run and only map a healthy existing archive`() {
        val javaHome = Files.createTempDirectory("kryon-jre").toFile()
        File(javaHome, "release").writeText("JAVA_VERSION=\"21.0.4\"\nIMPLEMENTOR=\"Test\"\n")
        val cache = Files.createTempDirectory("kryon-cache").toFile()

        // Fresh install: no archive yet → official dynamic-CDS dump run.
        // ArchiveClassesAtExit is a ccstr PATH flag (openjdk cds_globals.hpp);
        // the boolean "-XX:+ArchiveClassesAtExit" form aborts JVM startup.
        val fresh = LaunchArgsBuilder.cdsArchiveArgs(21, javaHome.absolutePath, cache)
        assertTrue(fresh.contains("-Xshare:auto"))
        val dumpFlag = fresh.firstOrNull { it.startsWith("-XX:ArchiveClassesAtExit=") }
        assertNotNull("dump run must carry -XX:ArchiveClassesAtExit=<path>", dumpFlag)
        val archivePath = dumpFlag!!.substringAfter('=')
        // The file name pins the exact JRE version so an upgrade starts a new archive.
        assertTrue(archivePath.contains("21.0.4"))
        assertFalse(fresh.any { it.startsWith("-XX:SharedArchiveFile=") })
        assertFalse(fresh.contains("-XX:+ArchiveClassesAtExit"))

        // Healthy archive (>= 256 KB) → mapped via SharedArchiveFile, never rewritten.
        File(archivePath).outputStream().use { out -> out.write(ByteArray(300 * 1024)) }
        val reuse = LaunchArgsBuilder.cdsArchiveArgs(21, javaHome.absolutePath, cache)
        assertTrue(reuse.contains("-Xshare:auto"))
        assertTrue(reuse.any { it.startsWith("-XX:SharedArchiveFile=") && it.endsWith(".jsa") })
        assertFalse(reuse.any { it.startsWith("-XX:ArchiveClassesAtExit=") })

        // Truncated leftover (< 256 KB) → discarded and re-dumped.
        File(archivePath).writeText("tiny")
        val retiny = LaunchArgsBuilder.cdsArchiveArgs(21, javaHome.absolutePath, cache)
        assertTrue(retiny.any { it.startsWith("-XX:ArchiveClassesAtExit=") })
        assertFalse(File(archivePath).exists())

        // Oversized archive → discarded so the next clean exit re-dumps a bounded one.
        java.io.RandomAccessFile(File(archivePath), "rw").use { raf ->
            raf.setLength(401L * 1024 * 1024)
        }
        val redump = LaunchArgsBuilder.cdsArchiveArgs(21, javaHome.absolutePath, cache)
        assertTrue(redump.any { it.startsWith("-XX:ArchiveClassesAtExit=") })
        assertFalse(File(archivePath).exists())
    }

    @Test
    fun `cds applies on java 25 so year-based releases get the startup archive too`() {
        // MC 26.x requires Java 25 — the dump-or-map lifecycle must work there
        // exactly as on 17/21, or the newest versions silently lose AppCDS.
        val javaHome25 = Files.createTempDirectory("kryon-jre25").toFile()
        File(javaHome25, "release").writeText("JAVA_VERSION=\"25.0.2\"\n")
        val cache25 = Files.createTempDirectory("kryon-cache25").toFile()

        val args = LaunchArgsBuilder.cdsArchiveArgs(25, javaHome25.absolutePath, cache25)
        assertTrue("Java 25 must get -Xshare:auto like 17/21", args.contains("-Xshare:auto"))
        val dump = args.firstOrNull { it.startsWith("-XX:ArchiveClassesAtExit=") }
        assertNotNull("Java 25 fresh install must run the dump pass", dump)
        assertTrue(
            "Archive name must pin the Java 25 JRE version",
            dump!!.substringAfter('=').contains("25.0.2")
        )

        // Same blank-home contract as the older majors.
        assertEquals(
            emptyList<String>(),
            LaunchArgsBuilder.cdsArchiveArgs(25, "", cache25)
        )
    }

    @Test
    fun `cds is skipped on java 8 and sweeps stale archives from other jres`() {
        val javaHome8 = Files.createTempDirectory("kryon-jre8").toFile()
        File(javaHome8, "release").writeText("JAVA_VERSION=\"1.8.0_392\"\n")
        val cache8 = Files.createTempDirectory("kryon-cache8").toFile()
        assertEquals(emptyList<String>(), LaunchArgsBuilder.cdsArchiveArgs(8, javaHome8.absolutePath, cache8))

        // A leftover archive from a different JRE must not pile up in the cache dir.
        val cache = Files.createTempDirectory("kryon-cache-sweep").toFile()
        val stale = File(cache, "kryon-cds-17.0.9-deadbeef.jsa")
        stale.writeText("old")
        val javaHome = Files.createTempDirectory("kryon-jre-sweep").toFile()
        File(javaHome, "release").writeText("JAVA_VERSION=\"21.0.4\"\n")
        val args = LaunchArgsBuilder.cdsArchiveArgs(21, javaHome.absolutePath, cache)
        assertTrue(args.any { it.startsWith("-XX:ArchiveClassesAtExit=") })
        assertFalse(stale.exists())
    }

    @Test
    fun `java 21 launch spec carries app cds flags before the main class`() {
        val javaHome = Files.createTempDirectory("kryon-jre21").toFile()
        File(javaHome, "release").writeText("JAVA_VERSION=\"21.0.4\"\n")
        val cache = Files.createTempDirectory("kryon-cachex").toFile()
        val prepared = PreparedGameFiles(
            minecraftVersion = "1.21.1",
            mainClass = "net.minecraft.client.main.Main",
            requiredJavaMajor = 21,
            assetIndexId = "17",
            assetsDirPath = "/data/assets",
            clientJarPath = "/data/1.21.1.jar",
            classpathJars = listOf("/data/1.21.1.jar")
        )
        val spec = LaunchArgsBuilder.build(
            instance = MinecraftInstance(
                id = "inst-cds",
                name = "CDS",
                minecraftVersion = "1.21.1",
                modLoader = ModLoader.VANILLA
            ),
            instanceDir = File("/data/instances/inst-cds"),
            account = Account(
                id = "acc-1",
                username = "KryonDev",
                uuid = "00000000-0000-0000-0000-000000000001",
                authType = AuthType.OFFLINE
            ),
            plan = basePlan(),
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = prepared,
            javaHomeDir = javaHome.absolutePath,
            cacheDirPath = cache.absolutePath
        )
        assertTrue(spec.jvmArgs.contains("-Xshare:auto"))
        assertTrue(spec.jvmArgs.any { it.startsWith("-XX:ArchiveClassesAtExit=") })
        assertFalse(spec.jvmArgs.contains("-XX:+ArchiveClassesAtExit"))
        // JVM options must precede -cp / the main class.
        val cdsIdx = spec.jvmArgs.indexOf("-Xshare:auto")
        assertTrue(cdsIdx in 1 until spec.jvmArgs.indexOf("net.minecraft.client.main.Main"))
    }

    private fun basePlan() = OptimizationPlan(
        tier = PerformanceTier.BALANCED,
        suggestedMcVersion = "1.21.1",
        recommendedMaxMemoryMb = 2048,
        recommendedRenderer = RendererBackend.MOBILE_GLUES,
        resolutionScalePercent = 100,
        targetFpsCap = 60,
        enableReducedLauncherAnimations = false,
        jvmArgs = listOf("-Xms256M", "-Xmx2048M", "-XX:+UseG1GC"),
        tips = emptyList()
    )

    // ---- Task 2: SFPEW (SimpleFPEWrapper) compat layer for MobileGlues ----

    /**
     * Builds a MobileGlues launch spec against a REAL temp engine dir so the SFPEW
     * gates (wrapper file existence, FPE-mod scan) exercise the same File checks
     * the builder performs at launch time.
     */
    private fun mobileGluesSpec(
        tier: PerformanceTier,
        engineDir: File,
        instanceDir: File,
        relaxedContext: Boolean = true
    ): LaunchSpec = LaunchArgsBuilder.build(
        instance = MinecraftInstance(
            id = "mg-1",
            name = "MobileGlues",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            settings = com.kryon.launcher.core.model.InstanceSettings(
                renderer = RendererBackend.MOBILE_GLUES,
                sfpewRelaxedContext = relaxedContext
            )
        ),
        instanceDir = instanceDir,
        account = Account("acc-mg", "KryonDev", "00000000-0000-0000-0000-000000000009", AuthType.OFFLINE),
        plan = basePlan().copy(tier = tier, recommendedRenderer = RendererBackend.MOBILE_GLUES),
        authlibInjectorJarPath = "/data/authlib-injector.jar",
        rendererLibPath = File(engineDir, "libmobileglues.so").absolutePath,
        nativeEngineDir = engineDir.absolutePath
    )

    @Test
    fun `SFPEW layer emits Zalith's env contract when the wrapper library exists`() {
        val engineDir = tempFolder.newFolder("native_engine")
        File(engineDir, "libSimpleFPEWrapper.so").writeBytes(ByteArray(16))
        val instanceDir = tempFolder.newFolder("instance")
        val spec = mobileGluesSpec(PerformanceTier.BALANCED, engineDir, instanceDir)

        // Zalith's GameLauncher.setRendererEnv contract: layer on, SFPEW_EGL chained
        // into the libmobileglues.so PATH (its chain resolves SDL_EGL_LIBRARY first,
        // which is the full path — never the bare name), relaxed context default ON,
        // and both SDL entry points routed through the wrapper itself.
        assertEquals("1", spec.environment["SFPEW_LAYER"])
        assertEquals(File(engineDir, "libmobileglues.so").absolutePath, spec.environment["SFPEW_EGL"])
        assertEquals("1", spec.environment["SFPEW_RELAXED_CONTEXT"])
        assertEquals(File(engineDir, "libSimpleFPEWrapper.so").absolutePath, spec.environment["SDL_OPENGL_LIBRARY"])
        assertEquals(File(engineDir, "libSimpleFPEWrapper.so").absolutePath, spec.environment["SDL_EGL_LIBRARY"])
        // The MobileGlues renderer contract itself is untouched by the layer.
        assertEquals("opengles3_mobileglues", spec.environment["POJAV_RENDERER"])
        assertEquals("libmobileglues.so", spec.environment["POJAVEXEC_EGL"])
    }

    @Test
    fun `SFPEW is skipped silently when the wrapper library is missing from the engine dir`() {
        val engineDir = tempFolder.newFolder("engine_without_wrapper")
        val instanceDir = tempFolder.newFolder("instance")
        val spec = mobileGluesSpec(PerformanceTier.POTATO, engineDir, instanceDir)

        listOf("SFPEW_LAYER", "SFPEW_EGL", "SFPEW_RELAXED_CONTEXT", "SDL_OPENGL_LIBRARY", "SDL_EGL_LIBRARY")
            .forEach { key -> assertFalse(key, spec.environment.containsKey(key)) }
        // A stale engine pack without the optional wrapper must not degrade the
        // renderer env — the MobileGlues contract stands exactly as before.
        assertEquals("opengles3_mobileglues", spec.environment["POJAV_RENDERER"])
        assertEquals("libmobileglues.so", spec.environment["POJAVEXEC_EGL"])
    }

    @Test
    fun `SFPEW auto-disables beside an enabled FPE emulator mod and returns once it is disabled`() {
        val engineDir = tempFolder.newFolder("native_engine")
        File(engineDir, "libSimpleFPEWrapper.so").writeBytes(ByteArray(16))
        val instanceDir = tempFolder.newFolder("instance")
        val modsDir = File(instanceDir, "mods").apply { mkdirs() }
        val angelica = File(modsDir, "angelica-1.0.jar")
        angelica.writeBytes(ByteArray(8))

        // Angelica ships its own FPE emulation for MobileGlues (Zalith's mod id set):
        // running the layer beside it double-handles the same traps — auto-disable.
        assertFalse(mobileGluesSpec(PerformanceTier.POTATO, engineDir, instanceDir).environment.containsKey("SFPEW_LAYER"))

        // A disabled mod (Zalith's isEnabled gate, our ".disabled" marker) leaves
        // the layer on again — the player's choice is respected.
        angelica.renameTo(File(modsDir, "angelica-1.0.jar.disabled"))
        assertTrue(mobileGluesSpec(PerformanceTier.POTATO, engineDir, instanceDir).environment.containsKey("SFPEW_LAYER"))

        // Actinium, the second FPE emulator id, trips the auto-disable too.
        File(modsDir, "actinium-mc.jar").writeBytes(ByteArray(8))
        assertFalse(mobileGluesSpec(PerformanceTier.POTATO, engineDir, instanceDir).environment.containsKey("SFPEW_LAYER"))
    }

    @Test
    fun `SFPEW relaxed context follows the instance toggle off keeps the rest of the contract`() {
        val engineDir = tempFolder.newFolder("native_engine")
        File(engineDir, "libSimpleFPEWrapper.so").writeBytes(ByteArray(16))
        val instanceDir = tempFolder.newFolder("instance")
        val spec = mobileGluesSpec(PerformanceTier.HIGH, engineDir, instanceDir, relaxedContext = false)

        assertEquals("1", spec.environment["SFPEW_LAYER"])
        assertFalse(spec.environment.containsKey("SFPEW_RELAXED_CONTEXT"))
        assertEquals(File(engineDir, "libSimpleFPEWrapper.so").absolutePath, spec.environment["SDL_EGL_LIBRARY"])
    }

    // ---- Task 3: tier-gated LIBGL_MIPMAP on the gl4es family ----

    @Test
    fun `LIBGL_MIPMAP is tier-gated on both gl4es-family branches`() {
        val account = Account("acc-mg", "KryonDev", "00000000-0000-0000-0000-000000000009", AuthType.OFFLINE)
        val instanceDir = tempFolder.newFolder("instance_mipmap")

        fun gl4esSpec(tier: PerformanceTier) = LaunchArgsBuilder.build(
            instance = MinecraftInstance(
                id = "gl4es-1", name = "GL4ES", minecraftVersion = "1.21.1",
                modLoader = ModLoader.VANILLA,
                settings = com.kryon.launcher.core.model.InstanceSettings(renderer = RendererBackend.GL4ES)
            ),
            instanceDir = instanceDir,
            account = account,
            plan = basePlan().copy(tier = tier, recommendedRenderer = RendererBackend.GL4ES),
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            rendererLibPath = "/data/native_engine/libgl4es_114.so"
        )
        fun ngSpec(tier: PerformanceTier) = LaunchArgsBuilder.build(
            instance = MinecraftInstance(
                id = "ng-1", name = "NG", minecraftVersion = "1.21.1",
                modLoader = ModLoader.VANILLA,
                settings = com.kryon.launcher.core.model.InstanceSettings(renderer = RendererBackend.NG_GL4ES)
            ),
            instanceDir = instanceDir,
            account = account,
            plan = basePlan().copy(tier = tier, recommendedRenderer = RendererBackend.NG_GL4ES),
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            rendererLibPath = "/data/native_engine/libng_gl4es.so"
        )

        // Deliberate quality-for-FPS trade on the weak tiers, both branches.
        assertEquals("3", gl4esSpec(PerformanceTier.POTATO).environment["LIBGL_MIPMAP"])
        assertEquals("3", gl4esSpec(PerformanceTier.LOW).environment["LIBGL_MIPMAP"])
        assertEquals("3", ngSpec(PerformanceTier.POTATO).environment["LIBGL_MIPMAP"])
        assertEquals("3", ngSpec(PerformanceTier.LOW).environment["LIBGL_MIPMAP"])
        // Balanced/High: never set — auto mips keep textures sharp there.
        assertFalse(gl4esSpec(PerformanceTier.BALANCED).environment.containsKey("LIBGL_MIPMAP"))
        assertFalse(gl4esSpec(PerformanceTier.HIGH).environment.containsKey("LIBGL_MIPMAP"))
        assertFalse(ngSpec(PerformanceTier.BALANCED).environment.containsKey("LIBGL_MIPMAP"))
        assertFalse(ngSpec(PerformanceTier.HIGH).environment.containsKey("LIBGL_MIPMAP"))
        // MobileGlues never carries the knob on any tier: the mipmap trick belongs
        // to the opengles2/gl4es path in Zalith's setRendererEnv, nothing else.
        val mgEngine = tempFolder.newFolder("mg_engine")
        File(mgEngine, "libSimpleFPEWrapper.so").writeBytes(ByteArray(16))
        assertFalse(
            mobileGluesSpec(PerformanceTier.POTATO, mgEngine, tempFolder.newFolder("mg_instance"))
                .environment.containsKey("LIBGL_MIPMAP")
        )
    }
}
