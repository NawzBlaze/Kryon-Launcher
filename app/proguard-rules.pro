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

-keep class com.oracle.dalvik.VMLauncher { *; }
-keepclassmembers class com.oracle.dalvik.VMLauncher { *; }

-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
