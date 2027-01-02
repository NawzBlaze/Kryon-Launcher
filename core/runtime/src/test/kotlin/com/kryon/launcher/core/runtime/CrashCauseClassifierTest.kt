package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashCauseClassifierTest {

    @Test
    fun `the 1_20_1 moreculling crash is classified as a missing dependency`() {
        // Verbatim shape of the field crash: Fabric loader aborts, exit code 1.
        val report = """
            [main/INFO]: Immediate reason: [HARD_DEP_NO_CANDIDATE moreculling 1.20.1-0.24.6
            {depends cloth-config @ [>=11.0.99]}]
            Incompatible mods found!
            Mod 'More Culling' (moreculling) 1.20.1-0.24.6 requires version 11.0.99 or later of
            cloth-config, which is missing!
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.MOD_DEPENDENCY, CrashCauseClassifier.causeOf(report))
        assertTrue(CrashCauseClassifier.summarise(report).contains("missing a dependency"))
    }

    @Test
    fun `renderer failures are separated from mod failures`() {
        val renderer = """
            GLFW error 65542: EGL: Failed to create window
            Surface Info: <no surface>
            Graphics Device: <none>
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.RENDERER, CrashCauseClassifier.causeOf(renderer))
    }

    @Test
    fun `core GUI invalid version is a shader compatibility failure not OOM`() {
        val report = """
            [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/gui): ERROR: Invalid #version
            java.lang.IllegalStateException: Failed to find or load pipeline minecraft:pipeline/gui_default
                at com.mojang.blaze3d.systems.RenderSystem.getCompiledPipeline(RenderSystem.java:1)
                at net.minecraft.client.renderer.GameRenderer.loadCriticalShaders(GameRenderer.java:1)
        """.trimIndent()

        assertTrue(CrashCauseClassifier.isShaderVersionFailure(report))
        assertEquals(CrashCauseClassifier.Cause.SHADER_COMPATIBILITY, CrashCauseClassifier.causeOf(report))
        val why = CrashCauseClassifier.summarise(report)
        assertTrue(why.contains("not a heap error"))
        assertTrue(why.contains("shader/program compatibility"))
    }

    @Test
    fun `core GUI pipeline failure does not require the optional shader compiler line`() {
        val report = """
            java.lang.IllegalStateException: Failed to find or load pipeline minecraft:pipeline/gui_default
                at com.mojang.blaze3d.systems.RenderSystem.getCompiledPipeline(RenderSystem.java:139)
                at net.minecraft.client.renderer.GameRenderer.loadCriticalShaders(GameRenderer.java:1)
                at net.minecraft.client.Minecraft.loadCriticalShaders(Minecraft.java:905)
        """.trimIndent()

        assertTrue(CrashCauseClassifier.isShaderVersionFailure(report))
        assertEquals(CrashCauseClassifier.Cause.SHADER_COMPATIBILITY, CrashCauseClassifier.causeOf(report))
        assertTrue(CrashCauseClassifier.summarise(report).contains("not a heap error"))
        assertTrue(CrashCauseClassifier.summarise(report).contains("does not establish the underlying native cause"))
    }

    @Test
    fun `JVM ExitOnOutOfMemoryError flag does not turn a pipeline failure into OOM`() {
        val report = """
            === Minecraft JVM Exit (-1) ===
            Minecraft: 26.4.1 | Java 25
            JVM memory arg: -Xmx1387M
            JVM Flags: 34 total; -Xmx1387M -XX:+ExitOnOutOfMemoryError
            java.lang.IllegalStateException: Failed to find or load pipeline minecraft:pipeline/gui_default
                at com.mojang.blaze3d.systems.RenderSystem.getCompiledPipeline(RenderSystem.java:139)
        """.trimIndent()

        assertEquals(CrashCauseClassifier.Cause.SHADER_COMPATIBILITY, CrashCauseClassifier.causeOf(report))
        assertFalse(CrashCauseClassifier.summarise(report).contains("ran out of memory"))
    }

    @Test
    fun `JVM ExitOnOutOfMemoryError flag alone is not an OOM exception`() {
        val report = """
            === Minecraft JVM Exit (-1) ===
            Minecraft: 26.4.1 | Java 25
            JVM memory arg: -Xmx1387M
            JVM Flags: 34 total; -Xmx1387M -XX:+ExitOnOutOfMemoryError
        """.trimIndent()

        assertEquals(CrashCauseClassifier.Cause.UNKNOWN, CrashCauseClassifier.causeOf(report))
        assertFalse(CrashCauseClassifier.summarise(report).contains("ran out of memory"))
    }

    @Test
    fun `invalid version alone is not enough to invent the core GUI diagnosis`() {
        val unrelated = "[Render thread/ERROR]: ERROR: Invalid #version in a shader pack"
        assertFalse(CrashCauseClassifier.isShaderVersionFailure(unrelated))
        assertEquals(CrashCauseClassifier.Cause.UNKNOWN, CrashCauseClassifier.causeOf(unrelated))
    }

    @Test
    fun `core GUI shader signature wins over generic SDL and silent death markers`() {
        val report = """
            === Kryon: ${CrashCauseClassifier.NO_JAVA_EXCEPTION_MARKER} ===
            Unable to initialize SDL: Application didn't initialize properly; see SDL_main.h
            [Render thread/ERROR]: Couldn't compile vertex shader for pipeline (minecraft:core/gui): ERROR: Invalid #version
            java.lang.IllegalStateException: Failed to find or load pipeline minecraft:pipeline/gui_default
        """.trimIndent()

        assertEquals(CrashCauseClassifier.Cause.SHADER_COMPATIBILITY, CrashCauseClassifier.causeOf(report))
    }

    @Test
    fun `out of memory is not mistaken for a mod problem`() {
        val oom = "JVM Flags: -XX:+ExitOnOutOfMemoryError\n" +
            "java.lang.OutOfMemoryError: Java heap space\n\tat net.minecraft.client.main.Main"
        assertEquals(CrashCauseClassifier.Cause.OUT_OF_MEMORY, CrashCauseClassifier.causeOf(oom))
        assertEquals(
            CrashCauseClassifier.Cause.OUT_OF_MEMORY,
            CrashCauseClassifier.causeOf("java.lang.OutOfMemoryError\n\tat example.Game.run(Game.java:1)")
        )
    }

    @Test
    fun `mixin failures are mod conflicts`() {
        val mixin = "org.spongepowered.asm.mixin.throwables.MixinApplyError: Mixin apply failed sodium.mixins.json"
        assertEquals(CrashCauseClassifier.Cause.MOD_CONFLICT, CrashCauseClassifier.causeOf(mixin))
    }

    @Test
    fun `wrong class version points at a mismatched mod`() {
        val mismatch = "java.lang.UnsupportedClassVersionError: net/fabricmc/loader/FabricLoader has been compiled by a more recent version"
        assertEquals(CrashCauseClassifier.Cause.MOD_VERSION_MISMATCH, CrashCauseClassifier.causeOf(mismatch))
    }

    @Test
    fun `native signals are their own family`() {
        assertEquals(
            CrashCauseClassifier.Cause.NATIVE_CRASH,
            CrashCauseClassifier.causeOf("SIGSEGV (0xb) at pc=0x0000007f8a2b1c40, pid=12345")
        )
    }

    @Test
    fun `the engine agent's missing oshi helper is not blamed on a mod`() {
        // Field report (MC 26.4.1, Java 25): the launcher said "a mod was built for a
        // different Minecraft or Java version" while the real cause was the agent's
        // helper class being invisible to Knot's loader.
        val report = """
            [MioLibPatcher/INFO]: Patch target class: oshi/ffm/platform/linux/LinuxLibcFunctions
            java.lang.NoClassDefFoundError: com/mio/libpatcher/transformer/oshi/OshiLibcFunctionsStub
            	at knot//oshi.ffm.platform.linux.LinuxLibcFunctions.<clinit>(LinuxLibcFunctions.java:225)
        """.trimIndent()
        val cause = CrashCauseClassifier.causeOf(report)
        assertEquals(CrashCauseClassifier.Cause.ENGINE_AGENT, cause)
        assertTrue(CrashCauseClassifier.explain(cause).contains("launcher component"))
    }

    @Test
    fun `a log that simply stops is a silent death, not an unknown`() {
        val report = """
            === Kryon: ${CrashCauseClassifier.NO_JAVA_EXCEPTION_MARKER} ===
            The log stops at: [00:22:28] [Datafixer Bootstrap #0/INFO]: 313 Datafixer optimizations took 4549 milliseconds
            No Java exception was printed, so the JVM was terminated from outside.
        """.trimIndent()
        val cause = CrashCauseClassifier.causeOf(report)
        assertEquals(CrashCauseClassifier.Cause.SILENT_DEATH, cause)
        assertTrue(CrashCauseClassifier.explain(cause).contains("killed from"))
    }

    @Test
    fun `unknown text gets no invented diagnosis`() {
        val cause = CrashCauseClassifier.causeOf("Description: Something unexpected\nat foo.Bar(Bar.java:1)")
        assertEquals(CrashCauseClassifier.Cause.UNKNOWN, cause)
        assertTrue(CrashCauseClassifier.explain(cause).contains("could not classify"))
    }

    @Test
    fun `a silent JVM exit with a tiny heap is blamed on memory, not on a mod`() {
        // The v1.0.18 field report: 26.4.1 on a 32-bit phone, -Xmx495M, exit code 1
        // right after JLI_Launch with no Java exception at all.
        val report = """
            === Minecraft JVM Exit (1) ===
            Instance: Minecraft 26.4.1 (instance-38eb21)
            Minecraft: 26.4.1 | Java 25
            Renderer: gl4es | ABI: armeabi-v7a
            JVM memory arg: -Xms495M
            JVM memory arg: -Xmx495M
            [DEBUG] Calling JLI_Launch
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.STARTUP_MEMORY, CrashCauseClassifier.causeOf(report))
        val why = CrashCauseClassifier.summarise(report)
        assertTrue(why.contains("less memory"))
        // "no mod is involved" is the intended wording; the wrong advice would read
        // "A mod is…" or tell the player to disable something.
        assertTrue("Must not blame a mod: $why", !why.contains("A mod is"))
        assertTrue("Must not advise disabling mods: $why", !why.contains("disable"))
    }

    @Test
    fun `a generous heap keeps the same exit classified elsewhere`() {
        val report = """
            === Minecraft JVM Exit (1) ===
            Minecraft: 1.21.4 | Java 21
            JVM memory arg: -Xmx3072M
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.UNKNOWN, CrashCauseClassifier.causeOf(report))
    }

    @Test
    fun `sdl refusing to start is the window backend, never out of memory`() {
        // Field, 2026-12-29: MC 26.4.1 on two phones (3.4 GB and 7.7 GB), same stack, and the
        // dialog said "the game ran out of memory" — which pointed at the heap slider while
        // the actual failure was SDL3 refusing to initialise from a launcher-hosted JVM.
        val report = """
            === Minecraft JVM Exit (-1) ===
            JVM memory arg: -Xmx2126M
            java.lang.IllegalStateException: Unable to initialize SDL: Application didn't
            initialize properly, did you include SDL_main.h in the file containing your main()
                at com.mojang.blaze3d.systems.RenderSystem.initBackendSystem(RenderSystem.java:225)
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.WINDOW_BACKEND, CrashCauseClassifier.causeOf(report))
        assertTrue(
            CrashCauseClassifier.explain(CrashCauseClassifier.Cause.WINDOW_BACKEND)
                .contains("SDL3")
        )
    }

    @Test
    fun `a sigsegv inside libSDL3 is its own cause, not the generic native bucket`() {
        // Field, 2026-12-30: two Adreno 61x phones, MC 26.x, hs_err shows
        // "Problematic frame: C [libSDL3.so+0xb699c]" on both. The generic
        // NATIVE_CRASH advice ("try the other renderer") is wrong here —
        // SDL3 owns the window on 26.x regardless of renderer — so the
        // classifier needs the specific family with the 1.21.x escape hatch.
        val hsErr = """
            # A fatal error has been detected by the Java Runtime Environment:
            #  SIGSEGV (0xb) at pc=0x0000007a1d03699c, pid=30426, tid=32184
            # Problematic frame:
            # C  [libSDL3.so+0xb699c]
            Current thread (0x0000007a1d03699c):  JavaThread "MinecraftServer" daemon [_thread_in_native, id=32184]
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.SDL_NATIVE_CRASH, CrashCauseClassifier.causeOf(hsErr))
        val why = CrashCauseClassifier.summarise(hsErr)
        assertTrue(why.contains("libSDL3"))
        assertTrue(why.contains("1.21.x"))
        // A sigsegv with no SDL3 frame stays the generic native bucket.
        assertEquals(
            CrashCauseClassifier.Cause.NATIVE_CRASH,
            CrashCauseClassifier.causeOf("SIGSEGV (0xb) at pc=0x0000007f8a2b1c40 in libMali.so")
        )
    }

    @Test
    fun `the fatal log excerpt keeps the fault and the frames, not just the tail`() {
        // Regression (2026-12-30): reports shipped takeLast(6000) — meminfo —
        // while Problematic frame / Native frames sit near the head, so the
        // classifier saw UNKNOWN on an SDL3 crash.
        val filler = "x".repeat(4000)
        val tailFiller = "y".repeat(8000)
        val hsErr = "SIGSEGV\nProblematic frame: libSDL3.so+0xb699c\n" + filler +
            "\nCurrent thread (0x1): JavaThread \"Render thread\"\n" +
            "Native frames: libSDL3.so+0xb699c\n" + tailFiller + "\nHardware: Qualcomm SM6150\nEND."
        val excerpt = CrashCauseClassifier.fatalLogExcerpt(hsErr)
        assertTrue(excerpt.contains("Problematic frame"))
        assertTrue(excerpt.contains("Native frames"))
        assertTrue(excerpt.contains("Hardware: Qualcomm"))
        assertTrue(excerpt.length < hsErr.length)
        // Short logs pass through untouched.
        val short = "SIGSEGV libSDL3.so"
        assertEquals(short, CrashCauseClassifier.fatalLogExcerpt(short))
        // The excerpt itself still classifies as the SDL3 crash.
        assertEquals(
            CrashCauseClassifier.Cause.SDL_NATIVE_CRASH,
            CrashCauseClassifier.causeOf(excerpt)
        )
    }

    @Test
    fun `a neg hard dependency is a mod conflict not a missing mod`() {
        // Shape from a real user-submitted Fabric report: Fast Noise and Noisium
        // break each other. It must not send the player looking for a missing mod.
        val report = """
            [main/ERROR]: Immediate reason: [NEG_HARD_DEP zfastnoise 1.0.13+1.20 {breaks noisium @ [*]}, ROOT_FORCELOAD_SINGLE noisium 2.3.0+mc1.20-1.20.1]
            [main/ERROR]: Incompatible mods found!
            More details:
             - Mod 'Fast Noise' (zfastnoise) 1.0.13+1.20 is incompatible with any version of mod 'Noisium' (noisium), yet a conflicting version is present: 2.3.0+mc1.20-1.20.1!
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.MOD_CONFLICT, CrashCauseClassifier.causeOf(report))
        assertTrue(CrashCauseClassifier.summarise(report).contains("incompatible"))
    }

    @Test
    fun `an hs err fault wins over the recovered silent death marker`() {
        val report = """
            === Kryon: ${CrashCauseClassifier.NO_JAVA_EXCEPTION_MARKER} ===
            No Java exception was printed, so the JVM was terminated from outside.
            # A fatal error has been detected by the Java Runtime Environment:
            # SIGSEGV (0xb)
            # Problematic frame:
            # C [libSDL3.so+0xb699c]
        """.trimIndent()
        assertEquals(CrashCauseClassifier.Cause.SDL_NATIVE_CRASH, CrashCauseClassifier.causeOf(report))
    }

    @Test
    fun `the frames window starts at the stack even when the fault is at the head`() {
        val hsErr = "# A fatal error\n# SIGSEGV (0xb)\n# Problematic frame:\n" +
            "# C [libSDL3.so+0xb699c]\nCommand Line: " + "x".repeat(5_000) +
            "\nCurrent thread (0x1): JavaThread \"Render thread\"\n" +
            "Native frames: libSDL3.so+0xb699c\n" + "y".repeat(8_000) +
            "\nHardware: Qualcomm SM8250\nEND."
        val excerpt = CrashCauseClassifier.fatalLogExcerpt(hsErr)
        assertTrue(excerpt.contains("Problematic frame"))
        assertTrue(excerpt.contains("Current thread"))
        assertTrue(excerpt.contains("Native frames: libSDL3.so+0xb699c"))
        assertTrue(excerpt.contains("Hardware: Qualcomm SM8250"))
    }

    @Test
    fun `the complete native stack survives a long fatal log`() {
        val frames = (0 until 90).joinToString("\n") { index ->
            "  0x0000007a1d03699c [libSDL3.so+0x${index.toString(16)}] frame-$index"
        }
        val hsErr = "# A fatal error\n# SIGSEGV (0xb)\n" + "x".repeat(5_000) +
            "\nCurrent thread (0x1): JavaThread \"Render thread\"\n" +
            "Native frames:\n$frames\nJava frames:\n" + "y".repeat(5_000) +
            "\nHardware: Qualcomm SM8250\nEND."
        val excerpt = CrashCauseClassifier.fatalLogExcerpt(hsErr)
        assertTrue(excerpt.contains("Native frames:"))
        assertTrue(excerpt.contains("frame-0"))
        assertTrue(excerpt.contains("frame-89"))
        assertTrue(excerpt.contains("Hardware: Qualcomm SM8250"))
    }

    @Test
    fun `native frames keep interpreted and VM frames from a GLFW crash`() {
        val hsErr = """
            # A fatal error has been detected by the Java Runtime Environment:
            #  SIGBUS (0x7) at pc=0x00632f7466617263, pid=11441, tid=11506
            # Problematic frame:
            # C  [libpojavexec.so+0xa470]  pojavInit+0x100
            Current thread (0x0000007a6c01caa0):  JavaThread "Render thread" [_thread_in_native]
            Native frames: (J=compiled Java code, j=interpreted, Vv=VM code, C=native code)
            C  [libpojavexec.so+0xa470]  pojavInit+0x100
            j  org.lwjgl.system.JNI.invokeI(J)I+0
            j  org.lwjgl.glfw.GLFW.glfwInit()Z+18
            j  com.mojang.blaze3d.platform.GLX._initGlfw()Ljava/util/function/LongSupplier;+22
            v  ~StubRoutines::call_stub 0x000000789adf6154
            V  [libjvm.so+0x79c5b4]
            C  [libjli.so+0x5e68]
            C  [libc.so+0xba810]  __pthread_start(void*)+0xe8
            C  [libc.so+0x54124]  __start_thread+0x48
            Java frames: (J=compiled Java code, j=interpreted, Vv=VM code)
            j  org.lwjgl.glfw.GLFW.glfwInit()Z+18
        """.trimIndent() + "\n" + "x".repeat(10_000)

        assertEquals(CrashCauseClassifier.Cause.NATIVE_CRASH, CrashCauseClassifier.causeOf(hsErr))
        val excerpt = CrashCauseClassifier.fatalLogExcerpt(hsErr)
        assertTrue(excerpt.contains("pojavInit+0x100"))
        assertTrue(excerpt.contains("glfwInit()Z+18"))
        assertTrue(excerpt.contains("_initGlfw()"))
        assertTrue(excerpt.contains("~StubRoutines::call_stub"))
        assertTrue(excerpt.contains("__start_thread+0x48"))
        val section = CrashCauseClassifier.nativeFramesSection(hsErr).orEmpty()
        assertTrue(section.contains("Current thread"))
        assertFalse(section.contains("Java frames:"))
    }

    @Test
    fun `an assembled report is not excerpted a second time`() {
        val assembled = "=== Kryon crash context ===\nKryon: 1.3.26 (157)\n" +
            "=== SDL3 native library ===\nSHA-256: abc123\n" +
            "=== JVM fatal-error log ===\n# A fatal error\n# SIGSEGV (0xb)\n" +
            "Native frames:\nlibSDL3.so+0xb699c\n" + "z".repeat(12_000)
        assertEquals(
            assembled,
            CrashCauseClassifier.fatalLogExcerpt(assembled)
        )
    }
}
