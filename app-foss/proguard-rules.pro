# P8: strip all Log.* calls in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# Keep WorkManager workers & manifest receivers instantiated via reflection
-keep class de.mptfire.woofwoof.core.work.** { *; }

# Keep kotlinx.serialization models & generated serializers in :core
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class de.mptfire.woofwoof.core.model.**$$serializer { *; }
-keepclassmembers class de.mptfire.woofwoof.core.model.** {
    *** Companion;
}
-keep,includedescriptorclasses class de.mptfire.woofwoof.core.sysinfo.**$$serializer { *; }
-keepclassmembers class de.mptfire.woofwoof.core.sysinfo.** {
    *** Companion;
}
-keep,includedescriptorclasses class de.mptfire.woofwoof.core.export.**$$serializer { *; }
-keepclassmembers class de.mptfire.woofwoof.core.export.** {
    *** Companion;
}
