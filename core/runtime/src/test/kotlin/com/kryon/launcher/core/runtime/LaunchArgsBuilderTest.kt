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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LaunchArgsBuilderTest {

    @Test
    fun `wires lwjgl override jars, renderer library, and ely by authlib injector`() {
        val instance = MinecraftInstance(
            id = "survival-1",
            name = "Survival",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC
        )
        val account = Account(
            id = "acc-1",
            username = "KryonDev",
            uuid = "00000000-0000-0000-0000-000000000001",
            authType = AuthType.ELY_BY,
            useAuthlibInjector = true
        )
        val plan = OptimizationPlan(
            tier = PerformanceTier.POTATO,
            suggestedMcVersion = "1.16.5",
            recommendedMaxMemoryMb = 1024,
            recommendedRenderer = RendererBackend.GL4ES,
            resolutionScalePercent = 60,
            targetFpsCap = 30,
            enableReducedLauncherAnimations = true,
            jvmArgs = listOf("-Xms256M", "-Xmx1024M"),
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

        val spec = LaunchArgsBuilder.build(
            instance = instance,
            instanceDir = File("/data/instances/survival-1"),
            account = account,
            plan = plan,
            authlibInjectorJarPath = "/data/authlib-injector.jar",
            preparedGameFiles = prepared,
            lwjglOverrideJars = listOf("/data/lwjgl-android.jar"),
            rendererLibPath = "/data/renderers/libgl4es.so",
            ldLibraryPath = "/data/renderers:/data/jre/lib"
        )

        assertEquals(21, spec.requiredJavaMajor)
        assertTrue(spec.jvmArgs.contains("-javaagent:/data/authlib-injector.jar=ely.by"))
        assertTrue(spec.jvmArgs.contains("-Dorg.lwjgl.opengl.libname=/data/renderers/libgl4es.so"))
        val cpIndex = spec.jvmArgs.indexOf("-cp")
        assertTrue(cpIndex >= 0)
        assertTrue(spec.jvmArgs[cpIndex + 1].startsWith("/data/lwjgl-android.jar"))
        assertEquals("/data/renderers/libgl4es.so", spec.environment["KRYON_EGL_LIBRARY"])
    }
}
