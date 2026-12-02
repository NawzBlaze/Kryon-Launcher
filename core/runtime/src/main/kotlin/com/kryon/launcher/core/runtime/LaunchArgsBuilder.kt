package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.RendererBackend
import java.io.File
import java.util.TimeZone

data class LaunchSpec(
    val instanceId: String,
    val workingDir: File,
    val mainClass: String,
    val requiredJavaMajor: Int,
    val jvmArgs: List<String>,
    val gameArgs: List<String>,
    val environment: Map<String, String>,
    val activeRenderer: RendererBackend
)

object LaunchArgsBuilder {

    fun build(
        instance: MinecraftInstance,
        instanceDir: File,
        account: Account,
        plan: OptimizationPlan,
        authlibInjectorJarPath: String,
        preparedGameFiles: PreparedGameFiles? = null,
        lwjglOverrideJars: List<String> = emptyList(),
        rendererLibPath: String? = null,
        ldLibraryPath: String? = null,
        javaHomeDir: String? = null,
        nativeEngineDir: String? = null,
        cacheDirPath: String? = null,
        surfaceWidth: Int = 1280,
        surfaceHeight: Int = 720
    ): LaunchSpec {
        val effectiveRenderer = if (instance.settings.renderer == RendererBackend.AUTO) {
            plan.recommendedRenderer
        } else {
            instance.settings.renderer
        }

        val mainClass = preparedGameFiles?.mainClass ?: "net.minecraft.client.main.Main"
        val requiredJava = preparedGameFiles?.requiredJavaMajor ?: 21

        val combinedClasspath = buildList {
            addAll(lwjglOverrideJars)
            if (preparedGameFiles != null) {
                val filtered = if (lwjglOverrideJars.isNotEmpty()) {
                    preparedGameFiles.classpathJars.filterNot { path ->
                        "/org/lwjgl/" in path.replace('\\', '/')
                    }
                } else {
                    preparedGameFiles.classpathJars
                }
                addAll(filtered)
            }
        }.distinct()

        val engineDir = nativeEngineDir ?: rendererLibPath?.let { File(it).parentFile?.absolutePath }
        val libPathValue = ldLibraryPath ?: "${instanceDir.absolutePath}/natives"
        val openAlPath = engineDir?.let { File(it, "libopenal.so").takeIf(File::exists)?.absolutePath }
        val freetypePath = engineDir?.let { File(it, "libfreetype.so").takeIf(File::exists)?.absolutePath }
        val hsErrPath = File(instanceDir, "hs_err.log").absolutePath

        val jvmArgs = buildList {
            add("java")
            addAll(plan.jvmArgs)
            add("-XX:ErrorFile=$hsErrPath")
            if (!javaHomeDir.isNullOrBlank()) {
                add("-Djava.home=$javaHomeDir")
            }
            if (!cacheDirPath.isNullOrBlank()) {
                add("-Djava.io.tmpdir=$cacheDirPath")
            }
            add("-Duser.home=${instanceDir.absolutePath}")
            add("-Duser.timezone=${TimeZone.getDefault().id}")
            add("-Dos.name=Linux")
            add("-Dos.version=Android-Kryon")
            add("-Djava.awt.headless=true")
            add("-Djava.library.path=$libPathValue")
            add("-Dorg.lwjgl.librarypath=${engineDir ?: libPathValue}")
            add("-Dorg.lwjgl.opengl.libname=${rendererLibPath ?: "libGL.so"}")
            if (openAlPath != null) add("-Dorg.lwjgl.openal.libname=$openAlPath")
            if (freetypePath != null) add("-Dorg.lwjgl.freetype.libname=$freetypePath")
            add("-Dorg.lwjgl.system.allocator=system")
            add("-Dglfwstub.windowWidth=$surfaceWidth")
            add("-Dglfwstub.windowHeight=$surfaceHeight")
            add("-Dglfwstub.initEgl=false")
            add("-Dfml.earlyprogresswindow=false")
            add("-Dloader.disable_forked_guis=true")
            add("-Dsodium.checks.issue2561=false")
            add("-Dlog4j2.formatMsgNoLookups=true")
            add("-Dfile.encoding=UTF-8")
            add("-XX:ActiveProcessorCount=${Runtime.getRuntime().availableProcessors().coerceAtLeast(1)}")

            if (account.useAuthlibInjector) {
                val target = when (account.authType) {
                    AuthType.ELY_BY -> "ely.by"
                    AuthType.CUSTOM_AUTHLIB -> account.authServerUrl.orEmpty()
                    else -> ""
                }
                if (target.isNotBlank()) {
                    add("-javaagent:$authlibInjectorJarPath=$target")
                }
            }
            if (instance.settings.customJvmArgs.isNotBlank()) {
                addAll(instance.settings.customJvmArgs.trim().split(Regex("\\s+")))
            }
            if (combinedClasspath.isNotEmpty()) {
                add("-cp")
                add(combinedClasspath.joinToString(File.pathSeparator))
            }
            add(mainClass)
        }

        val gameArgs = buildList {
            add("--username"); add(account.username)
            add("--uuid"); add(account.uuid)
            add("--version"); add(instance.minecraftVersion)
            add("--gameDir"); add(instanceDir.absolutePath)
            add("--assetsDir"); add(preparedGameFiles?.assetsDirPath ?: File(instanceDir, "assets").absolutePath)
            add("--assetIndex"); add(preparedGameFiles?.assetIndexId ?: instance.minecraftVersion)
            add("--userType"); add(if (account.authType == AuthType.MICROSOFT) "msa" else "mojang")
            add("--accessToken"); add(account.accessToken.ifBlank { "0" })
            add("--versionType"); add("KryonLauncher")
        }

        val env = buildMap {
            put("HOME", instanceDir.absolutePath)
            if (!javaHomeDir.isNullOrBlank()) put("JAVA_HOME", javaHomeDir)
            if (!cacheDirPath.isNullOrBlank()) put("TMPDIR", cacheDirPath)
            put("KRYON_RENDERER", effectiveRenderer.id)
            put("RENDERER", effectiveRenderer.id)
            put("KRYON_RESOLUTION_SCALE", instance.settings.resolutionScalePercent.toString())
            put("LIBGL_ES", if (effectiveRenderer == RendererBackend.GL4ES) "2" else "3")
            put("ALSOFT_DRIVERS", "opensl")
            if (!engineDir.isNullOrBlank()) {
                put("POJAV_NATIVEDIR", engineDir)
            }
            if (!rendererLibPath.isNullOrBlank()) {
                put("KRYON_EGL_LIBRARY", rendererLibPath)
            }
            if (!ldLibraryPath.isNullOrBlank()) {
                put("LD_LIBRARY_PATH", ldLibraryPath)
            }
        }

        return LaunchSpec(
            instanceId = instance.id,
            workingDir = instanceDir,
            mainClass = mainClass,
            requiredJavaMajor = requiredJava,
            jvmArgs = jvmArgs,
            gameArgs = gameArgs,
            environment = env,
            activeRenderer = effectiveRenderer
        )
    }
}
