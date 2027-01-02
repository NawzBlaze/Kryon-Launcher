-keep class com.kryon.launcher.PendingLaunchConfig { *; }
-keepclassmembers class com.kryon.launcher.PendingLaunchConfig { *; }

-keep class com.kryon.launcher.core.model.** { *; }
-keepclassmembers class com.kryon.launcher.core.model.** { *; }

# Wave 2: every core module carries @Serializable DTOs and native entry
# points resolved by name; keep the whole core tree unobfuscated so R8
# can never rename a reflection/serialization target in a release build.
-keep class com.kryon.launcher.core.** { *; }
-keepclassmembers class com.kryon.launcher.core.** { *; }

-keep class com.kryon.launcher.core.runtime.NativeBridge { *; }
-keepclassmembers class com.kryon.launcher.core.runtime.NativeBridge { *; }

-keep class org.lwjgl.glfw.CallbackBridge { *; }
-keepclassmembers class org.lwjgl.glfw.CallbackBridge { *; }

# SDL resolves these classes and their native method tables by name in JNI_OnLoad.
-keep class org.libsdl.app.** { *; }
-keepclassmembers class org.libsdl.app.** { *; }

-keep class com.movtery.zalithlauncher.bridge.** { *; }
-keepclassmembers class com.movtery.zalithlauncher.bridge.** { *; }

-keep class com.movtery.zalithlauncher.game.input.CriticalNativeTest { *; }
-keepclassmembers class com.movtery.zalithlauncher.game.input.CriticalNativeTest { *; }

-keep class com.oracle.dalvik.VMLauncher { *; }
-keepclassmembers class com.oracle.dalvik.VMLauncher { *; }

-keep class com.bytedance.android.bytehook.** { *; }
-keepclassmembers class com.bytedance.android.bytehook.** { *; }

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
