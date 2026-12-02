package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.RendererBackend
import java.io.File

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
        ldLibraryPath: String? = null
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
                        val norm = path.replace('\\', '/')
                        "/org/lwjgl/" in norm
                    }
                } else {
                    preparedGameFiles.classpathJars
                }
                addAll(filtered)
            }
        }.distinct()

        val lwjglNativeDir = rendererLibPath?.let { File(it).parentFile?.absolutePath }
        val libPathValue = ldLibraryPath ?: "${instanceDir.absolutePath}/natives"

        val jvmArgs = buildList {
            add("java")
            addAll(plan.jvmArgs)
            add("-Duser.home=${instanceDir.absolutePath}")
            add("-Djava.library.path=$libPathValue")
            add("-Dorg.lwjgl.librarypath=${lwjglNativeDir ?: libPathValue}")
            add("-Dorg.lwjgl.opengl.libname=${rendererLibPath ?: "libGL.so"}")
            add("-Djava.awt.headless=false")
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
            put("KRYON_RENDERER", effectiveRenderer.id)
            put("RENDERER", effectiveRenderer.id)
            put("KRYON_RESOLUTION_SCALE", instance.settings.resolutionScalePercent.toString())
            put("LIBGL_ES", if (effectiveRenderer == RendererBackend.GL4ES) "2" else "3")
            if (!lwjglNativeDir.isNullOrBlank()) {
                put("POJAV_NATIVEDIR", lwjglNativeDir)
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
