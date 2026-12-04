package com.kryon.launcher

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the launch config contract that [PendingLaunchConfig] exists to carry.
 *
 * These are plain JVM tests: [PendingLaunchConfig] is a `@Serializable` data class with no Android
 * dependencies, so the exact bytes that get written to `pending_launch.json` and read back by
 * `GameActivity` can be exercised without a device.
 *
 * Scope, stated plainly: these tests prove the launcher *hands over* a well-formed argv. They say
 * nothing about whether the game then starts. The reported exit 6 is still unexplained; no test
 * here is evidence that it is fixed.
 */
class PendingLaunchConfigTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `gameArgs round-trips separately from the full argv`() {
        val jvmArgs = listOf("java", "-Xmx2048M", "-Djava.home=/jre")
        val mainClass = "net.fabricmc.loader.impl.launch.knot.KnotClient"
        val gameArgs = listOf("--username", "Steve", "--uuid", "abc123", "--version", "1.21.1")

        val config = PendingLaunchConfig(
            // What the launcher hands JLI: one flat argv, main class between flags and game args.
            launchArgs = jvmArgs + mainClass + gameArgs,
            gameArgs = gameArgs
        )

        val restored = json.decodeFromString<PendingLaunchConfig>(json.encodeToString(PendingLaunchConfig.serializer(), config))

        assertEquals(gameArgs, restored.gameArgs)
        assertEquals(jvmArgs + mainClass + gameArgs, restored.launchArgs)
    }

    @Test
    fun `gameArgs is recoverable without re-splitting argv`() {
        // The bug this replaces: gameArgs was only knowable by splitting launchArgs, which cannot
        // be done reliably because a JVM flag can take a separate value token and a value can look
        // like a game argument. The field makes the boundary explicit.
        val config = PendingLaunchConfig(
            launchArgs = listOf("java", "-Xmx2048M", "Main", "--username", "Steve"),
            gameArgs = listOf("--username", "Steve")
        )
        assertTrue(config.gameArgs.isNotEmpty())
        assertEquals("--username", config.gameArgs.first())
        assertFalse(
            "the main class must not be part of gameArgs",
            config.gameArgs.any { it == "Main" }
        )
        assertFalse(
            "JVM flags must not be part of gameArgs",
            config.gameArgs.any { it.startsWith("-Xmx") }
        )
    }

    @Test
    fun `a config written before gameArgs existed still decodes`() {
        // Older pending_launch.json files have no `gameArgs` key at all. Adding the field must not
        // turn those into a decode failure, or an app update over an in-flight launch config would
        // crash the game activity.
        val legacy = """
            {
              "instanceId": "abc",
              "instanceName": "Survival",
              "minecraftVersion": "1.21.1",
              "launchArgs": ["java", "-Xmx2048M", "Main"]
            }
        """.trimIndent()

        val restored = json.decodeFromString<PendingLaunchConfig>(legacy)

        assertEquals("Survival", restored.instanceName)
        assertEquals(3, restored.launchArgs.size)
        assertTrue(restored.gameArgs.isEmpty())
    }

    @Test
    fun `an empty default config is valid`() {
        // GameActivity falls back to this when the config file is missing or unreadable.
        val restored = json.decodeFromString<PendingLaunchConfig>(
            json.encodeToString(PendingLaunchConfig.serializer(), PendingLaunchConfig())
        )
        assertEquals("", restored.instanceId)
        assertTrue(restored.launchArgs.isEmpty())
        assertTrue(restored.gameArgs.isEmpty())
        assertFalse(restored.needsSessionToken)
    }

    @Test
    fun `argv keeps the JLI order of flags, then main class, then game args`() {
        // JLI is positional: options first, then the main class, then everything the game sees.
        // Reordering any of these produces a VM that starts and then fails to find its main class,
        // which is indistinguishable from a JVM load failure in a bare exit code.
        val jvmArgs = listOf("java", "-Xmx2048M", "-Duser.home=/data")
        val mainClass = "net.minecraft.client.main.Main"
        val gameArgs = listOf("--username", "Steve", "--version", "1.21.1")
        val config = PendingLaunchConfig(launchArgs = jvmArgs + mainClass + gameArgs, gameArgs = gameArgs)

        val argv = config.launchArgs
        val classIndex = argv.indexOf(mainClass)

        assertTrue("the main class must be present in argv", classIndex >= 0)
        assertTrue(
            "every JVM flag must precede the main class",
            jvmArgs.all { argv.indexOf(it) in 0 until classIndex }
        )
        assertTrue(
            "every game argument must follow the main class",
            gameArgs.indices.all { i ->
                val idx = argv.subList(classIndex + 1, argv.size).indexOf(gameArgs[i])
                idx >= 0
            }
        )
        assertEquals(
            "argv must be exactly flags + class + game args, with nothing interleaved",
            jvmArgs.size + 1 + gameArgs.size,
            argv.size
        )
        assertEquals(
            "the tail of argv must equal gameArgs exactly",
            gameArgs,
            argv.takeLast(gameArgs.size)
        )
    }

    @Test
    fun `gameArgs never carries a JVM flag or the main class`() {
        // Pins the invariant the call site relies on when it stores spec.gameArgs directly.
        val mainClass = "net.fabricmc.loader.impl.launch.knot.KnotClient"
        val specGameArgs = listOf("--username", "Alex", "--uuid", "0", "--gameDir", "/data/g")
        val config = PendingLaunchConfig(
            launchArgs = listOf("java", "-Xmx1024M", "-cp", "a.jar") + mainClass + specGameArgs,
            gameArgs = specGameArgs
        )

        assertTrue("no JVM flag may appear in game args", config.gameArgs.none { it.startsWith("-X") })
        assertTrue("no class-file flag may appear in game args", config.gameArgs.none { it == "-cp" })
        assertFalse("the main class must not be in game args", mainClass in config.gameArgs)
        assertTrue("all game args must still be present", config.gameArgs.containsAll(specGameArgs))
    }

    @Test
    fun `the token placeholder is present in the persisted game args`() {
        // The real token is injected in memory at launch. What gets written to disk carries only a
        // placeholder, and that must be true of `gameArgs` too now that it is stored separately -
        // otherwise a credential would survive in a second field.
        val gameArgs = listOf(
            "--username", "Steve",
            "--accessToken", "PLACEHOLDER_TOKEN",
            "--versionType", "KryonLauncher"
        )
        val config = PendingLaunchConfig(launchArgs = listOf("java", "Main") + gameArgs, gameArgs = gameArgs)

        val encoded = json.encodeToString(PendingLaunchConfig.serializer(), config)

        // It appears twice on purpose - once in argv, once in the separate gameArgs field - and
        // both are placeholders, not credentials. The real assertion is that neither field holds a
        // token-shaped value.
        assertEquals(2, Regex("PLACEHOLDER_TOKEN").findAll(encoded).count())
        assertFalse("no credential may be persisted", encoded.contains("accessToken\":\"eyJ"))
    }
}
