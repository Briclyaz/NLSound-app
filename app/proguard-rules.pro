-keep class com.nlsound.app.core.root.NLSoundRootService { *; }
-keep class com.nlsound.app.service.UsbMicQuickTileService { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep kotlinx.serialization generated serializers & @Serializable models
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.nlsound.app.**$$serializer { *; }
-keepclassmembers class com.nlsound.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.nlsound.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room database & entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
