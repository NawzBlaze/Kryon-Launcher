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
}
