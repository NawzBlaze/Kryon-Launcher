package com.kryon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Pins the QA-only manifest experiment and, just as importantly, pins that production is untouched.
 *
 * `android:allowNativeHeapPointerTagging="false"` is a *safety downgrade* applied to one flavor to
 * test a hypothesis about a native SIGABRT on arm64. The failure mode this test exists to prevent
 * is it quietly leaking into the production manifest, where it would disable a memory-safety
 * mechanism for every user on the strength of one device's crash.
 *
 * The merged manifest is the real source of truth, so CI also inspects the built APK
 * (`Verify QA APK identity and signature`, using aapt2). This test is the fast, local half: it
 * reads the source manifests in the module and asserts the attribute is declared in `qa` and
 * nowhere else.
 */
class QaManifestExperimentTest {

    private val moduleRoot: File = run {
        // Gradle runs unit tests with the module dir as the working directory in some setups and
        // the repo root in others. Find `app/src` by walking up rather than assuming.
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/AndroidManifest.xml")
            if (candidate.isFile) return@run dir
            val nested = File(dir, "src/main/AndroidManifest.xml")
            if (nested.isFile && File(dir, "src/qa").exists()) return@run dir.parentFile
            dir = dir.parentFile
        }
        error("Could not locate the app module from ${File(".").absolutePath}")
    }

    private val mainManifest: File = File(moduleRoot, "src/main/AndroidManifest.xml")
    private val qaManifest: File = File(moduleRoot, "src/qa/AndroidManifest.xml")
    private val ptrTagManifest: File = File(moduleRoot, "src/ptrTag/AndroidManifest.xml")

    private data class AppAttributes(val attributes: Map<String, String>)

    private fun readApplicationAttributes(file: File): AppAttributes {
        assertTrue("manifest is missing: ${file.absolutePath}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply {
            // No external entities: a manifest is a fixed local file, and a parser that resolves
            // network DTDs in a unit test is a liability, not a feature.
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val document = factory.newDocumentBuilder().parse(file)
        val apps = document.getElementsByTagName("application")
        assertEquals("expected exactly one <application> in ${file.name}", 1, apps.length)
        val node = apps.item(0)
        val attrs = node.attributes
        val map = buildMap {
            for (i in 0 until attrs.length) {
                val attr = attrs.item(i)
                // Reduce to the local name so a namespace prefix cannot change the key.
                val name = attr.nodeName.substringAfter(':')
                if (name.startsWith("xmlns")) continue
                put(name, attr.nodeValue)
            }
        }
        return AppAttributes(map)
    }

    @Test
    fun `the QA flavor declares the pointer tagging opt-out`() {
        val qa = readApplicationAttributes(qaManifest)
        assertEquals(
            "QA must disable native heap pointer tagging for the experiment to mean anything",
            "false",
            qa.attributes["allowNativeHeapPointerTagging"]
        )
    }

    @Test
    fun `production does not declare the pointer tagging opt-out`() {
        // This is the load-bearing assertion. If this fails, a QA experiment has escaped into the
        // shipping app and every user lost a hardware-assisted memory-safety check.
        val main = readApplicationAttributes(mainManifest)
        assertFalse(
            "production must NOT disable pointer tagging; that decision needs its own evidence",
            main.attributes.containsKey("allowNativeHeapPointerTagging")
        )
    }

    @Test
    fun `production keeps its application id and QA keeps its distinct one`() {
        // Guarded here because the whole point of the experiment is that it is scoped to a
        // separate, side-by-side installable app.
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        assertTrue(
            "production applicationId changed",
            gradle.contains("""applicationId = "com.kryon.launcher"""")
        )
        assertTrue(
            "QA applicationId changed",
            gradle.contains("""applicationId = "com.kryon.launcher.qa"""")
        )
        assertTrue(
            "the QA flavor must still have a versionNameSuffix so the two builds are distinguishable",
            gradle.contains("""versionNameSuffix = "-qa"""")
        )
    }

    @Test
    fun `the opt-out is documented as an experiment with its risks`() {
        // A bare attribute with no explanation is how a temporary diagnostic becomes permanent.
        val qaText = qaManifest.readText()
        listOf(
            "controlled compatibility experiment",
            "NOT a fix",
            "SIGABRT",
            "must not be promoted to production",
        ).forEach { required ->
            assertTrue(
                "the QA manifest must explain itself: expected to mention '$required'",
                qaText.contains(required, ignoreCase = true)
            )
        }
    }

    @Test
    fun `target sdk is pinned so a platform change is visible`() {
        // The attribute's meaning depends on the platform version the app targets. Pinning it here
        // means a future bump shows up as a test failure to review, rather than silently changing
        // the behaviour of the experiment.
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        assertTrue("targetSdk 35 expected", gradle.contains("targetSdk = 35"))
        assertTrue("compileSdk 35 expected", gradle.contains("compileSdk = 35"))
    }
    @Test
    fun `each flavor declares its package id absolutely so AGP has nothing to infer`() {
        // The first attempt used applicationIdSuffix on ptrTag and assumed it appended to the qa
        // flavor's id. It did not: flavors in one dimension are alternatives, not layers, so the
        // variant inherited defaultConfig's id and shipped com.kryon.launcher.ptrtag. CI read that
        // back out of the built APK. An absolute id per flavor removes the inference, and this test
        // pins all three literals.
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        val flavors = flavorBodies(gradle)

        assertEquals(
            "production package id changed",
            "com.kryon.launcher",
            idOf(flavors["production"].orEmpty())
        )
        assertEquals(
            "qa package id changed",
            "com.kryon.launcher.qa",
            idOf(flavors["qa"].orEmpty())
        )
        assertEquals(
            "ptrTag package id changed",
            "com.kryon.launcher.qa.ptrtag",
            idOf(flavors["ptrTag"].orEmpty())
        )

        // A suffix stacked on an absolute id changes the id at assemble time, which is the exact
        // class of bug this test exists for.
        assertEquals("all three flavors must be present", 3, flavors.size)
        flavors.forEach { (name, body) ->
            assertFalse(
                "$name must not use applicationIdSuffix; the ids are absolute",
                body.contains("applicationIdSuffix")
            )
        }
    }

    /**
     * Splits the productFlavors block into flavor name -> body by brace depth.
     *
     * A substring-before("}") split is not good enough: the flavor bodies contain no closing brace
     * today, but the one that precedes them (closing `applicationId`) sits inside the block and
     * would truncate it, silently reading the wrong text. Counting braces is the only version that
     * keeps working when a flavor gains a nested block such as a resValue or a testOptions.
     */
    private fun flavorBodies(gradle: String): Map<String, String> {
        val block = gradle.substringAfter("productFlavors {").substringBefore("\n    flavorDimensions")
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < block.length) {
            val create = block.indexOf("create(", i)
            if (create < 0) break
            val nameStart = block.indexOf('"', create)
            val nameEnd = block.indexOf('"', nameStart + 1)
            if (nameStart < 0 || nameEnd < 0) break
            val name = block.substring(nameStart + 1, nameEnd)
            val open = block.indexOf('{', nameEnd)
            if (open < 0) break
            var depth = 0
            var j = open
            while (j < block.length) {
                when (block[j]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                j++
            }
            out[name] = block.substring(open + 1, j)
            i = j
        }
        return out
    }

    private fun idOf(flavorBody: String): String =
        Regex("""applicationId\s*=\s*"([^"]+)"""").find(flavorBody)?.groupValues?.get(1)
            ?: error("no applicationId found in flavor body")

    @Test
    fun `both QA overlays declare the same opt-out so the experiment cannot drift`() {
        // The overlays are intentionally duplicated because AGP source sets do not inherit across
        // flavors. This is the guard that keeps the duplicate honest.
        val qa = readApplicationAttributes(qaManifest).attributes
        val ptrTag = readApplicationAttributes(ptrTagManifest).attributes
        assertEquals(
            "the ptrTag overlay must declare the same opt-out as qa",
            qa["allowNativeHeapPointerTagging"],
            ptrTag["allowNativeHeapPointerTagging"]
        )
        assertEquals("false", ptrTag["allowNativeHeapPointerTagging"])
    }

    @Test
    fun `neither the production manifest nor the main source set disables tagging`() {
        val main = readApplicationAttributes(mainManifest).attributes
        assertFalse(
            "the production manifest must never declare the opt-out",
            main.containsKey("allowNativeHeapPointerTagging")
        )
    }

    @Test
    fun `each QA flavor carries the disabling BuildConfig value and its own version suffix`() {
        val gradle = File(moduleRoot, "build.gradle.kts").readText()
        val ptrTagBlock = gradle.substringAfter("""create("ptrTag")""").substringBefore("}")
        assertTrue(
            "ptrTag must report tagging as disabled, matching its manifest",
            ptrTagBlock.contains("""buildConfigField("String", "NATIVE_HEAP_POINTER_TAGGING", "\"false\"")""")
        )
        assertTrue(
            "ptrTag needs its own versionNameSuffix so three builds are distinguishable",
            ptrTagBlock.contains("""versionNameSuffix = "-ptrtag"""")
        )
    }
}
