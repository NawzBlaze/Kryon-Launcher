package com.kryon.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The release build is minified with R8 and has never been exercised by CI, so a missing keep
 * rule only shows up as a runtime failure in a release APK. This test turns that into a fast,
 * local failure by checking the rules that the release build depends on.
 */
class ProguardKeepRulesTest {

    /**
     * The repository root, resolved once. Unit tests are run by Gradle (and by IDEs) with varying
     * working directories, so every path must be anchored to a directory that actually contains
     * `app/proguard-rules.pro`; a bare relative path can silently resolve to a *different* file
     * (for example the root `build.gradle.kts` instead of `app/build.gradle.kts`).
     */
    private val projectRoot: File by lazy {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "app/proguard-rules.pro").isFile) dir = dir.parentFile
        assertTrue(
            "app/proguard-rules.pro not found by walking up from ${File(".").absolutePath}",
            dir != null
        )
        dir!!
    }

    private val rules: String by lazy {
        val f = File(projectRoot, "app/proguard-rules.pro")
        assertTrue("proguard-rules.pro not found at ${f.absolutePath}", f.isFile)
        f.readText()
    }

    /** Collapse whitespace so rules match regardless of formatting. */
    private fun normalised() = rules.replace(Regex("\\s+"), " ")

    @Test
    fun `every native method holder is kept by name`() {
        // JNI binds by name; renaming these fails only in the minified build.
        val nativeHolders = listOf(
            "com.kryon.launcher.core.runtime.NativeBridge",
            "org.lwjgl.glfw.CallbackBridge",
            "com.oracle.dalvik.VMLauncher",
            "com.movtery.zalithlauncher.bridge"
        )
        nativeHolders.forEach { cls ->
            assertTrue(
                "missing keep rule for native/JNI class $cls",
                normalised().contains("-keep class $cls")
            )
        }
        assertTrue(
            "native methods must be preserved for every class",
            normalised().contains("-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }")
        )
    }

    @Test
    fun `kotlinx serialization has the rules that generated serializers need`() {
        val rules = normalised()
        // Without these, @Serializable classes lose their $$serializer and every persisted file
        // (accounts, instances, renderer packs, control layout) fails to decode in release.
        assertTrue(
            "missing @Serializable serializer keep rule",
            rules.contains("@kotlinx.serialization.Serializable")
        )
        assertTrue(
            "missing Companion keep rule for serializable classes",
            rules.contains("-keepclassmembers class <1> { static <1>\$Companion Companion; }") ||
                rules.contains("*** Companion;")
        )
        assertTrue(
            "serializer() must be kept on generated serializers",
            rules.contains("kotlinx.serialization.KSerializer serializer(...);")
        )
        assertTrue(
            "serialization annotations must survive shrinking",
            rules.contains("-keepattributes *Annotation*")
        )
    }

    @Test
    fun `release build really is minified and shrunk`() {
        // Must be the *app* module script; the root build.gradle.kts has no android block at all.
        val buildFile = File(projectRoot, "app/build.gradle.kts")
        assertTrue("app/build.gradle.kts not found at ${buildFile.absolutePath}", buildFile.isFile)
        val text = buildFile.readText()
        assertTrue("release must keep R8 enabled", text.contains("isMinifyEnabled = true"))
        assertTrue("release must keep resource shrinking", text.contains("isShrinkResources = true"))
        assertTrue("release must reference proguard-rules.pro", text.contains("proguard-rules.pro"))
        // A release build with debug signing enabled by accident would be a supply-chain problem.
        assertFalse(
            "release must not fall back to the debug signing config",
            text.contains("signingConfig = signingConfigs.getByName(\"debug\")")
        )
    }
}
