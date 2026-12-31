-keep class com.nlsound.core.root.NLSoundRootService { *; }
-keep class com.nlsound.app.service.UsbMicQuickTileService { *; }
-keep class com.nlsound.app.service.DolbyAtmosQuickTileService { *; }

# Keep runtime-visible annotations (Room/Android/Compose) + SourceFile/LineNumberTable for readable crash reports
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault, SourceFile, LineNumberTable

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
