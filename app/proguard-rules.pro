-keep class com.nlsound.core.root.NLSoundRootService { *; }
-keep class com.nlsound.app.service.UsbMicQuickTileService { *; }
-keep class com.nlsound.app.service.DolbyAtmosQuickTileService { *; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# Keep kotlinx.serialization generated serializers & @Serializable models across all modules
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class * {
    public static kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.nlsound.**$$serializer { *; }
-keep,includedescriptorclasses class com.daxtune.**$$serializer { *; }
-keepclassmembers class com.nlsound.** {
    *** Companion;
}
-keepclassmembers class com.daxtune.** {
    *** Companion;
}
-keepclasseswithmembers class com.nlsound.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.daxtune.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.nlsound.core.audio.acdb.** { *; }
-keep class com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation { *; }
-keep class * implements com.nlsound.core.audio.acdb.recipe.AcdbRecipeOperation { *; }

# Keep Room database & entities
-keep class * extends androidx.room3.RoomDatabase
-keep @androidx.room3.Entity class * { *; }

# Keep Android AudioEffect reflection used by DapAudioEffectTransport
-keep class android.media.audiofx.AudioEffect { *; }
