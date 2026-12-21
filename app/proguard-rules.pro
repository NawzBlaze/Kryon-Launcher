-keep class com.kryon.launcher.PendingLaunchConfig { *; }
-keepclassmembers class com.kryon.launcher.PendingLaunchConfig { *; }

-keep class com.kryon.launcher.core.model.** { *; }
-keepclassmembers class com.kryon.launcher.core.model.** { *; }

-keep class com.kryon.launcher.core.runtime.NativeBridge { *; }
-keepclassmembers class com.kryon.launcher.core.runtime.NativeBridge { *; }

-keep class org.lwjgl.glfw.CallbackBridge { *; }
-keepclassmembers class org.lwjgl.glfw.CallbackBridge { *; }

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
