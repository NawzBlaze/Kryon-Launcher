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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LaunchArgsBuilderTest {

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
        assertTrue(gl4esSpec.jvmArgs.contains("-javaagent:/data/authlib-injector.jar=ely.by"))
        assertTrue(gl4esSpec.jvmArgs.contains("-Dorg.lwjgl.opengl.libname=/data/native_engine/libgl4es_114.so"))
        assertTrue(gl4esSpec.jvmArgs.contains("-Xmx768M"))
        assertFalse(gl4esSpec.jvmArgs.contains("-Xmx4096M"))
        assertFalse(gl4esSpec.jvmArgs.contains("-XX:+UseParallelGC"))
        assertTrue(gl4esSpec.jvmArgs.contains("-Dcustom.option=kept"))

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
        // The instance request cannot exceed the active plan's safe heap budget.
        assertTrue(mgSpec.jvmArgs.contains("-Xmx768M"))

        // Redact sensitive token from logged args
        val redacted = LaunchArgsBuilder.redactSensitiveArgs(mgSpec.jvmArgs + mgSpec.gameArgs)
        assertFalse(redacted.contains("super-secret-token"))
        assertTrue(redacted.contains("***"))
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
            account = Account("1", "Player", "0000", AuthType.OFFLINE),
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

        // Identity is redacted too, not just the token: a diagnostics archive is meant to be
        // shared, and a username/UUID identifies the person even without the session.
        assertEquals(
            listOf(
                "--username", LaunchArgsBuilder.REDACTED,
                "--uuid", LaunchArgsBuilder.REDACTED,
                "--accessToken", LaunchArgsBuilder.REDACTED
            ),
            LaunchArgsBuilder.redactSensitiveArgs(
                listOf("--username", "Dev", "--uuid", "0000", "--accessToken", "abc")
            )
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

    /**
     * Regression: the launcher used to synthesise `--add-exports <pkg>/<pkg>=ALL-UNNAMED` from the
     * main class name. For a class-path launch (Minecraft, Fabric, Forge) there is no module at all,
     * so Java printed
     *   WARNING: Unknown module: net.minecraft.client.main specified to --add-exports
     * on every single launch. The option was never valid and never did anything.
     */
    @Test
    fun `class path main classes never produce a module system option`() {
        val classPathMainClasses = listOf(
            // Vanilla 1.21.1
            "net.minecraft.client.main.Main",
            // The wrapper the launcher prepends when MioLaunchWrapper.jar is present
            "mio.Wrapper",
            // Fabric
            "net.fabricmc.loader.impl.launch.knot.KnotClient",
            // NeoForge / Forge bootstrap
            "cpw.mods.bootstraplauncher.BootstrapLauncher"
        )

        classPathMainClasses.forEach { mainClass ->
            val args = androidxFreeBuild(mainClass).jvmArgs
            val illegal = args.filter { arg ->
                arg.startsWith("--add-exports") || arg.startsWith("--add-opens") ||
                    arg.startsWith("--add-modules") || arg.startsWith("--module-path") ||
                    arg.startsWith("--patch-module")
            }.filterNot { arg ->
                // Real JDK-internal exports/opens stay allowed - they name java.* modules only.
                arg.startsWith("--add-exports=java.") || arg.startsWith("--add-opens=java.")
            }
            assertEquals("$mainClass must not yield a module option: $illegal", emptyList<String>(), illegal)

            // The specific malformed shape, in both the single-string and two-argument forms.
            val pkg = mainClass.substringBeforeLast('.')
            assertFalse(
                "$mainClass must not emit <pkg>/<pkg>=ALL-UNNAMED",
                args.any { it == "$pkg/$pkg=ALL-UNNAMED" }
            )
            assertEquals(
                "no bare --add-exports flag may be emitted",
                emptyList<String>(),
                args.filter { it == "--add-exports" }
            )
        }
    }

    /** The JDK exports the launch actually needs must survive the change. */
    @Test
    fun `java 21 launch keeps the JDK opens it needs and still targets the main class`() {
        val spec = androidxFreeBuild("net.minecraft.client.main.Main", javaMajor = 21)

        // The one JDK open that is always required (no cacio jars present in a vanilla install).
        assertTrue(
            "java.base/java.net must stay open to the unnamed module",
            spec.jvmArgs.contains("--add-opens=java.base/java.net=ALL-UNNAMED")
        )
        // The main class is still last, after -cp and its value.
        assertEquals("net.minecraft.client.main.Main", spec.jvmArgs.last())
        val cpIndex = spec.jvmArgs.indexOf("-cp")
        assertTrue("a classpath must be present", cpIndex > 0)
        assertTrue(
            "-cp must sit before the main class",
            cpIndex < spec.jvmArgs.lastIndex
        )
        assertTrue(spec.jvmArgs.contains("java"))
        assertEquals(21, spec.requiredJavaMajor)
    }

    /**
     * The user-visible failure was a black screen and "Minecraft JVM Exit (6)". OpenJDK's launcher
     * returns 6 only when LoadJavaVM() fails, i.e. when libjvm.so cannot be loaded - so the heap
     * budget must never be the thing that makes the VM fail to start, and it must stay inside the
     * device's safe ceiling.
     */
    @Test
    fun `heap stays within the device budget on a 6 GB phone instead of trusting the instance`() {
        val sixGbPhonePlan = basePlan().copy(recommendedMaxMemoryMb = 1536)
        val greedyInstance = baseInstance().copy(
            settings = baseInstance().settings.copy(maxMemoryMb = 4096)
        )
        val spec = LaunchArgsBuilder.build(
            instance = greedyInstance,
            instanceDir = File("/data/instances/greedy"),
            account = Account(
                id = "acc-1",
                username = "KryonDev",
                uuid = "00000000-0000-0000-0000-000000000001",
                authType = AuthType.ELY_BY,
                accessToken = "super-secret-token",
                useAuthlibInjector = true
            ),
            plan = sixGbPhonePlan,
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = PreparedGameFiles(
                minecraftVersion = "1.21.1",
                mainClass = "net.minecraft.client.main.Main",
                requiredJavaMajor = 21,
                assetIndexId = "17",
                assetsDirPath = "/data/assets",
                clientJarPath = "/data/1.21.1.jar",
                classpathJars = listOf("/data/1.21.1.jar")
            )
        )
        // The requested 4096 MB is not honoured; the plan's safe 1536 MB wins.
        assertTrue(
            "heap must be clamped to the device-safe plan value",
            spec.jvmArgs.contains("-Xmx1536M")
        )
        assertFalse("instance preference must not override the safe ceiling", spec.jvmArgs.contains("-Xmx4096M"))
        // -Xms never exceeds the heap actually granted.
        val xms = spec.jvmArgs.first { it.startsWith("-Xms") }
        assertTrue("Xms must not exceed Xmx", xms.removePrefix("-Xms").removeSuffix("M").toInt() <= 1536)
    }

    /** Shared builder so each case above exercises the real argument path, not a stub. */
    private fun androidxFreeBuild(mainClass: String, javaMajor: Int = 21): LaunchSpec =
        LaunchArgsBuilder.build(
            instance = baseInstance(),
            instanceDir = File("/data/instances/vanilla"),
            account = Account(
                id = "acc-1",
                username = "KryonDev",
                uuid = "00000000-0000-0000-0000-000000000001",
                authType = AuthType.ELY_BY,
                accessToken = "super-secret-token",
                useAuthlibInjector = true
            ),
            plan = basePlan(),
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = PreparedGameFiles(
                minecraftVersion = "1.21.1",
                mainClass = mainClass,
                // This is what actually drives requiredJavaMajor: LaunchArgsBuilder reads it from
                // the prepared files first and only falls back to the version metadata.
                requiredJavaMajor = javaMajor,
                assetIndexId = "17",
                assetsDirPath = "/data/assets",
                clientJarPath = "/data/1.21.1.jar",
                classpathJars = listOf("/data/1.21.1.jar")
            ),
            rendererLibPath = "/data/native_engine/libmobileglues.so",
            ldLibraryPath = "/data/native_engine:/data/jre/lib"
        )

    private fun baseInstance() = MinecraftInstance(
        id = "vanilla-1",
        name = "Vanilla",
        minecraftVersion = "1.21.1",
        modLoader = ModLoader.VANILLA,
        settings = com.kryon.launcher.core.model.InstanceSettings(maxMemoryMb = 2048)
    )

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

    /**
     * The diagnostics report shows JVM args and game args in separate sections. Deriving the split
     * from "first argument containing a dot" was wrong for every real launch: argument 0 is
     * `-javaagent:/.../MioLibPatcher.jar` or `-Djava.library.path=/data/...`, both of which contain
     * a dot, so the entire JVM argv (classpath included) appeared under "Game arguments".
     */
    @Test
    fun `combined argv splits at the main class token, not at the first dotted argument`() {
        val combined = listOf(
            "-javaagent:/data/app/Kryon/lib/arm64/MioLibPatcher.jar",
            "-Djava.library.path=/data/user/0/com.kryon.launcher/lib",
            "-cp",
            "/data/app/a.jar:/data/app/b.jar",
            "mio.Wrapper",
            "--username",
            "Dev",
            "--uuid",
            "abc123",
            "--version",
            "1.21.1"
        )

        val (jvm, game) = LaunchArgsBuilder.splitCombinedArgv(combined)

        assertEquals("first argument must stay in the JVM half", combined[0], jvm.first())
        assertTrue("classpath flag belongs to the JVM half", "-cp" in jvm)
        assertTrue("classpath value belongs to the JVM half", "/data/app/a.jar:/data/app/b.jar" in jvm)
        assertFalse("the wrapper main class is not a game argument", "mio.Wrapper" in game)
        assertEquals(
            "game arguments start after the main class",
            listOf("--username", "Dev", "--uuid", "abc123", "--version", "1.21.1"),
            game
        )
    }

    /**
     * The classpath value is itself a bare token, so a naive "first token without a dash" search
     * splits there instead of at the main class. Caught by this suite on CI.
     */
    @Test
    fun `combined argv split skips the classpath value instead of splitting on it`() {
        val combined = listOf(
            "-Xmx2048M",
            "-classpath", "/a.jar:/b.jar",
            "net.minecraft.client.main.Main",
            "--version", "1.21.1"
        )
        val (jvm, game) = LaunchArgsBuilder.splitCombinedArgv(combined)
        assertTrue("the classpath value must stay in the JVM half, got $jvm", "/a.jar:/b.jar" in jvm)
        assertEquals(listOf("--version", "1.21.1"), game)
    }

    @Test
    fun `combined argv split is total for degenerate input`() {
        assertEquals(emptyList<String>(), LaunchArgsBuilder.splitCombinedArgv(emptyList()).second)
        // Flags only, no main class: everything is JVM argv, nothing is invented as game argv.
        val flagsOnly = listOf("-Xmx1024M", "-Dfile.encoding=UTF-8")
        assertEquals(flagsOnly, LaunchArgsBuilder.splitCombinedArgv(flagsOnly).first)
        assertEquals(emptyList<String>(), LaunchArgsBuilder.splitCombinedArgv(flagsOnly).second)
        // A trailing classpath flag with no main class must not invent a game half either.
        val trailingCp = listOf("-cp", "/a.jar")
        assertEquals(trailingCp, LaunchArgsBuilder.splitCombinedArgv(trailingCp).first)
        assertEquals(emptyList<String>(), LaunchArgsBuilder.splitCombinedArgv(trailingCp).second)
    }


}
