package com.kryon.launcher.core.runtime

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

/** Safe, token-free facts about the native Java launcher passed as argv[0] to JLI_Launch. */
data class JavaLaunchDiagnostics(
    val path: String,
    val canonicalPath: String,
    val exists: Boolean,
    val isSymbolicLink: Boolean,
    val isRegularFile: Boolean,
    val fileType: String,
    val elfAbi: String?,
    val expectedAbi: String,
    val abiMatchesExpected: Boolean,
    val mode: String,
    val ownerExecuteBit: Boolean,
    val canExecute: Boolean,
    val parentDirectoriesTraversable: Boolean,
    val noExecMount: Boolean?,
    val selinuxContext: String?,
    val androidDataExecPolicyMayDeny: Boolean
) {
    fun toReportString(): String = buildString {
        appendLine("Java launcher path: $path")
        appendLine("Java launcher canonical path: $canonicalPath")
        appendLine("Java launcher exists=$exists symlink=$isSymbolicLink regular=$isRegularFile type=$fileType ELF_ABI=${elfAbi ?: "unknown"} expectedABI=$expectedAbi abiMatches=$abiMatchesExpected")
        appendLine("Java launcher POSIX mode=$mode ownerExecuteBit=$ownerExecuteBit canExecute=$canExecute parentDirectoriesTraversable=$parentDirectoriesTraversable")
        appendLine("Java launcher noExecMount=${noExecMount?.toString() ?: "unknown"} SELinux context=${selinuxContext ?: "unavailable"} androidDataExecPolicyMayDeny=$androidDataExecPolicyMayDeny")
    }.trimEnd()

    companion object {
        fun inspect(
            javaFile: File,
            expectedAbi: String,
            androidApi: Int,
            targetSdk: Int,
            mountTable: String? = readMountTable(),
            selinuxContext: String? = readSelinuxContext(javaFile)
        ): JavaLaunchDiagnostics {
            val canonical = runCatching { javaFile.canonicalPath }.getOrDefault(javaFile.absolutePath)
            val pathFile = File(canonical)
            val symbolicLink = runCatching { Files.isSymbolicLink(javaFile.toPath()) }.getOrDefault(false)
            val regular = runCatching { Files.isRegularFile(javaFile.toPath()) }.getOrDefault(javaFile.isFile)
            val exists = javaFile.exists()
            val elfAbi = if (regular) AbiUtils.readElfAbi(javaFile) else null
            val mode = readMode(javaFile)
            val parentTraversable = parentDirectoriesTraversable(javaFile)
            val fileType = when {
                symbolicLink && !exists -> "broken symlink"
                symbolicLink && regular -> "symlink to regular file"
                !exists -> "missing"
                !regular -> "non-regular file"
                isElf(javaFile) -> "ELF${elfClass(javaFile) ?: "?"}${elfAbi?.let { " ($it)" } ?: " (unknown ABI)"}"
                else -> "regular non-ELF file"
            }
            return JavaLaunchDiagnostics(
                path = javaFile.absolutePath,
                canonicalPath = canonical,
                exists = exists,
                isSymbolicLink = symbolicLink,
                isRegularFile = regular,
                fileType = fileType,
                elfAbi = elfAbi,
                expectedAbi = AbiUtils.normalizeAbi(expectedAbi),
                abiMatchesExpected = elfAbi?.let { AbiUtils.normalizeAbi(it) == AbiUtils.normalizeAbi(expectedAbi) } == true,
                mode = mode,
                ownerExecuteBit = modeHasOwnerExecute(javaFile),
                canExecute = javaFile.canExecute(),
                parentDirectoriesTraversable = parentTraversable,
                noExecMount = mountTable?.let { isNoExecMountedAt(pathFile, it) },
                selinuxContext = selinuxContext,
                androidDataExecPolicyMayDeny = androidApi >= 29 && targetSdk >= 29 && isAppDataPath(canonical)
            )
        }

        fun isValidForAbi(diagnostics: JavaLaunchDiagnostics, expectedAbi: String): Boolean =
            diagnostics.exists && diagnostics.isRegularFile &&
                diagnostics.elfAbi?.let { AbiUtils.normalizeAbi(it) == AbiUtils.normalizeAbi(expectedAbi) } == true

        /** Uses only the file's owner execute bit: this JRE is private to the application UID. */
        fun restoreOwnerExecute(file: File): Boolean =
            // File.setExecutable is a Java method: named arguments are a compile error here,
            // and `true` means owner-only, matching the other call sites in this module.
            file.isFile && file.setExecutable(true, true)

        private fun parentDirectoriesTraversable(file: File): Boolean {
            var parent = file.absoluteFile.parentFile ?: return false
            while (true) {
                if (!parent.isDirectory || !parent.canExecute()) return false
                parent = parent.parentFile ?: return true
            }
        }

        private fun modeHasOwnerExecute(file: File): Boolean = runCatching {
            PosixFilePermission.OWNER_EXECUTE in Files.getPosixFilePermissions(file.toPath())
        }.getOrDefault(file.canExecute())

        private fun readMode(file: File): String {
            if (!file.exists()) return "missing"
            val permissions = runCatching {
                Files.getPosixFilePermissions(file.toPath())
            }.getOrNull() ?: return "unavailable"
            val bits = listOf(
                PosixFilePermission.OWNER_READ to 0x100,
                PosixFilePermission.OWNER_WRITE to 0x80,
                PosixFilePermission.OWNER_EXECUTE to 0x40,
                PosixFilePermission.GROUP_READ to 0x20,
                PosixFilePermission.GROUP_WRITE to 0x10,
                PosixFilePermission.GROUP_EXECUTE to 0x08,
                PosixFilePermission.OTHERS_READ to 0x04,
                PosixFilePermission.OTHERS_WRITE to 0x02,
                PosixFilePermission.OTHERS_EXECUTE to 0x01
            ).fold(0) { value, (permission, bit) -> if (permission in permissions) value or bit else value }
            return "0${bits.toString(8).padStart(3, '0')}"
        }

        private fun isElf(file: File): Boolean = runCatching {
            file.inputStream().use { input ->
                input.read() == 0x7f && input.read() == 'E'.code &&
                    input.read() == 'L'.code && input.read() == 'F'.code
            }
        }.getOrDefault(false)

        private fun elfClass(file: File): String? = runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(5)
                var offset = 0
                while (offset < header.size) {
                    val read = input.read(header, offset, header.size - offset)
                    if (read <= 0) return null
                    offset += read
                }
                when (header[4].toInt()) {
                    1 -> "32"
                    2 -> "64"
                    else -> null
                }
            }
        }.getOrNull()

        private fun isAppDataPath(path: String): Boolean =
            path.startsWith("/data/user/") || path.startsWith("/data/data/") || path.startsWith("/data/user_de/")

        private fun readMountTable(): String? = runCatching { File("/proc/self/mounts").readText() }.getOrNull()

        private fun readSelinuxContext(file: File): String? = runCatching {
            // Os.getxattr returns ByteArray? : a missing attribute (the common case on devices
            // without SELinux labels on app data) yields null, and calling toString on a nullable
            // receiver does not compile.
            val raw = android.system.Os.getxattr(file.absolutePath, "security.selinux") ?: return null
            raw.toString(Charsets.UTF_8)
                .trimEnd('\u0000')
                .takeIf { it.isNotBlank() }
        }.getOrNull()

        internal fun isNoExecMountedAt(file: File, mountTable: String): Boolean? {
            val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            val mount = mountTable.lineSequence().mapNotNull { line ->
                val fields = line.split(' ')
                if (fields.size < 4) return@mapNotNull null
                val mountPoint = fields[1]
                    .replace("\\040", " ")
                    .replace("\\011", "\t")
                    .replace("\\134", "\\")
                val isPathOnMount = path == mountPoint || path.startsWith(mountPoint.trimEnd('/') + "/")
                if (!isPathOnMount) null else mountPoint to fields[3].split(',')
            }.maxByOrNull { it.first.length } ?: return null
            return "noexec" in mount.second
        }
    }
}
