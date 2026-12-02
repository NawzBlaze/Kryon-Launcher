package com.kryon.launcher.core.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun `converts maven coordinates to repository relative paths`() {
        assertEquals(
            "net/fabricmc/fabric-loader/0.16.9/fabric-loader-0.16.9.jar",
            MojangInstaller.mavenCoordToPath("net.fabricmc:fabric-loader:0.16.9")
        )
    }
}
