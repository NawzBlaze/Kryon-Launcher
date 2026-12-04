# ---------------------------------------------------------------- launcher entries
-keep class com.kryon.launcher.PendingLaunchConfig { *; }
-keepclassmembers class com.kryon.launcher.PendingLaunchConfig { *; }

-keep class com.kryon.launcher.core.model.** { *; }
-keepclassmembers class com.kryon.launcher.core.model.** { *; }

-keep class com.kryon.launcher.core.runtime.NativeBridge { *; }
-keepclassmembers class com.kryon.launcher.core.runtime.NativeBridge { *; }

# ---------------------------------------------------------------- JNI / bridge classes
# These are resolved by name from native code or by JNIEnv::GetMethodID, so renaming them, or
# their members, produces "no non-static method" / ClassNotFoundException at runtime only in
# the release build.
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

# ---------------------------------------------------------------- kotlinx.serialization
# Everything that is persisted - accounts, instances, renderer packs, the control layout, and
# every Modrinth/Mojang API model - goes through the compiler-generated serializer for its
# @Serializable class. That serializer is looked up reflectively at runtime, so without these
# rules R8 strips or renames it and the release build fails to load its own config while the
# debug build keeps working.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep the generated $$serializer for every @Serializable class and the companion that resolves it.
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# Kotlin internals the serialization plugin relies on.
-keepclassmembers class kotlin.Metadata { public *** *; }
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault

# Sealed/enum hierarchies are serialized by concrete subtype.
-keep,includedescriptorclasses class com.kryon.launcher.**$$serializer { *; }
-keepclassmembers class com.kryon.launcher.** {
    *** Companion;
}
