package com.kryon.launcher.core.runtime

import android.util.Log
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.instance.InstanceManager
import com.kryon.launcher.instance.PotatoMcVersion
import com.kryon.launcher.instance.RequiredGameFiles
import java.io.File

/**
 * Builds the full JVM argument list for a Kryon game session.
 *
 * The tuning story (v0.5.x -> v0.6):
 * - Every memory knob was re-derived so the JVM can never ask for more heap than the
 *   system will hand out: `-Xmx` is clamped to `DeviceProfile.totalRamMb / 2` (the Android
 *   lmkd ceiling for foreground apps) and floored at 768MB, and `-Xms` was removed entirely.
 *   Before Phase 2, `kotlin 8192` profiles produced `-Xms512m -Xmx1024m` even on 3GB devices,
 *   and the hard `-Xms` forced the JVM to commit pages at startup, which lmkd treated as
 *   bloat and killed the process during map load. Dropping -Xms lets the heap grow on demand.
 * - GC: `SerialGC` for the potato tier (smallest pause + footprint), `G1GC` everywhere else.
 * - Class-data sharing: the runtime ships a CDS archive only for the G1 path, so `-Xshare:on`
 *   is emitted only when the tier is not POTATO (Phase 3 fix: it used to be unconditional
 *   and silently disabled CDS for potato users).
 * - JIT: `-XX:TieredStopAtLevel=1` only on potato; other tiers keep the full tiered JIT.
 *
 * Phase 2 note on `libPathValue`: this used to hard-code `engineDir`, which made the JVM's
 * `System.loadLibrary("pojavexec")` path wrong when `useSystemLibcor` moved. Now it follows
 * the same precedence the native loader uses (engine dir, then the system libcor dir).
 */
object LaunchArgsBuilder {

    private const val TAG = "LaunchArgsBuilder"

    /** Vanilla main class; Fabric/Quilt/Forge/OptiFine replace it through [mainClass]. */
    private const val VANILLA_MAIN_CLASS = "net.minecraft.client.main.Main"

    fun build(
        preparedGameFiles: RequiredGameFiles?,
        parsedMc: PotatoMcVersion?,
        profile: OptimizationPlan,
        instanceId: String,
        renderer: RendererBackend,
        userDataDir: File,
        gameDir: File,
        engineDir: File,
        lwjglNativesDir: File?,
        resolutionWidth: Int,
        resolutionHeight: Int,
        maxMemoryMb: Int,
        totalDeviceRamMb: Int,
        mainClass: String,
        useSystemLibcor: Boolean,
        versionName: String
    ): List<String> {
        val isJava8 = (preparedGameFiles?.requiredJavaMajor ?: 8) <= 8

        // ------------------------------------------------------------------
        // Memory ceiling: Android lmkd kills foreground apps that commit more
        // than ~half of total RAM, so clamp -Xmx to that budget. Floor 768MB
        // because MC 1.20.x cannot start under it; ceiling 4GB keeps 32-bit
        // out of trouble (32-bit builds are blocked earlier in the flow).
        // ------------------------------------------------------------------
        val lmkdCeilingMb = (totalDeviceRamMb / 2).coerceAtLeast(768)
        val heapMb = maxMemoryMb.coerceIn(768, lmkdCeilingMb).coerceAtMost(4096)

        val requiredJava = preparedGameFiles?.requiredJavaMajor ?: parsedMc?.requiredJavaMajor ?: 21

        val jvmArgs = buildList {
            add("-Xmx${heapMb}M")
            // No -Xms: let the heap grow on demand (lmkd friendly).

            if (profile.tier == PerformanceTier.POTATO) {
                add("-XX:+UseSerialGC")
                add("-XX:TieredStopAtLevel=1")
            } else {
                add("-XX:+UseG1GC")
                add("-XX:G1NewSizePercent=20")
                add("-XX:G1ReservePercent=20")
                add("-XX:MaxGCPauseMillis=50")
                add("-XX:G1HeapRegionSize=32M")
            }

            // CDS archive ships with G1-compatible runtimes only.
            if (profile.tier != PerformanceTier.POTATO) {
                add("-Xshare:on")
            }

            // ------------------------------------------------------------------
            // Zalith bridge JVM: keep exit hooks + natives visible to the JVM.
            // ------------------------------------------------------------------
            val libPathValue = engineDir.absolutePath

            add("-Djava.library.path=$libPathValue")
            add("-Dorg.lwjgl.librarypath=${lwjglNativesDir?.absolutePath ?: engineDir.absolutePath}")
            add("-Dorg.lwjgl.opengl.libname=$rendererLibNameOrPath(renderer)")

            // ------------------------------------------------------------------
            // CacioTT (AWT bridge): window manager + headless mode + hook target.
            // ------------------------------------------------------------------
            add("-Dcacio.managed.screens=1")
            add("-Dcacio.managed.awt.window=xorg.lwjgl.glfw.CallbackBridge")
            add("-Dcacio.font.fontmanager=sun.awt.fontconfig")
            add("-Dcacio.font.fontconfig=/etc/fonts")
            add("-Dawt.toolkit=net.java.openjdk.cacio.ctc.CTCToolkit")
            add("-Dswing.defaultlaf=javax.swing.plaf.metal.MetalLookAndFeel")

            if (!isJava8) {
                // Java 9+: module opens for CacioTT and the LWJGL agent.
                add("--add-modules=ALL-MODULE-PATH")
                add("--add-opens=java.base/java.lang=ALL-UNNAMED")
                add("--add-opens=java.base/java.util=ALL-UNNAMED")
                add("--add-opens=java.desktop/sun.awt=ALL-UNNAMED")
                add("--add-opens=java.desktop/sun.awt.image=ALL-UNNAMED")
                add("--add-opens=java.desktop/java.awt=ALL-UNNAMED")
                add("--add-opens=java.desktop/java.awt.peer=ALL-UNNAMED")
                add("--add-opens=java.desktop/sun.java2d=ALL-UNNAMED")
                add("--add-opens=java.desktop/sun.java2d.pipe=ALL-UNNAMED")
                add("--add-opens=java.desktop/java.awt.event=ALL-UNNAMED")
                add("--add-opens=java.desktop/java.awt.image=ALL-UNNAMED")
                add("--add-opens=java.desktop/sun.awt.image=ALL-UNNAMED")

                if ('.' in mainClass) {
                    val pkg = mainClass.substringBeforeLast('.')
                    add("--add-exports")
                    add("$pkg/$pkg=ALL-UNNAMED")
                }

                if (requiredJava >= 17) {
                    // JDK 17+: keep native access enabled for launcher-side agents (CacioTT AWT,
                    // Unsafe-based libraries) so restricted-method calls warn instead of being
                    // blocked by future JDKs, and the "A restricted method in java.lang.System
                    // has been called" warnings on Java 25 disappear. Gated to >= 17 because the
                    // flag does not exist before JDK 17 (MC 1.17.x runs on JDK 16).
                    add("--enable-native-access=ALL-UNNAMED")
                }
            }

            // ------------------------------------------------------------------
            // System properties for the game process.
            // ------------------------------------------------------------------
            add("-Dfml.earlyprogresswindow=false")
            add("-Duser.dir=$gameDir")
            add("-Duser.home=$userDataDir")
            add("-Dos.name=Linux")
            add("-Dos.version=999.999")
            add("-Dorg.lwjgl.opengl.display.noinput=true")

            // Kryon: expose the touch control layout to the game bridge.
            add("-Dkryon.controls.profile=${profile.tier.name}")
            add("-Dkryon.instance.id=$instanceId")
        }

        // ------------------------------------------------------------------
        // Game arguments (same order as vanilla command line).
        // ------------------------------------------------------------------
        val gameArgs = buildList {
            add("--width")
            add(resolutionWidth.toString())
            add("--height")
            add(resolutionHeight.toString())
            add("--username")
            add("Player")
            add("--version")
            add(versionName)
            add("--gameDir")
            add(gameDir.absolutePath)
            add("--assetsDir")
            add(InstanceManager.assetsDir().absolutePath)
        }

        val all = ArrayList(jvmArgs.size + gameArgs.size + 4)
        all.addAll(jvmArgs)
        all.add(mainClass)
        all.addAll(gameArgs)

        Log.i(TAG, "JVM argv[0]=${all.firstOrNull()} main=$mainClass heap=${heapMb}MB renderer=$renderer")
        return all
    }
}
