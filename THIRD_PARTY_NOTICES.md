# Third-Party Notices and Licenses

Kryon Launcher is licensed under the **GNU General Public License v3.0** ([LICENSE](LICENSE)).

Kryon Launcher integrates, adapts, or downloads at runtime the following open-source components. Their respective licenses and source projects are documented below.

---

## 1. Host Bridge & Native Engine Components (Downloaded at Runtime)

* **ZalithLauncher 2 (tag `2.9.2`)** — [https://github.com/ZalithLauncher/ZalithLauncher2](https://github.com/ZalithLauncher/ZalithLauncher2)
  * License: **GNU General Public License v3.0 (GPL-3.0)**
  * Components used: `libpojavexec.so`, `libexithook.so`, `libdriver_helper.so`, `libpojavexec_awt.so`, `libawt_xawt.so`, `libjsound.so`, `libSDL3.so`, `libSDL2.so`, `liblinkerhook.so`, `libunpack200.so`, `MioLibPatcher.jar`, `MioLaunchWrapper.jar`, and adapted Java bridge classes in `core/runtime/src/main/java/`.
* **PojavLauncher** — [https://github.com/PojavLauncherTeam/PojavLauncher](https://github.com/PojavLauncherTeam/PojavLauncher)
  * License: **GNU General Public License v3.0 (GPL-3.0)**
  * Upstream origin for Android OpenJDK `JLI_Launch` hosting (`VMLauncher`), EGL context bridge, and `CallbackBridge`.
* **ByteHook** — [https://github.com/bytedance/bhook](https://github.com/bytedance/bhook)
  * License: **MIT License** (`libbytehook.so`).

## 2. Java Runtimes & AWT Compatibility (Downloaded at Runtime)

* **OpenJDK Android Builds (`jre-8`, `jre-17`, `jre-21`, `jre-25`)** (via ZalithLauncher 2 `2.9.2`)
  * License: **GNU General Public License v2.0 with the Classpath Exception (GPL-2.0-with-classpath-exception)**.
* **Caciocavallo (`cacio-shared`, `cacio-androidnw`, `cacio-tta`, `cacio-agent`)**
  * License: **GNU General Public License v2.0 with the Classpath Exception**.

## 3. LWJGL, Audio, and OpenGL Renderers (Downloaded at Runtime)

* **LWJGL 3.3.3 & 3.4.1** — [https://www.lwjgl.org/](https://www.lwjgl.org/)
  * License: **BSD-3-Clause License**.
* **SDL3 and sdl2-compat** — [https://github.com/libsdl-org/SDL](https://github.com/libsdl-org/SDL) / [https://github.com/libsdl-org/sdl2-compat](https://github.com/libsdl-org/sdl2-compat)
  * License: **Zlib License**.
* **FreeType (`libfreetype.so`)** — **FreeType License (FTL) / GPL-2.0**.
* **Shaderc (`libshaderc.so`)** — **Apache License 2.0**.
* **OpenAL Soft (`libopenal.so`)** — **GNU Lesser General Public License v2.0 or later (LGPL-2.0+)** (dynamically linked at runtime).
* **GL4ES (`libgl4es_114.so`)** — [https://github.com/ptitSeb/gl4es](https://github.com/ptitSeb/gl4es) — **MIT License**.
* **MobileGlues (`libmobileglues.so`)** — [https://github.com/MobileGL-Dev/MobileGlues](https://github.com/MobileGL-Dev/MobileGlues) — **GNU Lesser General Public License v2.1 / GPL-3.0 compatible**.
* **Mesa 3D — Kopper Zink stack (`libglxshim.so`, `libEGL_mesa.so`, `libzink_dri.so`, `libglapi.so`, `libcutils.so`)** (via ZalithLauncher 2 `2.9.2` `kopper-zink-release.aar`)
  * GL-over-Vulkan (zink Gallium driver), Mesa EGL, and the GLX shim — **MIT License** (Mesa 3D); license texts are shipped inside the Zalith engine pack (`assets/licenses/mesa-licenses.rst`).
* **JNA (`libjnidispatch.so`)** — **LGPL-2.1 / Apache-2.0**.
* **Android NDK C++ Shared (`libc++_shared.so`)** — **Apache-2.0 WITH LLVM-exception**.

## 4. Authentication Agent (Downloaded at Runtime when using Ely.by / Custom Authlib)

* **authlib-injector (`1.2.8`)** — [https://github.com/yushijinhun/authlib-injector](https://github.com/yushijinhun/authlib-injector)
  * License: **GNU General Public License v3.0 (GPL-3.0)**
  * Verified against pinned SHA-256 checksum on download.

## 5. Bundled Kotlin / Android Dependencies

* AndroidX (`core-ktx`, `lifecycle`, `activity-compose`, `navigation-compose`), Jetpack Compose BOM, Material 3 — **Apache License 2.0**
* Kotlin Standard Library, `kotlinx.coroutines`, `kotlinx.serialization` — **Apache License 2.0**
* OkHttp (`4.12.0`), Coil (`2.7.0`), Apache Commons Compress (`1.27.1`) — **Apache License 2.0**
* XZ for Java (`org.tukaani:xz`) — **0BSD / Public Domain**
