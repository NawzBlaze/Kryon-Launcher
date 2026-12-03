package com.kryon.launcher.core.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InstallerRulesTest {

    @Test
    fun `filters out windows and macos native libraries`() {
        val windowsOnly = MojangLibrary(
            name = "org.lwjgl:lwjgl:3.3.3",
            rules = listOf(MojangRule(action = "allow", os = MojangRuleOs(name = "windows")))
        )
        val desktopNatives = MojangLibrary(
            name = "org.lwjgl:lwjgl:3.3.3:natives-linux",
            downloads = MojangLibraryDownloads(
                artifact = MojangArtifact(path = "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar", url = "https://example.com")
            )
        )
        val pureJava = MojangLibrary(
            name = "com.google.guava:guava:32.1.2-jre",
            downloads = MojangLibraryDownloads(
                artifact = MojangArtifact(path = "com/google/guava/guava/32.1.2-jre/guava-32.1.2-jre.jar", url = "https://example.com")
            )
        )

        assertFalse(MojangInstaller.isLibraryAllowedOnAndroid(windowsOnly))
        assertFalse(MojangInstaller.isLibraryAllowedOnAndroid(desktopNatives))
        assertTrue(MojangInstaller.isLibraryAllowedOnAndroid(pureJava))
    }

    @Test
    fun `converts maven coordinates and deduplicates fabric over vanilla libraries`() {
        assertEquals(
            "net/fabricmc/fabric-loader/0.16.9/fabric-loader-0.16.9.jar",
            MojangInstaller.mavenCoordToPath("net.fabricmc:fabric-loader:0.16.9")
        )

        val libsRoot = File("/data/libraries").absoluteFile
        val rootPrefix = libsRoot.absolutePath.replace('\\', '/').trimEnd('/')
        val merged = FabricInstaller.mergeClasspathPreferringLoader(
            loaderJars = listOf("$rootPrefix/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"),
            vanillaJars = listOf(
                "$rootPrefix/org/ow2/asm/asm/9.5/asm-9.5.jar",
                "$rootPrefix/com/google/guava/guava/32.1.2-jre/guava-32.1.2-jre.jar"
            ),
            librariesRoot = libsRoot
        )
        assertEquals(2, merged.size)
        assertTrue(merged.contains("$rootPrefix/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"))
        assertFalse(merged.contains("$rootPrefix/org/ow2/asm/asm/9.5/asm-9.5.jar"))
    }

    @Test
    fun `authlib injector uses pinned versioned URL and SHA-256`() {
        assertEquals(64, AuthlibInjectorInstaller.EXPECTED_SHA256.length)
        assertTrue(AuthlibInjectorInstaller.DOWNLOAD_URLS.all { it.contains("1.2.8") && !it.contains("/latest/") })
    }
}
