-keep class com.nlsound.core.root.NLSoundRootService { *; }
-keep class com.nlsound.app.service.UsbMicQuickTileService { *; }
-keep class com.nlsound.app.service.DolbyAtmosQuickTileService { *; }

# Keep only runtime-visible annotations needed by Room/Android/Compose
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault

# Strip verbose/debug/info logs in release builds (preserve warnings & errors)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Keep Room database & entities
-keep class * extends androidx.room3.RoomDatabase
-keep @androidx.room3.Entity class * { *; }

# Keep Android AudioEffect reflection used by DapAudioEffectTransport
-keep class android.media.audiofx.AudioEffect { *; }
